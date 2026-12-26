import { z } from 'zod';

/**
 * 期待値ファイルの形（ADR 0010）。帳票の版と印字データの組に、業務の担当者が確かめた正しい値を書く。
 * 2つの描き方が同じ誤りをしても見つけられるよう、描いた結果から写したり、Paperloom の集計で計算したりしない。
 */

export const FORM_TEST_VERSION = 1;

/** 位置を比べるときの、既定の許す差（mm）。2つの描き方の間で許す差（0.25mm）を下回ると、片方だけが失敗する。 */
export const DEFAULT_TOLERANCE_MM = 0.3;

const indexSchema = z.number().int().min(0);
const lengthSchema = z.number().optional();

/** 記録の中のどれを確かめるか。 */
const targetShape = {
  id: z.string().min(1).optional().describe('部品の id。id のある部品は、path ではなく id で指す'),
  part: z
    .string()
    .startsWith('/')
    .optional()
    .describe('id の部品の中の場所。表の列のセルは /columns/番号、見出しは /columns/番号/header'),
  path: z
    .string()
    .startsWith('/')
    .optional()
    .describe('部品の場所（JSON Pointer）。id のない部品だけに使う'),
  page: z.number().int().min(1).optional().describe('何ページ目か（1 から）'),
  recordIndex: indexSchema.optional().describe('印字データの何件目か（0 から）'),
  copyId: z.string().optional().describe('複写式の帳票で、どの部か（copies の id）'),
  slotIndex: indexSchema
    .optional()
    .describe('ラベル用紙の何番目の面か（0 から。使用済みの面も数える）'),
  rowIndex: indexSchema
    .optional()
    .describe('表の行のセルで、一覧の何行目か（0 から。ページで区切らずに数える）'),
  isEmpty: z
    .boolean()
    .optional()
    .describe('true なら文字が空のものだけ、false なら文字のあるものだけを対象にする'),
};

/** 対象がどうなっていれば正しいか。 */
const expectationShape = {
  visible: z
    .boolean()
    .optional()
    .describe('描くか。省略すると true。false は、条件などで描かないこと'),
  count: z
    .number()
    .int()
    .min(1)
    .optional()
    .describe('対象の数。省略すると、対象がちょうど1つに決まらなければ失敗にする'),
  value: z
    .union([z.string(), z.number(), z.boolean(), z.null()])
    .optional()
    .describe('書式を当てる前の値'),
  text: z.string().optional().describe('描いた文字。バーコードでは、バーコードにした値'),
  sourceField: z.string().optional().describe('値の参照元（field）。表のセルでは行の項目名'),
  boundsMm: z
    .object({
      x: lengthSchema.describe('左端（mm）'),
      y: lengthSchema.describe('上端（mm）'),
      width: lengthSchema.describe('幅（mm）'),
      height: lengthSchema.describe('高さ（mm）'),
    })
    .strict()
    .optional()
    .describe('用紙の左上からの位置と大きさ（mm）。書いた項目だけを比べる'),
  toleranceMm: z
    .number()
    .min(0)
    .optional()
    .describe(`boundsMm で許す差（mm）。省略すると ${DEFAULT_TOLERANCE_MM}`),
  minFontPt: z
    .number()
    .positive()
    .optional()
    .describe('文字の大きさの下限（pt）。縮めた後で比べる'),
};

/** 書かれていれば、何かを確かめることになる項目。 */
const EXPECTATION_NAMES = [
  'visible',
  'count',
  'value',
  'text',
  'sourceField',
  'boundsMm',
  'minFontPt',
] as const;

/** 描かなかったものには記録がなく、確かめられない項目。 */
const DRAWN_ONLY_NAMES = ['isEmpty', 'text', 'boundsMm', 'minFontPt'] as const;

const assertionSchema = z
  .object({
    description: z.string().optional().describe('何を確かめるか。失敗の説明に出す'),
    ...targetShape,
    ...expectationShape,
  })
  .strict()
  .superRefine((assertion, context) => {
    const report = (message: string) => context.addIssue({ code: 'custom', message });
    if ((assertion.id === undefined) === (assertion.path === undefined)) {
      report('id か path のどちらか1つを書いてください');
    }
    if (assertion.part !== undefined && assertion.id === undefined) {
      report('part は id と一緒に使います');
    }
    if (assertion.toleranceMm !== undefined && assertion.boundsMm === undefined) {
      report('toleranceMm は boundsMm と一緒に使います');
    }
    if (EXPECTATION_NAMES.every((name) => assertion[name] === undefined)) {
      report(`確かめる項目（${EXPECTATION_NAMES.join('・')}）を1つ以上書いてください`);
    }
    const unusable = DRAWN_ONLY_NAMES.filter((name) => assertion[name] !== undefined);
    if (assertion.visible === false && unusable.length > 0) {
      report(`visible: false では ${unusable.join('・')} を確かめられません`);
    }
  })
  .describe('確かめること1つ');

export const formTestSchema = z
  .object({
    $schema: z.string().optional().describe('この JSON Schema の場所（エディタの補完用）'),
    testVersion: z.literal(FORM_TEST_VERSION).describe('この形式の版'),
    name: z.string().min(1).describe('テストの名前'),
    description: z.string().optional().describe('期待値の根拠（だれが・何から確かめたか）'),
    form: z.string().min(1).describe('帳票の id'),
    version: z.number().int().min(1).describe('帳票定義の版'),
    dataset: z.string().min(1).describe('試し刷りのデータの id（帳票の一覧の datasets）'),
    pageCount: z.number().int().min(1).optional().describe('ページ数'),
    minFontPt: z
      .number()
      .positive()
      .optional()
      .describe('帳票のすべての文字の大きさの下限（pt）。縮めた後で比べる'),
    assertions: z.array(assertionSchema).min(1).describe('確かめることの一覧'),
  })
  .strict()
  .describe('帳票の期待値');

export type FormTest = z.infer<typeof formTestSchema>;
export type FormTestAssertion = z.infer<typeof assertionSchema>;

/** 期待値ファイルの誤り。 */
export interface FormTestProblem {
  /** 期待値ファイルの中の場所（JSON Pointer）。 */
  readonly path: string;
  readonly message: string;
}

/**
 * 期待値ファイルの形を確かめる。
 *
 * @example const result = parseFormTest(JSON.parse(text)); if (result.ok) checkFormTest(result.value, …)
 */
export function parseFormTest(
  input: unknown,
): { ok: true; value: FormTest } | { ok: false; problems: readonly FormTestProblem[] } {
  const result = formTestSchema.safeParse(input);
  if (result.success) return { ok: true, value: result.data };
  const problems = result.error.issues.map((issue) => ({
    path: issue.path.map((key) => `/${String(key)}`).join(''),
    message: issue.message,
  }));
  return { ok: false, problems };
}

/** 期待値ファイルの JSON Schema。schema/form-test.schema.json に書き出す（npm run schema）。 */
export function buildFormTestJsonSchema(): Readonly<Record<string, unknown>> {
  const { $schema, ...rest } = z.toJSONSchema(formTestSchema);
  return { $schema, title: 'Paperloom 帳票の期待値', ...rest };
}
