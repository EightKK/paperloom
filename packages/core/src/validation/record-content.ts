import { findBarcodeProblem, type BarcodeSymbology } from '../barcode/render-barcode.js';
import type { Component, FixedTableColumn, TableColumn } from '../definition/components.js';
import { DEFAULTS } from '../definition/defaults.js';
import type { FontKey } from '../definition/fonts.js';
import type { FormData, ScalarValue } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { ASSET_PATH_MESSAGE, isAssetPath } from '../definition/primitives.js';
import type { FormatSpec } from '../definition/value-format.js';
import { parseFieldReference } from '../values/field-reference.js';
import { formatValue } from '../values/format-value.js';
import { ownValue } from '../values/own-value.js';
import { describeUnsupportedCharacters, findUnsupportedCharacters } from './font-coverage.js';
import { createError, createWarning, type Issue } from './issue.js';
import { walkComponents } from './walk-components.js';

/**
 * 印字データの中身を、帳票定義の描き方に照らして確かめる（描く前に分かる問題を先に知らせる）。
 * - data.barcode_invalid：バーコードにする値が、その種類のバーコードにできない（GS1 の AI の桁数・チェックデジット・日付など）。
 *   qrcode・datamatrix・pdf417 は確かめない（入りきらないときだけ描けず、描画のときに分かるため）
 * - data.unsupported_character：値の文字が、その値を描く部品の書体にない
 * どちらも警告。描画すると、前者は赤い枠（render.barcode_invalid）、後者は別の書体の字形になるか、描かれない。
 * - data.invalid_asset_path：画像（image の field）の値が、画像の相対パスの形でない（エラー）。
 *   URL や .. を読ませないため（開発標準 11章）
 */

/** 値の在りか。帳票の values の項目か、一覧の行の項目。 */
export type ValueSource =
  | { readonly kind: 'value'; readonly key: string }
  | { readonly kind: 'list'; readonly list: string; readonly field: string };

interface BarcodeTarget {
  readonly source: ValueSource;
  readonly symbology: BarcodeSymbology;
  readonly errorCorrection: 'L' | 'M' | 'Q' | 'H' | undefined;
  /** 表の列のバーコードは format だけを当てる。barcode 部品は値をそのまま使う。 */
  readonly format: FormatSpec | undefined;
}

interface TextTarget {
  readonly source: ValueSource;
  /** この値を描く書体（重複なし、部品の出てきた順）。 */
  readonly fonts: FontKey[];
}

/** 帳票定義から、確かめる値の一覧を作る。印字データが何件でも、1回だけ作る。 */
export interface ContentTargets {
  /** 画像のパスを持つ values の項目（image の field）。 */
  readonly images: readonly ValueSource[];
  readonly barcodes: readonly BarcodeTarget[];
  readonly texts: readonly TextTarget[];
}

export function contentTargetsOf(definition: FormDefinition): ContentTargets {
  const collector = new TargetCollector(definition.font ?? DEFAULTS.font);
  for (const { component } of walkComponents(definition)) {
    collector.addComponent(component);
  }
  const watermark = definition.watermark;
  if (watermark?.field !== undefined) {
    collector.addText(valueSourceOf(watermark.field), watermark.font);
  }
  return collector.targets();
}

/** 部品をたどりながら、確かめる値を集める。同じ値を描く書体は1つの対象にまとめる。 */
class TargetCollector {
  private readonly images: ValueSource[] = [];
  private readonly barcodes: BarcodeTarget[] = [];
  private readonly texts = new Map<string, TextTarget>();

  constructor(private readonly formFont: FontKey) {}

  addComponent(component: Component): void {
    if (component.type === 'text' && component.field !== undefined) {
      this.addText(valueSourceOf(component.field), component.font);
    } else if (component.type === 'image' && component.field !== undefined) {
      const source = valueSourceOf(component.field);
      if (source !== undefined) this.images.push(source);
    } else if (component.type === 'barcode' && component.field !== undefined) {
      this.addBarcode(valueSourceOf(component.field), component, undefined);
    } else if (component.type === 'table' || component.type === 'fixedTable') {
      const columns: readonly (TableColumn | FixedTableColumn)[] = component.columns;
      for (const column of columns) {
        const source: ValueSource = { kind: 'list', list: component.source, field: column.field };
        if (column.barcode === undefined) this.addText(source, component.font);
        else this.addBarcode(source, column.barcode, column.format);
        // 下段（2段の明細）はいつも文字で描く。
        if (column.lower !== undefined) {
          this.addText(
            { kind: 'list', list: component.source, field: column.lower.field },
            component.font,
          );
        }
      }
    }
  }

  /** 値を描く書体を足す。font を省略した部品は帳票全体の書体。 */
  addText(source: ValueSource | undefined, font: FontKey | undefined): void {
    if (source === undefined) return;
    const key = sourceKeyOf(source);
    const target = this.texts.get(key) ?? { source, fonts: [] };
    const resolved = font ?? this.formFont;
    if (!target.fonts.includes(resolved)) target.fonts.push(resolved);
    this.texts.set(key, target);
  }

  private addBarcode(
    source: ValueSource | undefined,
    spec: {
      readonly symbology: BarcodeSymbology;
      readonly errorCorrection?: BarcodeTarget['errorCorrection'];
    },
    format: FormatSpec | undefined,
  ): void {
    if (source === undefined) return;
    this.barcodes.push({
      source,
      symbology: spec.symbology,
      errorCorrection: spec.errorCorrection,
      format,
    });
  }

  targets(): ContentTargets {
    return { images: this.images, barcodes: this.barcodes, texts: [...this.texts.values()] };
  }
}

/** 帳票の values の項目を指す参照だけを、値の在りかにする（$page などは印字データの値ではない）。 */
function valueSourceOf(field: string): ValueSource | undefined {
  const parsed = parseFieldReference(field);
  return parsed?.kind === 'value' ? { kind: 'value', key: parsed.key } : undefined;
}

function sourceKeyOf(source: ValueSource): string {
  return source.kind === 'value' ? `values/${source.key}` : `lists/${source.list}/${source.field}`;
}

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
