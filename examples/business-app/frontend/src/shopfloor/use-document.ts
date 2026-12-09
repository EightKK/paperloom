import type { FormDefinition, Issue } from '@paperloom/core';
import { computed, watch, type Ref } from 'vue';
import { getJson } from '../api/http.js';
import type { DocumentData, OperationRef } from '../api/types.js';
import { checkRecords, loadDefinitionFile, type CheckedRecords } from '../forms-source.js';
import { useLatestLoad, type LoadOptions } from '../use-latest-load.js';
import type { DocumentKind, OperationChoice } from './route.js';

/** サーバから受け取った帳票と、その帳票定義・確かめた印字データ。 */
interface LoadedDocument {
  readonly data: DocumentData;
  readonly definition: FormDefinition;
  readonly checked: CheckedRecords;
}

/** 画面に出す帳票の名前。作業指示書は工程も添える。 */
function titleOf(
  doc: DocumentKind,
  data: DocumentData | undefined,
  definition: FormDefinition | undefined,
): string {
  if (data === undefined) return '';
  const base = definition?.title ?? data.title;
  if (doc === 'traveler') return base;
  return data.operation === null
    ? `${base}（全工程）`
    : `${base}　工程 ${data.operation.seq} ${data.operation.name}`;
}

async function fetchDocument(
  orderNo: string,
  doc: DocumentKind,
  op: OperationChoice,
): Promise<LoadedDocument> {
  const base = `api/mes/orders/${encodeURIComponent(orderNo)}`;
  const data = await getJson<DocumentData>(
    doc === 'traveler' ? `${base}/traveler` : `${base}/instruction?op=${op}`,
  );
  const definition = await loadDefinitionFile(data.definitionFile, {
    id: data.formId,
    version: data.version,
  });
  return { data, definition, checked: checkRecords(definition, data.records) };
}

/**
 * 表示する帳票。印字データはサーバが作り（工程管理票・作業指示書）、帳票定義はサーバが指定したファイルを
 * 帳票の置き場から読む。サーバの PDF も同じファイルと同じ印字データで作るので、画面と PDF の中身は同じになる。
 *
 * 印刷できるか（canPrint）は、今の指定の帳票が届き、その描画が終わったか（onRendered）で決まる。
 *
 * @param revision 実績の版。変わったら取り直す
 */
export function useDocument(
  orderNo: Ref<string | undefined>,
  doc: Ref<DocumentKind>,
  op: Ref<OperationChoice>,
  revision: Ref<number | undefined>,
) {
  const sheet = useLatestLoad<LoadedDocument>((loaded) => loaded.checked.issues);

  function load(options?: LoadOptions): Promise<void> {
    const no = orderNo.value;
    if (no === undefined) {
      sheet.clear();
      return Promise.resolve();
    }
    return sheet.load(() => fetchDocument(no, doc.value, op.value), options);
  }

  // 指図・帳票・工程を変えたら別の帳票なので、届くまで前の帳票は出さない（印刷もできない）。
  watch([orderNo, doc, op], () => load(), { immediate: true });
  // 実績が進んだだけなら同じ帳票の描き直し。モニタがちらつかないよう表示は残し、印刷だけ新しい描画まで止める。
  watch(revision, () => load({ keepsShown: true }));

  const data = computed(() => sheet.value.value?.data);
  const definition = computed(() => sheet.value.value?.definition);
  const checked = computed(() => sheet.value.value?.checked);
  const operation = computed<OperationRef | null>(() => data.value?.operation ?? null);
  const title = computed(() => titleOf(doc.value, data.value, definition.value));
  const issues = computed<readonly Issue[]>(() => checked.value?.issues ?? []);
  return {
    data,
    definition,
    checked,
    operation,
    title,
    issues,
    error: sheet.error,
    isLoading: sheet.isLoading,
    renderIssues: sheet.renderIssues,
    onRendered: sheet.onRendered,
    canPrint: sheet.canPrint,
    reload: () => load({ keepsShown: true }),
  };
}
