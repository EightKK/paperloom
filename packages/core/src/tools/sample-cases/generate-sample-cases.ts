import type { FormData } from '../../definition/form-data.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { validateRecords } from '../../validation/validate-data.js';
import { sampleSourceOf } from './baseline-record.js';
import { conditionCasesOf } from './condition-cases.js';
import { invalidCasesOf } from './invalid-cases.js';
import { SAMPLE_RULES_VERSION, type SampleCasesResult } from './sample-case.js';
import { seededRandom } from './seeded-random.js';
import { plainCasesOf } from './valid-cases.js';

export interface SampleCasesOptions {
  /** 基の印字データ（1件）。バーコード・画像の値と、変えない項目の値に使う。 */
  readonly base?: FormData | undefined;
  /** 文字の並びを決める番号。同じ番号からは同じデータができる。省略すると 1。 */
  readonly seed?: number | undefined;
}

export const DEFAULT_SAMPLE_SEED = 1;

/**
 * 帳票定義から、描いて確かめる試験データ（正常系）と、想定した診断が出ることを確かめる試験データ（異常系）を作る。
 *
 * | 規則 | 作るデータ |
 * |---|---|
 * | rows | 一覧の行数の境界（fixedRows は 0・1・1ページの行数と2ページの行数の前後、flow は 0・1・最大） |
 * | text | 上限の長さの漢字・英字・幅の違う文字の混在 |
 * | empty | 必須でない項目がすべて空 |
 * | number・date | 最も小さい数、年末年始・うるう日・改元日 |
 * | branch | 条件（when・rowStyles・rowBreaks・detailWhen）を満たすときと満たさないとき |
 * | slots | ラベル用紙の面の数の前後と、途中の面からの開始 |
 *
 * @returns 基になるデータに問題があれば ok: false（すべての試験データに同じ問題が出て、結果を読み違えるため）
 *
 * @example
 * const cases = generateSampleCases(definition, { base: JSON.parse(text), seed: 1 });
 */
export function generateSampleCases(
  definition: FormDefinition,
  options: SampleCasesOptions = {},
): SampleCasesResult {
  const seed = options.seed ?? DEFAULT_SAMPLE_SEED;
  const source = sampleSourceOf(definition, options.base ?? {});
  const { issues } = validateRecords(definition, source.baseline);
  if (issues.length > 0) return { ok: false, issues };
  const plain = plainCasesOf(source, seededRandom(seed));
  const conditions = conditionCasesOf(source, plain);
  const value = {
    rulesVersion: SAMPLE_RULES_VERSION,
    seed,
    valid: [...plain, ...conditions.cases],
    invalid: invalidCasesOf(source),
    unmetConditions: conditions.unmet,
  };
  return { ok: true, value };
}
