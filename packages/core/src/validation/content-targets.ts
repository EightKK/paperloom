import type { BarcodeSymbology } from '../barcode/render-barcode.js';
import type {
  BarcodeComponent,
  Component,
  FixedTableColumn,
  TableColumn,
} from '../definition/components.js';
import { DEFAULTS } from '../definition/defaults.js';
import type { FontKey } from '../definition/fonts.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { FormatSpec } from '../definition/value-format.js';
import { walkComponents } from '../definition/walk-components.js';
import { parseFieldReference } from '../values/field-reference.js';

/**
 * 印字データの中身を確かめる対象（record-content.ts）を、帳票定義から集める。
 * どの値を画像のパス・バーコード・文字として描くかは帳票定義だけで決まるので、印字データが何件でも1回だけ集める。
 * 試験用の印字データ（generate-sample-data.ts）も、バーコード・画像に使う項目を知るためにこれを使う。
 */

/** 値の在りか。帳票の values の項目か、一覧の行の項目。 */
export type ValueSource =
  | { readonly kind: 'value'; readonly key: string }
  | { readonly kind: 'list'; readonly list: string; readonly field: string };

/** バーコードにする値と、その描き方。 */
export interface BarcodeTarget {
  readonly source: ValueSource;
  readonly symbology: BarcodeSymbology;
  readonly errorCorrection: BarcodeComponent['errorCorrection'];
  /** 表の列のバーコードは format だけを当てる。barcode 部品は値をそのまま使う。 */
  readonly format: FormatSpec | undefined;
}

/** 文字として描く値と、その書体。 */
export interface TextTarget {
  readonly source: ValueSource;
  /** この値を描く書体（重複なし、部品の出てきた順）。 */
  readonly fonts: FontKey[];
}

/** 帳票定義から集めた、確かめる値の一覧。 */
export interface ContentTargets {
  /** 画像のパスを持つ values の項目（image の field）。 */
  readonly images: readonly ValueSource[];
  readonly barcodes: readonly BarcodeTarget[];
  readonly texts: readonly TextTarget[];
}

/**
 * 帳票定義から、画像のパス・バーコード・文字として描く値の一覧を作る。部品の出てきた順に並ぶ。
 *
 * @example contentTargetsOf(definition).barcodes[0]?.source // { kind: 'value', key: 'code' }
 */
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

/**
 * 値の在りかを、1つの文字列にする。同じ項目を指す在りかは同じ文字列になるので、辞書や集合の名前に使う。
 *
 * @example sourceKeyOf({ kind: 'list', list: 'lines', field: 'code' }) // 'lists/lines/code'
 */
export function sourceKeyOf(source: ValueSource): string {
  return source.kind === 'value' ? `values/${source.key}` : `lists/${source.list}/${source.field}`;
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
