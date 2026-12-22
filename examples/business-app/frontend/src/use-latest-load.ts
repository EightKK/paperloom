import { hasErrors, type Issue } from '@paperloom/core';
import { computed, ref, shallowRef, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { messageOf } from './api/http.js';

/**
 * 帳票の読み込みと、その描画の完了を、読み込みごとの番号で結び付ける。
 *
 * 帳票を選び直すと、前に選んだ帳票の応答があとから届くことがある。届いた順に使うと、選んでいる帳票と
 * 違う帳票を表示・印刷してしまう。そこで読み込みごとに番号を振り、最後に始めた読み込みの結果だけを使う。
 * 印刷は、最後の読み込みの結果が届き、検証と描画にエラーがなく、その結果の描画が終わったときだけできる。
 */

/** 読み込んだ結果と、それを読み込んだときの番号。 */
interface Numbered<T> {
  readonly token: number;
  readonly value: T;
}

/** 描画の完了の知らせ（PaperloomDocument の rendered）で届いた問題と、どの読み込みの結果を描いたか。 */
interface RenderResult {
  readonly token: number;
  readonly issues: readonly Issue[];
}

interface LoadState<T> {
  /** 最後に始めた読み込みの番号。 */
  readonly started: Ref<number>;
  /** 最後に終わった（結果か失敗が届いた）読み込みの番号。started と同じなら読み込み中ではない。 */
  readonly finished: Ref<number>;
  readonly shown: ShallowRef<Numbered<T> | undefined>;
  readonly rendered: ShallowRef<RenderResult | undefined>;
  readonly error: Ref<string>;
}

export interface LoadOptions {
  /**
   * 読み込んでいるあいだも、前の結果を表示しておくか。同じ帳票を新しい実績で描き直すだけのときに使い、
   * モニタの表示がちらつかないようにする。前の失敗の理由も、結果が届くまで出しておく。それでも印刷は、新しい結果の描画が終わるまでできない。
   */
  readonly keepsShown?: boolean;
}

export interface LatestLoad<T> {
  /** 表示する結果。読み込み中（keepsShown のときを除く）と、読み込みに失敗したときは undefined。 */
  readonly value: ComputedRef<T | undefined>;
  /** 最後の読み込みが失敗した理由。失敗していなければ空の文字列。 */
  readonly error: Readonly<Ref<string>>;
  /** 最後に始めた読み込みが、まだ終わっていないか。 */
  readonly isLoading: ComputedRef<boolean>;
  /** 表示している帳票を描画して分かった問題。 */
  readonly renderIssues: ComputedRef<readonly Issue[]>;
  /**
   * 描画の完了（rendered）を受け取る関数。描画に渡した時点の結果の番号を閉じ込めてあるので、
   * あとから届いた前の帳票の描画の完了を、新しい帳票の完了と取り違えない。
   * テンプレートでは `@rendered="onRendered"` のように関数をそのまま渡す（`onRendered($event)` と書くと、
   * 知らせが届いた時点の関数を呼ぶことになり、番号を閉じ込めた意味がなくなる）。
   */
  readonly onRendered: ComputedRef<(issues: readonly Issue[]) => void>;
  /** 最後の読み込みの結果が届き、検証と描画にエラーがなく、その描画が終わったか。 */
  readonly canPrint: ComputedRef<boolean>;
  /** 新しい読み込みを始める。それより前に始めた読み込みの結果は、あとから届いても捨てる。 */
  load(task: () => Promise<T>, options?: LoadOptions): Promise<void>;
  /** 読み込み中の結果を捨て、何も表示しない状態にする。 */
  clear(): void;
}

/**
 * 最後に始めた読み込みの結果だけを表示し、その描画が終わってから印刷できるようにする。
 *
 * @param issuesOf 結果から、印刷できるかの判断に使う検証結果（帳票定義・印字データ）を取り出す関数
 *
 * @example
 * const form = useLatestLoad<LoadedForm>((loaded) => [...loaded.definitionIssues, ...loaded.dataIssues]);
 * await form.load(() => loadForm(selection));
 * // <PaperloomDocument @rendered="form.onRendered.value" /> <button :disabled="!form.canPrint.value">
 */
export function useLatestLoad<T>(issuesOf: (value: T) => readonly Issue[]): LatestLoad<T> {
  const state: LoadState<T> = {
    started: ref(0),
    finished: ref(0),
    shown: shallowRef<Numbered<T>>(),
    rendered: shallowRef<RenderResult>(),
    error: ref(''),
  };
  return {
    value: computed(() => state.shown.value?.value),
    error: state.error,
    isLoading: computed(() => state.finished.value !== state.started.value),
    renderIssues: computed(() => state.rendered.value?.issues ?? []),
    onRendered: computed(() => {
      const token = state.shown.value?.token;
      return (issues) => markRendered(state, token, issues);
    }),
    canPrint: computed(() => isPrintable(state, issuesOf)),
    load: (task, options) => runLoad(state, task, options),
    clear: () => {
      state.finished.value = begin(state, false);
    },
  };
}

/** 新しい読み込みの番号を振る。前の結果を残さないなら、表示と描画の診断も消す。 */
function begin<T>(state: LoadState<T>, keepsShown: boolean): number {
  if (!keepsShown) {
    state.error.value = '';
    show(state, undefined);
  }
  state.started.value += 1;
  return state.started.value;
}

function show<T>(state: LoadState<T>, next: Numbered<T> | undefined): void {
  // 何も表示しなくなるときは、前の帳票の描画の診断も消す。同じ帳票の読み直しで結果が届いたときは、
  // 新しい描画が終わるまで前の診断を出しておく（印刷できるかは番号で判断するので、取り違えない）。
  if (next === undefined) state.rendered.value = undefined;
  state.shown.value = next;
}

async function runLoad<T>(
  state: LoadState<T>,
  task: () => Promise<T>,
  options: LoadOptions = {},
): Promise<void> {
  const token = begin(state, options.keepsShown === true);
  try {
    const value = await task();
    // 待っているあいだに次の読み込みが始まっていたら、古い結果は捨てる。
    if (token !== state.started.value) return;
    state.error.value = '';
    show(state, { token, value });
  } catch (cause) {
    if (token !== state.started.value) return;
    // 失敗したら前の帳票も出さない。今の選択の帳票だと思って印刷されないようにするため。
    show(state, undefined);
    state.error.value = messageOf(cause);
  }
  state.finished.value = token;
}

function markRendered<T>(
  state: LoadState<T>,
  token: number | undefined,
  issues: readonly Issue[],
): void {
  if (token === undefined || token !== state.shown.value?.token) return;
  state.rendered.value = { token, issues };
}

function isPrintable<T>(state: LoadState<T>, issuesOf: (value: T) => readonly Issue[]): boolean {
  const shown = state.shown.value;
  const rendered = state.rendered.value;
  if (shown === undefined || rendered === undefined) return false;
  if (shown.token !== state.started.value || rendered.token !== shown.token) return false;
  return !hasErrors([...issuesOf(shown.value), ...rendered.issues]);
}
