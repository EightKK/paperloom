import { z } from 'zod';

/**
 * 帳票定義の中で繰り返し使う、値の形の定義。
 * 長さは mm、文字の大きさは pt で表し、名前の最後に単位を付ける（開発標準 4章）。
 */

/** 用紙1辺の上限。A3横（420mm）より少し大きい値にして、入力の誤りを早めに見つける。 */
const MAX_LENGTH_MM = 450;

/**
 * 帳票の版（version）の上限。Java は版を int（32ビット）で読むので、それを超える整数を認めると、
 * ブラウザは 4294967297 のまま、Java は 1 に丸めて、同じ定義が別の版になる。どちらでも同じに読める範囲に揃える。
 */
export const MAX_VERSION = 2147483647;

/** 文字の大きさの範囲。4pt 未満は印刷で読めず、96pt を超える用途は想定しない。 */
const MIN_FONT_PT = 4;
const MAX_FONT_PT = 96;

/** 線の太さの範囲。0.05mm 未満はプリンタで再現できない。 */
const MIN_LINE_MM = 0.05;
const MAX_LINE_MM = 5;

/**
 * 名前（項目・一覧・文言・書式・部品の id など）の形：英字で始まり、英数字と _ だけ。
 * 参照の文法（field-reference.ts）も、$page.sum.項目名 などの名前の部分をこの形で読む。
 */
export const IDENTIFIER_PATTERN = /^[A-Za-z][A-Za-z0-9_]*$/;

export const identifierSchema = z
  .string()
  .regex(IDENTIFIER_PATTERN, '英字で始まり、英数字と _ だけを使う名前にしてください')
  .describe('英字で始まり、英数字と _ だけを使う名前');

export const lengthMmSchema = z
  .number()
  .min(0)
  .max(MAX_LENGTH_MM)
  .describe(`長さ（mm）。0〜${MAX_LENGTH_MM}`);

export const positiveLengthMmSchema = z
  .number()
  .gt(0)
  .max(MAX_LENGTH_MM)
  .describe(`長さ（mm）。0より大きく${MAX_LENGTH_MM}以下`);

export const fontPtSchema = z
  .number()
  .min(MIN_FONT_PT)
  .max(MAX_FONT_PT)
  .describe(`文字の大きさ（pt）。${MIN_FONT_PT}〜${MAX_FONT_PT}`);

export const lineMmSchema = z
  .number()
  .min(MIN_LINE_MM)
  .max(MAX_LINE_MM)
  .describe(`線の太さ（mm）。${MIN_LINE_MM}〜${MAX_LINE_MM}`);

export const colorSchema = z
  .string()
  .regex(/^#[0-9A-Fa-f]{6}$/, '#RRGGBB の形で指定してください')
  .describe('色。#RRGGBB の形');

/**
 * 画像などの参照先。利用側のアプリが解決するので、相対パスの形だけを許す。
 * 「..」で上の階層をたどることや、URLの指定は認めない（開発標準 11章）。
 *
 * 拡張子の大文字・小文字は区別しない。正規表現のフラグ（i）は JSON Schema の pattern に写らず、
 * Java の検証だけが大文字を拒むことになるため、文字の組で書く。
 * 印字データの値（image の field・表の列の image）も、同じ形だけを受け付ける（isAssetPath）。
 *
 * 階層ごとの組の繰り返し（(?:名前\/)*）では書かない。Java の正規表現は組の繰り返しを再帰で調べるので、階層の深い
 * パスで StackOverflowError になる。代わりに、. か / で始まる名前がないことを先読みで確かめる。
 */
const ASSET_PATH_PATTERN =
  /^(?![.\/])(?!.*\/[.\/])[A-Za-z0-9_.\/-]*[A-Za-z0-9_.-]\.(?:[Pp][Nn][Gg]|[Jj][Pp][Ee]?[Gg]|[Ww][Ee][Bb][Pp]|[Ss][Vv][Gg])$/;

export const ASSET_PATH_MESSAGE =
  'png・jpg・webp・svg の相対パスで指定してください（.. や URL は使えません）';

/**
 * 画像の相対パスの形か。
 *
 * @example isAssetPath('logos/company.png') // true
 * @example isAssetPath('../secret.png') // false
 */
export function isAssetPath(path: string): boolean {
  return ASSET_PATH_PATTERN.test(path);
}

export const assetPathSchema = z
  .string()
  .regex(ASSET_PATH_PATTERN, ASSET_PATH_MESSAGE)
  .describe('画像の相対パス。png・jpg・webp・svg');

/**
 * ほかの定義のファイル（派生定義の基の定義・共通部品）の場所の形。書いてあるファイルからの相対パスで、上の階層（..）は
 * たどらない。画像の参照と同じ考え方で、URLの指定も認めない（開発標準 11章）。
 * 階層ごとの組の繰り返しで書かないのも、同じ理由（階層の深いパスで、Java の検証が StackOverflowError になる）。
 */
export const DEFINITION_FILE_PATTERN =
  /^(?:\.\/)?(?![.\/])(?!.*\/[.\/])[A-Za-z0-9_.\/-]*[A-Za-z0-9_.-]\.json$/;

/**
 * 印字データの値への参照。文法は field-reference.ts を参照。
 * ここでは文字の種類だけを確かめ、意味の検証は reference ルールで行う。
 */
export const fieldReferenceSchema = z
  .string()
  .regex(/^\$?[A-Za-z][A-Za-z0-9_.]*$/, '項目名か $page.number などの参照を指定してください')
  .describe(
    '印字データの項目名。$page.number・$page.count・$page.isLast・$page.sum.項目・$page.carriedSum.項目・$list.一覧.count・$list.一覧.sum.項目・$record.number・$record.count・$text.名前・$copy.label・$copy.id・$copy.number・$copy.count も使える',
  );

export const horizontalAlignSchema = z
  .enum(['left', 'center', 'right', 'distribute'])
  .describe('横方向の揃え。distribute は均等割付');

export const verticalAlignSchema = z.enum(['top', 'middle', 'bottom']).describe('縦方向の揃え');

export const lineStyleSchema = z.enum(['solid', 'dashed', 'dotted']).describe('線の種類');
