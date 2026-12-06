import { findBarcodeProblem } from '../barcode/render-barcode.js';
import type { FormData, ScalarValue } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { ASSET_PATH_MESSAGE, isAssetPath } from '../definition/primitives.js';
import { formatValue } from '../values/format-value.js';
import { ownValue } from '../values/own-value.js';
import type { BarcodeTarget, ContentTargets, TextTarget, ValueSource } from './content-targets.js';
import { describeUnsupportedCharacters, findUnsupportedCharacters } from './font-coverage.js';
import { createError, createWarning, type Issue } from './issue.js';

/**
 * 印字データの中身を、帳票定義の描き方に照らして確かめる（描く前に分かる問題を先に知らせる）。
 * - data.barcode_invalid：バーコードにする値が、その種類のバーコードにできない（GS1 の AI の桁数・チェックデジット・日付など）。
 *   qrcode・datamatrix・pdf417 は確かめない（入りきらないときだけ描けず、描画のときに分かるため）
 * - data.unsupported_character：値の文字が、その値を描く部品の書体にない
 * どちらも警告。描画すると、前者は赤い枠（render.barcode_invalid）、後者は別の書体の字形になるか、描かれない。
 * - data.invalid_asset_path：画像（image の field）の値が、画像の相対パスの形でない（エラー）。
 *   URL や .. を読ませないため（開発標準 11章）
 */

/** 1件の印字データの、値の在りかごとの値と場所。一覧の項目は行の順に並べる。 */
function valuesAt(
  source: ValueSource,
  data: FormData,
  basePath: string,
): { readonly value: ScalarValue | undefined; readonly path: string }[] {
  if (source.kind === 'value') {
    return [
      { value: ownValue(data.values ?? {}, source.key), path: `${basePath}/values/${source.key}` },
    ];
  }
  return (ownValue(data.lists ?? {}, source.list) ?? []).map((row, index) => ({
    value: ownValue(row, source.field),
    path: `${basePath}/lists/${source.list}/${index}/${source.field}`,
  }));
}

/** 1件の印字データについて、画像・バーコード・文字の問題を、この順で返す。 */
export function checkRecordContent(
  definition: FormDefinition,
  targets: ContentTargets,
  data: FormData,
  basePath: string,
): Issue[] {
  return [
    ...targets.images.flatMap((source) => checkImagePaths(source, data, basePath)),
    ...targets.barcodes.flatMap((target) => checkBarcodes(definition, target, data, basePath)),
    ...targets.texts.flatMap((target) => checkCharacters(target, data, basePath)),
  ];
}

/** 画像のパスの形。空なら描かないので確かめない。文字列でない値は型の検証（data.type_mismatch）に任せる。 */
function checkImagePaths(source: ValueSource, data: FormData, basePath: string): Issue[] {
  return valuesAt(source, data, basePath).flatMap(({ value, path }) =>
    typeof value !== 'string' || value === '' || isAssetPath(value)
      ? []
      : [createError('data.invalid_asset_path', path, `画像「${value}」：${ASSET_PATH_MESSAGE}`)],
  );
}

function checkBarcodes(
  definition: FormDefinition,
  target: BarcodeTarget,
  data: FormData,
  basePath: string,
): Issue[] {
  return valuesAt(target.source, data, basePath).flatMap(({ value, path }) => {
    const text = barcodeTextOf(value ?? null, target, definition);
    if (text === '') return [];
    const problem = findBarcodeProblem({
      symbology: target.symbology,
      value: text,
      errorCorrection: target.errorCorrection,
    });
    return problem === undefined
      ? []
      : [
          createWarning(
            'data.barcode_invalid',
            path,
            `${problem}。バーコードの種類：${target.symbology}`,
          ),
        ];
  });
}

/** 描画と同じ値：barcode 部品は値をそのまま文字に、表の列は format だけを当てる。 */
function barcodeTextOf(
  value: ScalarValue,
  target: BarcodeTarget,
  definition: FormDefinition,
): string {
  if (target.source.kind === 'value') return value === null ? '' : String(value);
  return formatValue(value, { format: target.format }, definition.formats ?? {});
}

function checkCharacters(target: TextTarget, data: FormData, basePath: string): Issue[] {
  return valuesAt(target.source, data, basePath).flatMap(({ value, path }) => {
    if (typeof value !== 'string') return [];
    const reasons = target.fonts.flatMap((font) => {
      const missing = findUnsupportedCharacters(font, value);
      return missing.length === 0 ? [] : [describeUnsupportedCharacters(font, missing)];
    });
    return reasons.length === 0
      ? []
      : [
          createWarning(
            'data.unsupported_character',
            path,
            `${reasons.join('。')}。ブラウザでは端末にある別の書体で描き、Java の PDF では読み込んだ他の書体にあればその字形で描き、なければ描きません（幅だけ空けます）。見た目が変わるか文字が欠けるので、字形の近い文字に置き換えるか、その文字のある書体を選んでください`,
          ),
        ];
  });
}
