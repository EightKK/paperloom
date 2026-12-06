import { computed, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { apiUrl, getJson, messageOf, postJson } from '../api/http.js';
import type { LabelSetup, ShipmentLabels, ShipmentSummary } from '../api/types.js';
import { useLatestLoad, type LatestLoad, type LoadOptions } from '../use-latest-load.js';

/** ラベルの設定を変える操作（得意先 E を足す・誤りのある帳票定義を置く・元に戻す）。 */
export type SetupAction = 'customer-e' | 'broken' | 'reset';

interface LabelsState {
  readonly shipments: ShallowRef<readonly ShipmentSummary[]>;
  readonly setup: ShallowRef<LabelSetup | undefined>;
  /** 今選んでいる出荷。 */
  readonly selected: Ref<string | undefined>;
  readonly labels: LatestLoad<ShipmentLabels>;
  readonly isChanging: Ref<boolean>;
  /**
   * 誤りは読み込みの種類ごとに持つ。1つの共有の誤りにすると、並んで動く読み込みの1つが成功したときに、
   * 他の読み込みの誤りまで消してしまうため。ラベルの読み込みの誤りは labels が持つ。
   */
  readonly shipmentsError: Ref<string>;
  readonly setupError: Ref<string>;
  readonly changeError: Ref<string>;
}

/**
 * 得意先ラベルの状態。どの出荷にどのラベルを貼るか（割り当てのマスタ）と、ラベルの印字データは
 * サーバが決める。画面は、受け取った帳票定義と印字データを描くだけ。
 *
 * @param initialShipmentNo 最初に選んでおく出荷（URL の shipment）
 */
export function useLabels(initialShipmentNo?: string) {
  const state: LabelsState = {
    shipments: shallowRef([]),
    setup: shallowRef(),
    selected: ref(initialShipmentNo),
    // 出荷を選び直したとき、前に選んだ出荷の応答があとから届いても使わない（use-latest-load.ts）。
    // 印刷できるかは、表示している帳票ごとに use-label-sheet.ts が判断するので、検証結果は渡さない。
    labels: useLatestLoad<ShipmentLabels>(() => []),
    isChanging: ref(false),
    shipmentsError: ref(''),
    setupError: ref(''),
    changeError: ref(''),
  };
  return {
    shipments: state.shipments,
    setup: state.setup,
    selected: state.selected,
    /** 今選んでいる出荷のラベル。読み込み中（選び直したとき）と、読み込みに失敗したときは undefined。 */
    labels: state.labels.value,
    /** 今選んでいる出荷のラベルを、まだ読み込んでいるか。そのあいだは印刷しない。 */
    isLoadingLabels: state.labels.isLoading,
    /** 設定を変える操作の応答を待っているか。 */
    isChanging: state.isChanging,
    /** 画面に出す誤り。成功した読み込みの誤りだけが消える。 */
    errors: computed(() => errorsOf(state)),
    open: () => open(state),
    select: (shipmentNo: string) => select(state, shipmentNo),
    changeSetup: (action: SetupAction) => changeSetup(state, action),
  };
}

function errorsOf(state: LabelsState): string[] {
  const messages = [
    state.shipmentsError.value,
    state.setupError.value,
    state.changeError.value,
    state.labels.error.value,
  ];
  return [...new Set(messages.filter((message) => message !== ''))];
}

/** action を行い、成功したら target の誤りを消し、失敗したら理由を target に入れる。成功したかを返す。 */
async function capture(target: Ref<string>, action: () => Promise<void>): Promise<boolean> {
  try {
    await action();
    target.value = '';
    return true;
  } catch (cause) {
    target.value = messageOf(cause);
    return false;
  }
}

function loadShipments(state: LabelsState): Promise<boolean> {
  return capture(state.shipmentsError, async () => {
    state.shipments.value = await getJson<ShipmentSummary[]>('api/labels/shipments');
  });
}

function loadSetup(state: LabelsState): Promise<boolean> {
  return capture(state.setupError, async () => {
    state.setup.value = await getJson<LabelSetup>('api/labels/setup');
  });
}

/** 今選んでいる出荷のラベルを読む。出荷は、呼んだ時点の選択を使う。 */
function loadSelected(state: LabelsState, options?: LoadOptions): Promise<void> {
  const shipmentNo = state.selected.value;
  if (shipmentNo === undefined) {
    state.labels.clear();
    return Promise.resolve();
  }
  return state.labels.load(
    () => getJson<ShipmentLabels>(`api/labels/shipments/${encodeURIComponent(shipmentNo)}`),
    options,
  );
}

function select(state: LabelsState, shipmentNo: string): Promise<void> {
  state.selected.value = shipmentNo;
  return loadSelected(state);
}

/** 画面を開いたとき。出荷の一覧と設定を読み、出荷を選んでいなければ最初の出荷を選ぶ。 */
async function open(state: LabelsState): Promise<void> {
  const selectedLoad = state.selected.value === undefined ? undefined : loadSelected(state);
  await Promise.all([loadShipments(state), loadSetup(state), selectedLoad]);
  const first = state.shipments.value[0]?.shipmentNo;
  if (state.selected.value === undefined && first !== undefined) await select(state, first);
}

/** 設定を変える。結果に合わせて出荷の一覧と、今選んでいる出荷のラベルも読み直す。 */
async function changeSetup(state: LabelsState, action: SetupAction): Promise<void> {
  // 応答が届くまでは次の操作を受け付けない（ボタンも押せなくする）。2回押して同じ操作を2回送らないため。
  if (state.isChanging.value) return;
  state.isChanging.value = true;
  try {
    const isChanged = await capture(state.changeError, async () => {
      state.setup.value = await postJson<LabelSetup>(`api/labels/setup/${action}`);
    });
    if (!isChanged) return;
    // 読み直す出荷は、押したときではなく、応答が届いた時点で選んでいるもの。押したときの出荷を読むと、
    // 待つあいだに選び直した出荷のラベルを、前の出荷のラベルで上書きしてしまう。同じ出荷の描き直しなので、
    // 届くまでは前のラベルを出しておく（印刷は、新しいラベルの描画が終わるまでできない）。
    await Promise.all([loadShipments(state), loadSelected(state, { keepsShown: true })]);
  } finally {
    state.isChanging.value = false;
  }
}

/** 出荷のすべての箱のラベルを、サーバで1つの PDF にする URL。 */
export function labelsPdfUrl(shipmentNo: string): string {
  return apiUrl(`api/labels/shipments/${encodeURIComponent(shipmentNo)}/labels.pdf`);
}
