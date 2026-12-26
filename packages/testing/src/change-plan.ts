import { z } from 'zod';

/**
 * 変更許可ファイルの形（ADR 0011）。帳票の新しい版で変えてよいところを、部品と属性の組で書く。書いていない違いは、
 * すべて不合格になる。
 */

export const CHANGE_PLAN_VERSION = 1;

/** 位置と大きさを比べるときの、既定の許す差（mm）。 */
export const DEFAULT_POSITION_TOLERANCE_MM = 0.1;

export const CHANGE_ATTRIBUTES = [
  'text',
  'source',
  'position',
  'size',
  'font',
  'visibility',
  'style',
  'overflow',
] as const;

export type ChangeAttribute = (typeof CHANGE_ATTRIBUTES)[number];

const targetShape = {
  id: z.string().min(1).optional().describe('部品の id。id のある部品は、path ではなく id で指す'),
  part: z
    .string()
    .startsWith('/')
    .optional()
    .describe('id の部品の中の場所。表の列は /columns/番号'),
  path: z
    .string()
    .startsWith('/')
    .optional()
    .describe(
      '部品の場所（JSON Pointer）。id のない部品か、部品でない項目（/inputs・/texts・/formats など）に使う。add は変更後、ほかは変更前の場所',
    ),
};

function checkTarget(
  {
    id,
    part,
    path,
  }: { id?: string | undefined; part?: string | undefined; path?: string | undefined },
  report: (message: string) => void,
): void {
  if ((id === undefined) === (path === undefined)) {
    report('id か path のどちらか1つを書いてください');
  }
  if (part !== undefined && id === undefined) report('part は id と一緒に使います');
}

const targetSchema = z
  .object(targetShape)
  .strict()
  .superRefine((target, context) =>
    checkTarget(target, (message) => context.addIssue({ code: 'custom', message })),
  )
  .describe('部品1つ');

const allowSchema = z
  .object({
    description: z.string().optional().describe('なぜ変えるか'),
    operation: z
      .enum(['add', 'remove', 'change'])
      .describe('add は足す、remove は消す（どちらも、枠を指すと中の部品も含む）、change は変える'),
    ...targetShape,
    attributes: z
      .array(z.enum(CHANGE_ATTRIBUTES))
      .min(1)
      .optional()
      .describe(
        'change で変えてよい属性。text は文字と値、source は参照元、position は位置、size は大きさ、font は書体と文字の大きさ、visibility は表示の条件、style は色・線・揃えなど、overflow ははみ出し',
      ),
  })
  .strict()
  .superRefine((allow, context) => {
    const report = (message: string) => context.addIssue({ code: 'custom', message });
    checkTarget(allow, report);
    const needsAttributes = allow.operation === 'change' && !isSettingPath(allow.path);
    if (needsAttributes && allow.attributes === undefined) {
      report('部品の change には attributes を書いてください');
    }
    if (!needsAttributes && allow.attributes !== undefined) {
      report('attributes は、部品の change だけに書きます');
    }
  })
  .describe('許す変更1つ');

export const changePlanSchema = z
  .object({
    $schema: z.string().optional().describe('この JSON Schema の場所（エディタの補完用）'),
    planVersion: z.literal(CHANGE_PLAN_VERSION).describe('この形式の版'),
    name: z.string().min(1).describe('変更の名前'),
    description: z.string().optional().describe('変更の目的'),
    form: z.string().min(1).describe('帳票の id'),
    fromVersion: z.number().int().min(1).describe('変更前の版。承認済みの基準と比べる'),
    toVersion: z.number().int().min(1).describe('変更後の版'),
    dataset: z.string().min(1).describe('変更前の、試し刷りのデータの id'),
    datasetAfter: z
      .string()
      .min(1)
      .optional()
      .describe('変更後の、試し刷りのデータの id。項目を足した変更で、データも変えるときだけ書く'),
    allow: z.array(allowSchema).describe('許す変更。ここにない違いは不合格にする'),
    protect: z
      .array(targetSchema)
      .optional()
      .describe(
        '変えてはならない部品と、部品でない項目（/inputs・/texts・/formats など）。allow と重ねると誤りにし、周りの部品の変更に隠れた違いも不合格にする',
      ),
    positionToleranceMm: z
      .number()
      .min(0)
      .optional()
      .describe(`位置と大きさの許す差（mm）。省略すると ${DEFAULT_POSITION_TOLERANCE_MM}`),
    allowPageCountChange: z
      .boolean()
      .optional()
      .describe('ページ数と改ページが変わってよいか。省略すると、変わったら不合格にする'),
  })
  .strict()
  .refine(({ fromVersion, toVersion }) => fromVersion !== toVersion, {
    message: 'fromVersion と toVersion には、違う版を書いてください',
  })
  .describe('帳票の変更で、変えてよいところ');

export type ChangePlan = z.infer<typeof changePlanSchema>;
export type ChangeAllowance = ChangePlan['allow'][number];
export type ChangeTarget = z.infer<typeof targetSchema>;

/** 部品ではない、帳票定義の直下の項目を指す場所か（/inputs・/texts など）。 */
export function isSettingPath(path: string | undefined): boolean {
  return path !== undefined && /^\/(?!(?:body|background|watermark)$)[^/]+$/.test(path);
}

/** 変更許可ファイルの JSON Schema。schema/change-plan.schema.json に書き出す（npm run schema）。 */
export function buildChangePlanJsonSchema(): Readonly<Record<string, unknown>> {
  const { $schema, ...rest } = z.toJSONSchema(changePlanSchema);
  return { $schema, title: 'Paperloom 帳票の変更許可', ...rest };
}
