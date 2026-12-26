import {
  generateSampleCases,
  NOTHING_RESOLVED,
  resolveDefinition,
  validateRecords,
  type FormData,
  type FormDefinition,
  type Issue,
  type ResolvedSources,
  type ValidSampleCase,
} from '@paperloom/core';
import type { FileSource } from '../sources/file-source.js';
import { directoryOf, joinPath } from '../sources/relative-path.js';
import { buildSampleRecords, type SampleStyle } from './sample-data.js';

/**
 * 描くときに使う印字データ。見本（inputs から作る）、置き場のデータのファイル、帳票定義から自動で作った
 * 試験データ（検査の sample-test と同じもの）のどれか。
 */
export type DataChoice =
  | { readonly kind: 'sample'; readonly style: SampleStyle }
  | { readonly kind: 'file'; readonly path: string }
  | { readonly kind: 'case'; readonly id: string };

/** 帳票定義に組み込んだ共通部品（parts）と派生定義で変えた属性（overrides）も持つ。 */
export interface LoadedPreview extends ResolvedSources {
  /** 描ける帳票定義。誤りがあって描けないときは undefined。 */
  readonly definition: FormDefinition | undefined;
  readonly records: readonly FormData[];
  /** ラベル用紙の1枚目で飛ばす面の数。 */
  readonly labelSkip: number;
  /** 選べる試験データ。 */
  readonly cases: readonly ValidSampleCase[];
  /** 試験データを作れなかった理由。作れたときは undefined。 */
  readonly casesNote: string | undefined;
  readonly definitionIssues: readonly Issue[];
  readonly dataIssues: readonly Issue[];
  /** 描き方についての補足（見本データに切り替えたことなど）。 */
  readonly note: string | undefined;
}

/**
 * 帳票定義を検証して読み込み、選んだ印字データと組み合わせる。
 * 印字データに誤りがあっても、帳票の形は確かめたいので、見本データで描いて誤りを知らせる。
 *
 * @param casesBasePath 試験データの基にする印字データのファイル（バーコードの値などに使う）。なければ省く
 */
export async function loadPreview(
  source: FileSource,
  definitionPath: string,
  data: DataChoice,
  casesBasePath?: string,
): Promise<LoadedPreview> {
  const definition = await resolveDefinition(
    await source.readJson(definitionPath),
    // 派生定義の基の定義と共通部品は、帳票定義のファイルからの相対パスで読む。
    (reference) => {
      const path = joinPath(directoryOf(definitionPath), reference);
      return path === undefined
        ? Promise.reject(new Error(`${reference} は置き場の外を指しています`))
        : source.readJson(path);
    },
  );
  if (!definition.ok) {
    return { ...NOTHING_TO_DRAW, definitionIssues: definition.issues };
  }
  const generated = await casesOf(source, definition.value, casesBasePath);
  return {
    ...NOTHING_TO_DRAW,
    definition: definition.value,
    parts: definition.parts,
    overrides: definition.overrides,
    definitionIssues: definition.issues,
    ...generated,
    ...(await chosenDataOf(source, definition.value, data, generated.cases)),
  };
}

const NOTHING_TO_DRAW: LoadedPreview = {
  definition: undefined,
  ...NOTHING_RESOLVED,
  records: [],
  labelSkip: 0,
  cases: [],
  casesNote: undefined,
  definitionIssues: [],
  dataIssues: [],
  note: undefined,
};

type ChosenData = Pick<LoadedPreview, 'records'> &
  Partial<Pick<LoadedPreview, 'labelSkip' | 'dataIssues' | 'note'>>;

async function chosenDataOf(
  source: FileSource,
  definition: FormDefinition,
  data: DataChoice,
  cases: readonly ValidSampleCase[],
): Promise<ChosenData> {
  const sampleOf = (style: SampleStyle) => buildSampleRecords(definition.inputs, style);
  switch (data.kind) {
    case 'sample':
      return { records: sampleOf(data.style) };
    case 'case': {
      const chosen = cases.find(({ id }) => id === data.id);
      // 帳票定義を直して、選んでいた試験データがなくなったとき。
      if (chosen === undefined) {
        return {
          records: sampleOf('label'),
          note: '選んだ試験データがないため、見本データで描いています',
        };
      }
      return { records: chosen.records, labelSkip: chosen.labelSkip };
    }
    case 'file': {
      const records = validateRecords(definition, await source.readJson(data.path));
      if (records.ok) return { records: records.value, dataIssues: records.issues };
      return {
        records: sampleOf('label'),
        dataIssues: records.issues,
        note: '印字データに誤りがあるため、見本データで描いています',
      };
    }
  }
}

type GeneratedCases = Pick<LoadedPreview, 'cases' | 'casesNote'>;

/**
 * 帳票定義から自動で作る、正しい試験データ。基の印字データに問題があると、すべての試験データに同じ問題が出るので
 * 作らない。問題の内容は、そのデータを選んだときに「印字データの検証」に出る。
 */
async function casesOf(
  source: FileSource,
  definition: FormDefinition,
  basePath: string | undefined,
): Promise<GeneratedCases> {
  const unavailable: GeneratedCases = {
    cases: [],
    casesNote:
      basePath === undefined
        ? 'この帳票のデータのファイルがないため、試験データを自動で作れません'
        : `${basePath} に問題があるため、試験データを自動で作れません`,
  };
  let base: FormData | undefined;
  if (basePath !== undefined) {
    // 書きかけで読めないときも、試験データが選べないだけにして、帳票は描く。
    const json = await source.readJson(basePath).catch(() => undefined);
    const records = json === undefined ? undefined : validateRecords(definition, json);
    if (records?.ok !== true) return unavailable;
    [base] = records.value;
  }
  const generated = generateSampleCases(definition, { base });
  return generated.ok ? { cases: generated.value.valid, casesNote: undefined } : unavailable;
}
