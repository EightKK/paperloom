import { ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { ApiError, getJson, messageOf, postJson } from '../api/http.js';
import type { PrinterSummary, PrintResult } from '../api/types.js';

/** プリンタへ送った結果の、画面に出す文。 */
export interface PrintOutcome {
  readonly isError: boolean;
  readonly message: string;
  /** 気をつけてほしいこと（無視された指定、印刷されたかもしれないこと）。 */
  readonly warnings: readonly string[];
}

interface DirectPrintState {
  readonly printers: ShallowRef<readonly PrinterSummary[]>;
  readonly printer: Ref<string | undefined>;
  readonly isSending: Ref<boolean>;
  readonly outcome: ShallowRef<PrintOutcome | undefined>;
}

/**
 * サーバに設定したプリンタへ、帳票を直接送る（印刷ダイアログを通さない）。
 *
 * プリンタの一覧を読めないとき（サーバがない・古い）は、プリンタがないものとして扱う。画面は、プリンタが
 * 1台以上あるときだけ送る操作を出すので、プリンタを設定していなければ、画面はこれまでと変わらない。
 */
export function useDirectPrint() {
  const state: DirectPrintState = {
    printers: shallowRef([]),
    printer: ref(),
    isSending: ref(false),
    outcome: shallowRef(),
  };
  return {
    /** サーバに設定したプリンタ。読めないときは空。 */
    printers: state.printers,
    /** 選んでいるプリンタの名前。 */
    printer: state.printer,
    /** 送った要求の応答を待っているか。そのあいだは次を送らない。 */
    isSending: state.isSending,
    /** 最後に送った結果。 */
    outcome: state.outcome,
    load: () => loadPrinters(state),
    /**
     * 送る。subject は送る帳票を表す短い文（帳票名・版・データ）。選び直した後に応答が届いても
     * 結果を捨てず、どの帳票の結果かを文に含めて、今選んでいる帳票のものと取り違えないようにする。
     */
    send: (path: string | undefined, subject: string) => send(state, path, subject),
    /** 今出している結果の表示を消す（帳票を選び直したとき）。あとから届く応答は、そのまま出す。 */
    clear: () => {
      state.outcome.value = undefined;
    },
  };
}

async function loadPrinters(state: DirectPrintState): Promise<void> {
  try {
    state.printers.value = await getJson<PrinterSummary[]>('api/printers');
  } catch {
    // 送る操作を出さないだけにする。帳票の見本は、サーバのプリンタがなくても使えるため。
    state.printers.value = [];
  }
  const names = state.printers.value.map((entry) => entry.name);
  if (state.printer.value === undefined || !names.includes(state.printer.value)) {
    state.printer.value = names[0];
  }
}

/**
 * path（printer を含む POST の場所。samples-view.ts の samplesPrintPath）へ送る。
 * 応答が届くまでは次を送らない。2回押して、同じ帳票を2枚出さないため。
 */
async function send(
  state: DirectPrintState,
  path: string | undefined,
  subject: string,
): Promise<void> {
  if (path === undefined || state.isSending.value) return;
  state.isSending.value = true;
  state.outcome.value = undefined;
  let outcome: PrintOutcome;
  try {
    outcome = sentOutcome(await postJson<PrintResult>(path), subject);
  } catch (cause) {
    outcome = failedOutcome(cause, subject);
  } finally {
    // 選び直した後でも、送っている状態は必ず解く。解かないと次を送れなくなる。
    state.isSending.value = false;
  }
  // 待つあいだに選び直していても捨てない。印刷されたかどうかを利用者が知る手がかりがなくなり、
  // 二重に送ったり、出ていない紙を出たと思ったりするため。どの帳票の結果かは文に含めてある。
  state.outcome.value = outcome;
}

/** 送れたときの文。ジョブの番号は IPP のプリンタだけが返す。 */
export function sentOutcome(result: PrintResult, subject: string): PrintOutcome {
  const job = result.jobId === null ? '' : `（ジョブ番号 ${result.jobId}）`;
  const warnings =
    result.ignoredAttributes.length === 0
      ? []
      : [
          `プリンタが守れずに無視した指定があります：${result.ignoredAttributes.join('、')}。出てきた紙を確かめてください`,
        ];
  return {
    isError: false,
    message: `「${subject}」をプリンタ「${result.printer}」へ送りました${job}`,
    warnings,
  };
}

/** 文書を送り始めた後の失敗だとサーバが答えたときの注意。 */
const MAY_HAVE_PRINTED =
  '印刷されたかもしれません。送り直す前に、プリンタから紙が出ていないかを確かめてください';
/** サーバの答えを受け取れず、送ったかどうか分からないときの注意。 */
const RESULT_UNKNOWN =
  '結果を受け取れませんでした。印刷されたかもしれません。送り直す前に、プリンタから紙が出ていないかを確かめてください';

/**
 * 送れなかったときの文。送り直すと二重に出るおそれがあるときは、プリンタを確かめるよう知らせる。
 *
 * サーバが「送っていない」とはっきり答えたとき（4xx か、問題（RFC 9457）の documentSent が false）だけ
 * 知らせない。中継のサーバの 504（HTML）、接続が切れた（status 0）、成功の応答を読めないなどは、
 * サーバがプリンタへ送り終えていることがあり、結果が分からないので知らせる。
 */
export function failedOutcome(cause: unknown, subject: string): PrintOutcome {
  return {
    isError: true,
    message: `「${subject}」をプリンタへ送れませんでした\n${messageOf(cause)}`,
    warnings: printedWarningsOf(cause),
  };
}

function printedWarningsOf(cause: unknown): string[] {
  if (!(cause instanceof ApiError) || cause.status === 0) return [RESULT_UNKNOWN];
  const sent = cause.problem.documentSent;
  if (sent === true) return [MAY_HAVE_PRINTED];
  if (cause.status >= 500 && typeof sent !== 'boolean') return [RESULT_UNKNOWN];
  return [];
}
