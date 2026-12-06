import {
  resolveDefinition,
  validateRecords,
  type FormData,
  type FormDefinition,
  type Issue,
} from '@paperloom/core';
import type { FileSource } from '../sources/file-source.js';
import { directoryOf, joinPath } from '../sources/relative-path.js';
import { buildSampleRecords, type SampleStyle } from './sample-data.js';

/** 描くときに使う印字データ。見本（inputs から作る）か、置き場のデータのファイル。 */
export type DataChoice =
  | { readonly kind: 'sample'; readonly style: SampleStyle }
  | { readonly kind: 'file'; readonly path: string };

export interface LoadedPreview {
  /** 描ける帳票定義。誤りがあって描けないときは undefined。 */
  readonly definition: FormDefinition | undefined;
  readonly records: readonly FormData[];
  readonly definitionIssues: readonly Issue[];
  readonly dataIssues: readonly Issue[];
  /** 描き方についての補足（見本データに切り替えたことなど）。 */
  readonly note: string | undefined;
}

/**
 * 帳票定義を検証して読み込み、選んだ印字データと組み合わせる。
 * 印字データに誤りがあっても、帳票の形は確かめたいので、見本データで描いて誤りを知らせる。
 */
export async function loadPreview(
  source: FileSource,
  definitionPath: string,
  data: DataChoice,
): Promise<LoadedPreview> {
  const definition = await resolveDefinition(
    await source.readJson(definitionPath),
    // 派生定義の基の定義は、派生定義のファイルからの相対パスで読む。
    (reference) => {
      const path = joinPath(directoryOf(definitionPath), reference);
      return path === undefined
        ? Promise.reject(new Error(`${reference} は置き場の外を指しています`))
        : source.readJson(path);
    },
  );
  if (!definition.ok) {
    return failed(definition.issues);
  }
  const sample = buildSampleRecords(definition.value.inputs, 'label');
  if (data.kind === 'sample') {
    return loaded(definition.value, buildSampleRecords(definition.value.inputs, data.style), {
      definitionIssues: definition.issues,
    });
  }
  const records = validateRecords(definition.value, await source.readJson(data.path));
  return records.ok
    ? loaded(definition.value, records.value, {
        definitionIssues: definition.issues,
        dataIssues: records.issues,
      })
    : loaded(definition.value, sample, {
        definitionIssues: definition.issues,
        dataIssues: records.issues,
        note: '印字データに誤りがあるため、見本データで描いています',
      });
}

function failed(definitionIssues: readonly Issue[]): LoadedPreview {
  return { definition: undefined, records: [], definitionIssues, dataIssues: [], note: undefined };
}

function loaded(
  definition: FormDefinition,
  records: readonly FormData[],
  extra: Partial<Pick<LoadedPreview, 'definitionIssues' | 'dataIssues' | 'note'>>,
): LoadedPreview {
  return {
    definition,
    records,
    definitionIssues: extra.definitionIssues ?? [],
    dataIssues: extra.dataIssues ?? [],
    note: extra.note,
  };
}
