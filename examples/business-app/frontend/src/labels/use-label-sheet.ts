import { hasErrors, type FormData, type FormDefinition, type Issue } from '@paperloom/core';
import { printDocument } from '@paperloom/vue';
import { computed, ref, shallowRef, watch, type ComputedRef, type Ref, type ShallowRef } from 'vue';
import { messageOf } from '../api/http.js';
import type { LabelGroup, ShipmentLabels } from '../api/types.js';
import { checkDefinitionJson, checkRecords } from '../forms-source.js';

/** サーバから受け取った帳票定義と印字データを、描く前に確かめた結果。 */
export interface PreparedLabels {
  readonly definition?: FormDefinition;
  readonly records?: readonly FormData[];
  readonly issues: readonly Issue[];
  /** 帳票定義に誤りがあって描けない理由。描けるなら空の文字列。 */
  readonly error: string;
}

/** 描画の完了の知らせ（PaperloomDocument の rendered）で届いた問題と、どの確かめた結果を描いたか。 */
interface RenderResult {
  readonly target: PreparedLabels;
  readonly issues: readonly Issue[];
}

/**
 * 1つの出荷のラベルのうち、表示している帳票（groups の1つ）と、そのブラウザでの印刷。
 *
 * 印刷できるのは、今選んでいる出荷のラベルの読み込みが終わり（isLatest）、表示している帳票の描画が終わり、
 * 検証と描画にエラーがないときだけ。帳票を切り替えたり、ラベルを読み直したりすると、描く前の確かめた結果
 * （prepared）が作り直されるので、新しい結果の描画が終わるまでは印刷できない。前の帳票の描画の完了が
 * あとから届いても、描いた結果を閉じ込めた関数（onRendered）で受けるので、取り違えない。
 *
 * @param labels 表示している出荷のラベル
 * @param isLatest labels が、今選んでいる出荷の最新のラベルか（読み直しているあいだは false）
 */
export function useLabelSheet(
  labels: Readonly<Ref<ShipmentLabels>>,
  isLatest: Readonly<Ref<boolean>>,
) {
  const groupIndex = ref(0);
  watch(labels, (next) => {
    if (groupIndex.value >= next.groups.length) groupIndex.value = 0;
  });
  const group = computed<LabelGroup | undefined>(() => labels.value.groups[groupIndex.value]);
  const prepared = computed(() => (group.value === undefined ? undefined : prepare(group.value)));
  const rendered = shallowRef<RenderResult>();
  const issues = computed(() => [
    ...(prepared.value?.issues ?? []),
    ...renderIssuesOf(rendered.value, prepared.value),
  ]);
  const canPrint = computed(
    () =>
      isLatest.value &&
      prepared.value?.definition !== undefined &&
      rendered.value?.target === prepared.value &&
      !hasErrors(issues.value),
  );
  const printError = ref('');
  return {
    groupIndex,
    group,
    prepared,
    /** 検証と描画で分かった問題。 */
    issues,
    /**
     * 描画の完了（rendered）を受け取る関数。描画に渡した時点の確かめた結果を閉じ込めてある。
     * テンプレートでは `@rendered="sheet.onRendered.value"` のように関数をそのまま渡す。
     */
    onRendered: rendererOf(prepared, rendered),
    canPrint,
    /** 印刷画面を開く。開けなかったときは、理由を printError に出す。 */
    print: async (): Promise<void> => {
      if (canPrint.value) printError.value = await openPrintDialog();
    },
    printError,
  };
}

function prepare(group: LabelGroup): PreparedLabels {
  try {
    const definition = checkDefinitionJson(group.definition);
    return { definition, ...checkRecords(definition, group.records), error: '' };
  } catch (cause) {
    return { issues: [], error: messageOf(cause) };
  }
}

/** 今表示している結果の描画で分かった問題。前の帳票の描画の問題は出さない。 */
function renderIssuesOf(
  rendered: RenderResult | undefined,
  prepared: PreparedLabels | undefined,
): readonly Issue[] {
  return rendered !== undefined && rendered.target === prepared ? rendered.issues : [];
}

function rendererOf(
  prepared: ComputedRef<PreparedLabels | undefined>,
  rendered: ShallowRef<RenderResult | undefined>,
): ComputedRef<(issues: readonly Issue[]) => void> {
  return computed(() => {
    const target = prepared.value;
    return (issues) => {
      if (target !== undefined && target === prepared.value) rendered.value = { target, issues };
    };
  });
}

/**
 * ブラウザの印刷画面を開く。開けなかったら（帳票の要素が見つからないなど）、例外を残さずに理由を返す。
 * ボタンから呼ぶので、例外を投げると誰も受け取らない（unhandled rejection になる）。
 */
async function openPrintDialog(): Promise<string> {
  try {
    await printDocument();
    return '';
  } catch (cause) {
    return messageOf(cause);
  }
}
