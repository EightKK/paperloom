import { ref, shallowRef } from 'vue';
import { apiUrl, getJson, messageOf, postJson } from '../api/http.js';
import type { MesChange, MesState } from '../api/types.js';

/**
 * 製造現場の状態（製造指図の一覧と進み具合）。サーバ（製造実行システムの模擬）が持ち、画面は受け取るだけ。
 *
 * 実績が変わると、サーバが Server-Sent Events（/api/mes/events）で知らせる。開いているすべての画面とモニタ
 * （別の PC のものも）が知らせを受け、状態と印字データを取り直して描き直す。
 */

const state = shallowRef<MesState>();
const error = ref('');
/** 更新の知らせを受け取れているか。 */
const connected = ref(false);
let events: EventSource | undefined;
/** 更新の知らせが一度でも切れて、まだつなぎ直せていないか。 */
let wasDisconnected = false;
/** 最後に始めた要求（取り直し・操作）の番号。 */
let started = 0;
/** 画面に出した結果の番号。これより前に始めた要求の応答は、あとから届いても捨てる。 */
let applied = 0;

/**
 * 状態を返す要求を送り、結果を画面に出す。応答は始めた順に届くとは限らない（更新の知らせが続けて届いた
 * ときなど）ので、始めた順の番号を振り、すでに出した結果より前に始めた要求の応答は捨てる。
 * そうしないと、画面が新しい実績から古い実績に戻ってしまう。捨てた分の新しい実績は、サーバの更新の知らせで
 * 取り直す。
 */
async function apply(task: () => Promise<MesState>): Promise<void> {
  started += 1;
  const token = started;
  try {
    const next = await task();
    if (token < applied) return;
    applied = token;
    state.value = next;
    error.value = '';
  } catch (cause) {
    if (token < applied) return;
    applied = token;
    error.value = messageOf(cause);
  }
}

function refresh(): Promise<void> {
  return apply(() => getJson<MesState>('api/mes/state'));
}

/** つなぎ直しをやめた接続を、作り直すまでの時間（ms）。再起動中のサーバに要求が続かないよう、間を置く。 */
const RECONNECT_MS = 3000;

/** 更新の知らせを受け取り始める（一度だけ）。切れたらつなぎ直し、つながったら切れていた間の実績を取り直す。 */
function connect(): void {
  if (events === undefined) subscribe();
}

function subscribe(): void {
  const source = new EventSource(apiUrl('api/mes/events'));
  events = source;
  source.addEventListener('open', () => {
    connected.value = true;
    if (wasDisconnected) void refresh();
    wasDisconnected = false;
  });
  source.addEventListener('error', () => {
    connected.value = false;
    wasDisconnected = true;
    // 途中で切れただけなら EventSource が自分でつなぎ直す。サーバの再起動中に中継（プロキシ）が 502 を返すなど、
    // 200 以外の応答ではつなぎ直しをやめて CLOSED になるので、作り直す。
    if (source.readyState === EventSource.CLOSED) setTimeout(subscribe, RECONNECT_MS);
  });
  source.addEventListener('mes', (event) => {
    const change = JSON.parse((event as MessageEvent<string>).data) as MesChange;
    if (change.revision !== state.value?.revision) void refresh();
  });
}

export function useShopfloor() {
  return {
    state,
    error,
    connected,
    refresh,
    connect,
    /** 指図の実績を1回分（20分）進める（模擬）。 */
    advance: (orderNo: string) =>
      apply(() => postJson<MesState>(`api/mes/orders/${encodeURIComponent(orderNo)}/advance`)),
    /** 模擬を動かす・止める。動かしている間は、サーバが生産中の指図を一定の間隔で進める。 */
    simulate: (running: boolean) =>
      apply(() => postJson<MesState>('api/mes/simulation', { running })),
    reset: () => apply(() => postJson<MesState>('api/mes/reset')),
  };
}

/** サーバで作る PDF の URL。 */
export function shopfloorPdfUrl(path: string): string {
  return apiUrl(`api/mes/${path}`);
}
