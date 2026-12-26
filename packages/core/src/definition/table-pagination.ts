import { z } from 'zod';
import { valueTextShape } from './component-shapes.js';
import { conditionSchema } from './condition.js';
import { DEFAULTS } from './defaults.js';
import { colorSchema, fieldReferenceSchema } from './primitives.js';

/**
 * 流し込み型の表（table）の、行のまとまり（group）と行ごとの改ページの指定（rowBreaks）。
 * どの行の前で改ページするか・しないかは values/table-row-plan.ts で決め、2つの描画が同じ結果を使う（ADR 0016）。
 */

/** 1つの表に書ける行ごとの改ページの指定の上限。条件の数がこれを超える表は、データの側で行の種類をまとめる。 */
export const MAX_ROW_BREAKS = 20;

export const ROW_BREAK_RULES = ['pageBreakBefore', 'keepWithPrevious', 'keepWithNext'] as const;

export const tableGroupHeaderSchema = z
  .object({
    field: fieldReferenceSchema.describe(
      '見出しに描く、一覧の行の項目名。まとまりの最初の行の値を使う',
    ),
    ...valueTextShape,
    fill: colorSchema.optional().describe('見出しの背景の色'),
    color: colorSchema.optional().describe('見出しの文字の色'),
    bold: z
      .boolean()
      .optional()
      .describe(`見出しを太字にするか。省略すると ${String(DEFAULTS.tableGroupHeaderBold)}`),
  })
  .strict()
  .describe(
    'グループの見出し。グループの最初の行の上に、表の幅いっぱいの1行として描く。グループが次のページに続くときは、列の見出しの下にもう一度描く',
  );

export const tableGroupSchema = z
  .object({
    by: fieldReferenceSchema.describe(
      'グループを分ける、一覧の行の項目名。前の行と値が変わったところで区切る（並べ替えない）。値が空の行（総合計の行など）はどのグループにも入れず、見出しを付けない',
    ),
    header: tableGroupHeaderSchema,
    keepTogether: z
      .boolean()
      .optional()
      .describe(
        'グループを1つのページにまとめるか。ページの残りに入らなければ、次のページから始める。1ページに入らないグループは分ける。flow の帳票の、途中で改ページできる場所でだけ使える。省略すると false',
      ),
    pageBreak: z
      .boolean()
      .optional()
      .describe(
        'グループごとに改ページするか。flow の帳票の、途中で改ページできる場所でだけ使える。省略すると false',
      ),
  })
  .strict()
  .describe('行のまとまり（得意先ごとなど）。一覧は、変換の側でまとまりの順に並べておく');

export const rowBreakSchema = z
  .object({
    when: conditionSchema.describe(
      'この指定を使う行の条件。field には一覧の行の項目名だけを書く（$ で始まる参照は使えない）',
    ),
    rule: z
      .enum(ROW_BREAK_RULES)
      .describe(
        'pageBreakBefore は行の前で必ず改ページする。keepWithPrevious は前の行と、keepWithNext は次の行と同じページに置く（1ページに入らないときは分ける）。同じグループの中の行にだけ効く。どのグループにも入らない行の keepWithPrevious は、前のグループの最後の行と同じページに置く',
      ),
  })
  .strict()
  .describe('行ごとの改ページの指定');

/** table に書ける、グループと改ページの項目。 */
export const tablePaginationShape = {
  group: tableGroupSchema.optional(),
  rowBreaks: z
    .array(rowBreakSchema)
    .min(1)
    .max(MAX_ROW_BREAKS)
    .optional()
    .describe(
      '行の値による改ページの指定（例：小計の行を前の明細と同じページに置く）。rowStyles と違い、条件を満たしたものをすべて使う。flow の帳票の、途中で改ページできる場所でだけ使える',
    ),
};
