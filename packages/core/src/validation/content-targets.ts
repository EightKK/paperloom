import { mergedCellsOf } from '../definition/table-columns.js';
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
import type { ValueTextOptions } from '../values/format-value.js';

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

/**
 * 値を文字として描く1つの描き方。同じ値でも、部品ごとに書体も書式も違うことがあり、印字する文字は描き方ごとに決まる
 * （map の書式で別の文字に変わる、prefix・suffix が付く、など）。
 */
export interface TextUse {
  readonly font: FontKey;
  /**
   * 値を印字する文字にする指定。text 部品と表の段（上段・下段）の format・prefix・suffix・emptyText。
   * 透かしは書式を使わず値をそのまま描くので、どれも持たない。
   */
  readonly options: ValueTextOptions;
}

/** 文字として描く値と、その描き方。 */
export interface TextTarget {
  readonly source: ValueSource;
  /** この値の描き方（同じ書体・書式のものは1つにまとめ、部品の出てきた順）。 */
  readonly uses: readonly TextUse[];
}

/** 帳票定義から集めた、確かめる値の一覧。 */
export interface ContentTargets {
  /** 部品と透かしの field が参照する合計・頁計・繰越。 */
  readonly sums: ReadonlySet<string>;
  /** 画像のパスを持つ、values の項目（image の field）と一覧の行の項目（表の列の image）。 */
  readonly images: readonly ValueSource[];
  readonly barcodes: readonly BarcodeTarget[];
  readonly texts: readonly TextTarget[];
}

/**
 * 帳票定義から、集計・画像のパス・バーコード・文字として描く値の一覧を作る。部品の出てきた順に並ぶ。
 *
 * @example contentTargetsOf(definition).barcodes[0]?.source // { kind: 'value', key: 'code' }
 */
export function contentTargetsOf(definition: FormDefinition): ContentTargets {
  const collector = new TargetCollector(definition.font ?? DEFAULTS.font);
  for (const { component } of walkComponents(definition)) {
    if ('field' in component) collector.addSum(component.field);
    collector.addComponent(component);
  }
  const watermark = definition.watermark;
  if (watermark?.field !== undefined) {
    // 透かしは書式を使わず、値をそのまま描く（vue の watermarkTextOf と同じ）。
    collector.addSum(watermark.field);
    collector.addText(valueSourceOf(watermark.field), watermark.font, {});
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

/** 部品をたどりながら、確かめる値を集める。同じ値の描き方は1つの対象にまとめる。 */
class TargetCollector {
  private readonly sums = new Set<string>();
  private readonly images: ValueSource[] = [];
  private readonly barcodes: BarcodeTarget[] = [];
  private readonly texts = new Map<string, { readonly source: ValueSource; uses: TextUse[] }>();

  constructor(private readonly formFont: FontKey) {}

  addSum(field?: string): void {
    if (field === undefined) return;
    const kind = parseFieldReference(field)?.kind;
    if (kind === 'listSum' || kind === 'pageSum' || kind === 'pageCarriedSum') this.sums.add(field);
  }

  addComponent(component: Component): void {
    if (component.type === 'text' && component.field !== undefined) {
      this.addText(valueSourceOf(component.field), component.font, component);
    } else if (component.type === 'image' && component.field !== undefined) {
      const source = valueSourceOf(component.field);
      if (source !== undefined) this.images.push(source);
    } else if (component.type === 'barcode' && component.field !== undefined) {
      this.addBarcode(valueSourceOf(component.field), component, undefined);
    } else if (component.type === 'table' || component.type === 'fixedTable') {
      const columns: readonly (TableColumn | FixedTableColumn)[] = component.columns;
      for (const column of columns) {
        const source: ValueSource = { kind: 'list', list: component.source, field: column.field };
        if (column.barcode !== undefined) {
          this.addBarcode(source, column.barcode, column.format);
        } else if ('image' in column && column.image !== undefined) {
          // 画像の列は、値を画像のパスとして確かめる（image 部品の field と同じ）。
          this.images.push(source);
        } else {
          this.addText(source, component.font, column);
        }
        // 下段（2段の明細）はいつも文字で描き、下段の書式と前後の文言を当てる。
        if (column.lower !== undefined) {
          this.addText(
            { kind: 'list', list: component.source, field: column.lower.field },
            component.font,
            column.lower,
          );
        }
      }
      const header = component.type === 'table' ? component.group?.header : undefined;
      if (header !== undefined) {
        const source: ValueSource = { kind: 'list', list: component.source, field: header.field };
        this.addText(source, component.font, header);
      }
      for (const { cell } of mergedCellsOf(component)) {
        const source: ValueSource = { kind: 'list', list: component.source, field: cell.field };
        this.addText(source, component.font, cell);
      }
    }
  }

  /**
   * 値の描き方を足す。font を省略した部品は帳票全体の書体。
   *
   * @param owner 値を文字にする指定を持つもの（text 部品・表の段）。format・prefix・suffix・emptyText だけを使う
   */
  addText(
    source: ValueSource | undefined,
    font: FontKey | undefined,
    owner: ValueTextOptions,
  ): void {
    if (source === undefined) return;
    const key = sourceKeyOf(source);
    const target = this.texts.get(key) ?? { source, uses: [] };
    const use: TextUse = {
      font: font ?? this.formFont,
      options: {
        format: owner.format,
        prefix: owner.prefix,
        suffix: owner.suffix,
        emptyText: owner.emptyText,
      },
    };
    // 同じ描き方を何度も書式に通さないよう、1つにまとめる（同じ値を見出しと本文の両方に描く、など）。
    const useKey = JSON.stringify(use);
    if (!target.uses.some((known) => JSON.stringify(known) === useKey)) target.uses.push(use);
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
    return {
      sums: this.sums,
      images: this.images,
      barcodes: this.barcodes,
      texts: [...this.texts.values()],
    };
  }
}

/** 帳票の values の項目を指す参照だけを、値の在りかにする（$page などは印字データの値ではない）。 */
function valueSourceOf(field: string): ValueSource | undefined {
  const parsed = parseFieldReference(field);
  return parsed?.kind === 'value' ? { kind: 'value', key: parsed.key } : undefined;
}
