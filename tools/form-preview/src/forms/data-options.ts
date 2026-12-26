import type { ValidSampleCase } from '@paperloom/core';
import type { DataChoice } from './load-preview.js';

/** 印字データの選択肢1つ。 */
export interface DataOption {
  readonly key: string;
  readonly label: string;
  readonly choice: DataChoice;
}

export interface DataOptionGroups {
  /** この帳票定義のデータらしいもの（カタログ・ファイル名から）。 */
  readonly candidates: readonly DataOption[];
  /** inputs から作る見本。 */
  readonly samples: readonly DataOption[];
  /** 帳票定義から自動で作った試験データ（帳票定義を読み込むまでは空）。 */
  readonly cases: readonly DataOption[];
  /** 置き場のほかのデータ。ほかの帳票のデータで試したいときに選ぶ。 */
  readonly others: readonly DataOption[];
}

const SAMPLES: readonly DataOption[] = [
  {
    key: 'sample:label',
    label: '見本（項目名を入れる）',
    choice: { kind: 'sample', style: 'label' },
  },
  {
    key: 'sample:long',
    label: '見本（長い文字を入れる）',
    choice: { kind: 'sample', style: 'long' },
  },
];

/**
 * 帳票定義ごとの印字データの選択肢を作る。
 * @param candidates この帳票定義のデータらしいファイル（file-index.ts の dataCandidatesOf）
 * @param dataFiles 置き場のすべての印字データ
 * @param cases 帳票定義から自動で作った試験データ（load-preview.ts）
 */
export function dataOptionsOf(
  candidates: readonly string[],
  dataFiles: readonly string[],
  cases: readonly Pick<ValidSampleCase, 'id' | 'description'>[] = [],
): DataOptionGroups {
  const fileOption = (path: string): DataOption => ({
    key: `file:${path}`,
    label: path,
    choice: { kind: 'file', path },
  });
  return {
    candidates: candidates.map(fileOption),
    samples: SAMPLES,
    cases: cases.map(({ id, description }) => ({
      key: `case:${id}`,
      label: description,
      choice: { kind: 'case', id },
    })),
    others: dataFiles.filter((path) => !candidates.includes(path)).map(fileOption),
  };
}

/** はじめに選ぶ印字データ。データらしいファイルがあればその最初、なければ見本。 */
export function defaultDataKeyOf(groups: DataOptionGroups): string {
  return (groups.candidates[0] ?? SAMPLES[0])?.key ?? 'sample:label';
}

/** 選択肢の欄（select の optgroup）1つ。 */
export interface DataOptgroup {
  readonly label: string;
  readonly options: readonly DataOption[];
}

/** 画面に出す順の選択肢の欄。選択肢のない欄は出さない。 */
export function optgroupsOf(groups: DataOptionGroups): DataOptgroup[] {
  const optgroups: DataOptgroup[] = [
    { label: 'この帳票のデータ', options: groups.candidates },
    { label: '見本（inputs から作る）', options: groups.samples },
    { label: '自動で作った試験データ', options: groups.cases },
    { label: 'ほかのデータ', options: groups.others },
  ];
  return optgroups.filter((optgroup) => optgroup.options.length > 0);
}

export function findDataOption(groups: DataOptionGroups, key: string): DataOption | undefined {
  return [...groups.candidates, ...groups.samples, ...groups.cases, ...groups.others].find(
    (option) => option.key === key,
  );
}
