import { z } from 'zod';
import { scalarValueSchema } from './form-data.js';

/**
 * 描画の記録（ADR 0009）。どのページのどこに何を描いたかを、ブラウザ（@paperloom/vue の collectRenderTrace）と
 * Java（RenderOptions の onRenderTrace）が同じ形で書き出す。帳票のテストと、2つの描き方の突き合わせに使う。
 *
 * 「項目がない」は、その部品に当てはまらないこと、null は、当てはまるのに測れなかったことを表す。
 * 測れなかったことを 0 と書くと、はみ出していない・左上にある、と読み違えるため。
 */

export const RENDER_TRACE_VERSION = 1;

/** 描いたものの種類。部品の type と、部品ではないもの（表のセル・透かしなど）。 */
export const TRACE_TYPES = [
  'box',
  'stack',
  'row',
  'text',
  'line',
  'rect',
  'rule',
  'spacer',
  'image',
  'barcode',
  'table',
  'fixedTable',
  'headerCell',
  'groupHeader',
  'cell',
  'emptyText',
  'background',
  'watermark',
  'pageNumber',
] as const;

export const HIDDEN_REASONS = [
  'condition',
  'parentHidden',
  'repeated',
  'merged',
  'emptyValue',
  'notPrinted',
  'renderError',
] as const;

export const PAGE_BREAK_REASONS = [
  'record',
  'copy',
  'rowsPerPage',
  'sheetFull',
  'noSpace',
  'tallContent',
  'spacer',
  'forced',
] as const;

/** 改ページで守れなかった、同じページに置く指定。 */
export const RELAXED_RULES = ['keepTogether', 'keepWithNext', 'keepWithPrevious'] as const;

const pageSchema = z
  .number()
  .int()
  .min(1)
  .nullable()
  .describe(
    '何ページ目か（1 から）。ブラウザで描いた flow の帳票は、改ページを印刷のときに Chrome が決めるので null',
  );
const recordIndexSchema = z.number().int().min(0).describe('印字データの何件目か（0 から）');
const copyIdSchema = z.string().describe('複写式（copies）の帳票で、どの部か（copies の id）');
const indexSchema = z.number().int().min(0);

const boundsSchema = z
  .object({
    x: z.number().describe('左端（mm）'),
    y: z.number().describe('上端（mm）'),
    width: z.number().min(0).describe('幅（mm）'),
    height: z.number().min(0).describe('高さ（mm）'),
  })
  .strict()
  .describe('用紙の左上からの位置と大きさ（mm）');

const overflowSchema = z
  .object({
    width: z.number().min(0).describe('横にはみ出した長さ（mm）。収まっていれば 0'),
    height: z
      .number()
      .min(0)
      .optional()
      .describe('縦にはみ出した長さ（mm）。収まっていれば 0。row は横だけを測るので書かない'),
  })
  .strict();

const traceEntrySchema = z
  .object({
    path: z
      .string()
      .describe(
        '帳票定義の中の場所（JSON Pointer）。表の見出しは /columns/番号/header、下段は /columns/番号/lower、グループの見出しは /group/header',
      ),
    type: z
      .enum(TRACE_TYPES)
      .describe(
        '描いたものの種類。部品の type か、headerCell・groupHeader・cell などの部品でないもの',
      ),
    componentId: z
      .string()
      .optional()
      .describe('部品の id。表のセルでは表の id。id のない部品では書かない'),
    page: pageSchema,
    recordIndex: recordIndexSchema,
    copyId: copyIdSchema.optional(),
    slotIndex: indexSchema
      .optional()
      .describe('ラベル用紙（labelSheet）で、用紙の何番目の面か（0 から。使用済みの面も数える）'),
    rowIndex: indexSchema
      .optional()
      .describe(
        '表の行のセルで、一覧の何行目か（0 から。ページで区切らずに数える）。グループの見出しでは、グループの最初の行',
      ),
    continued: z
      .literal(true)
      .optional()
      .describe(
        '前のページの続き（ページの境で分けた部品と、繰り返した見出し・グループの見出し）なら true',
      ),
    visible: z.boolean().describe('描いたか'),
    hiddenReason: z
      .enum(HIDDEN_REASONS)
      .optional()
      .describe(
        '描かなかった理由。condition は when を満たさない、parentHidden は親の部品を描かない、repeated は hideRepeated、merged は横に結合したセルの範囲に入る列、emptyValue は値が空、notPrinted は印刷しない下地、renderError は描けない値や画像',
      ),
    sourceField: z.string().optional().describe('値の参照元（field）。表のセルでは行の項目名'),
    value: scalarValueSchema
      .optional()
      .describe('書式を当てる前の値。値を記録する指定をしたときだけ書く'),
    displayText: z
      .string()
      .nullable()
      .optional()
      .describe(
        '描いた文字か、バーコードにした値。値を記録する指定をしたときだけ書く。測れないときは null',
      ),
    boundsMm: boundsSchema
      .nullable()
      .optional()
      .describe(
        '回した後の外接矩形。印字位置の補正は含まない。測れないときと、複数のページに分かれる部品では null',
      ),
    fontPt: z
      .number()
      .min(0)
      .nullable()
      .optional()
      .describe('実際に描いた文字の大きさ（pt。縮めた後）。測れないときは null'),
    overflowMm: overflowSchema
      .nullable()
      .optional()
      .describe(
        '枠からはみ出した長さ。高さの決まった枠の文字・桁枠・fixedTable のセル・row で書く。高さを決めない shrink の文字は、はみ出したときだけ書く。切ることを選んだ文字（fit: clip）では書かない',
      ),
  })
  .strict()
  .describe('描いたもの（描かなかったもの）1件');

const pageBreakSchema = z
  .object({
    page: z.number().int().min(2).describe('この改ページで始まるページ（1 から数える）'),
    recordIndex: recordIndexSchema,
    copyId: copyIdSchema.optional(),
    reason: z
      .enum(PAGE_BREAK_REASONS)
      .describe(
        '改ページの理由。record は次の件、copy は次の部、rowsPerPage は1ページの行数、sheetFull はラベル用紙の面を使い切った、noSpace は残りに入らない、tallContent は1ページより高いものの続き、spacer は空白がページの境を越えた、forced は表の改ページの指定（group の pageBreak、rowBreaks の pageBreakBefore）',
      ),
    path: z.string().optional().describe('flow の帳票で、改ページの原因になった部品の場所'),
    rowIndex: indexSchema
      .optional()
      .describe('表の途中の改ページで、このページの最初の行が一覧の何行目か（0 から）'),
    relaxedRules: z
      .array(z.enum(RELAXED_RULES))
      .min(1)
      .optional()
      .describe(
        '表の改ページで守れなかった、同じページに置く指定。keepTogether はグループを1ページにまとめる、keepWithNext と keepWithPrevious は rowIndex の行と前の行を同じページに置く。1ページに入らないときと、必ず改ページする指定があるときに守れない',
      ),
  })
  .strict();

export const renderTraceSchema = z
  .object({
    traceVersion: z.literal(RENDER_TRACE_VERSION).describe('この形式の版'),
    renderer: z.enum(['browser', 'java']).describe('描いたもの'),
    formId: z.string().describe('帳票の id'),
    formVersion: z.number().int().min(1).describe('帳票定義の版'),
    jobIndex: indexSchema.describe('1つの PDF にまとめた帳票の何番目か（0 から）'),
    includesValues: z.boolean().describe('印字データの値と表示した文字を記録したか'),
    pageCount: z
      .number()
      .int()
      .min(0)
      .nullable()
      .describe('この帳票のページ数。ブラウザで描いた flow の帳票では null'),
    pageBreaks: z
      .array(pageBreakSchema)
      .nullable()
      .describe('改ページの一覧。ブラウザで描いた flow の帳票では null'),
    entries: z.array(traceEntrySchema).describe('描いたものの一覧。並び順に意味はない'),
  })
  .strict()
  .describe('帳票1つを描いた記録');

export type RenderTrace = z.infer<typeof renderTraceSchema>;
export type TraceEntry = z.infer<typeof traceEntrySchema>;
export type TracePageBreak = z.infer<typeof pageBreakSchema>;
export type TraceBounds = z.infer<typeof boundsSchema>;
export type TraceOverflow = z.infer<typeof overflowSchema>;
export type HiddenReason = (typeof HIDDEN_REASONS)[number];
