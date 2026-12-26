import type { FormData } from '../../definition/form-data.js';
import type { Issue, IssueCode } from '../../validation/issue.js';

/** 生成規則の版。同じ帳票定義と seed から作るデータが変わるときに上げ、記録したデータと見比べられるようにする。 */
export const SAMPLE_RULES_VERSION = 1;

/** 正常系の規則。異常系は、想定する診断の code を規則の名前にする。 */
export type ValidSampleRule = 'rows' | 'text' | 'empty' | 'number' | 'date' | 'branch' | 'slots';

/** 描いて確かめる、帳票の仕様に合う印字データ。 */
export interface ValidSampleCase {
  /** 帳票の中で重ならない名前。ファイル名に使える文字だけにする。 */
  readonly id: string;
  readonly rule: ValidSampleRule;
  readonly description: string;
  readonly records: readonly FormData[];
  /** ラベル用紙の1枚目で飛ばす面の数。 */
  readonly labelSkip: number;
  /** 描いたときのページ数。flow の帳票は内容で決まるので undefined。 */
  readonly expectedPages: number | undefined;
}

/** 想定した診断だけが出ることを確かめる、帳票の仕様に合わない印字データ。誤りは1か所だけにする。 */
export interface InvalidSampleCase {
  readonly id: string;
  readonly description: string;
  readonly record: FormData;
  /** 想定する診断。path は record の中の場所（JSON Pointer）。 */
  readonly expectedIssues: readonly { readonly code: IssueCode; readonly path: string }[];
}

/** どの正常系のデータでも成り立たせられなかった条件。 */
export interface UnmetCondition {
  /** 条件の場所（JSON Pointer）。 */
  readonly path: string;
  /** 試せなかった結果。true は条件を満たすとき、false は満たさないとき。 */
  readonly outcome: boolean;
}

export interface SampleCases {
  readonly rulesVersion: number;
  readonly seed: number;
  readonly valid: readonly ValidSampleCase[];
  readonly invalid: readonly InvalidSampleCase[];
  readonly unmetConditions: readonly UnmetCondition[];
}

export type SampleCasesResult =
  | { readonly ok: true; readonly value: SampleCases }
  /** 基になるデータ自体に問題があり、作れない。 */
  | { readonly ok: false; readonly issues: readonly Issue[] };
