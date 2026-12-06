import {
  DEFAULTS,
  findRepeatedCells,
  findRowStyle,
  resolveLabel,
  type FixedTableColumn,
  type FixedTableComponent,
  type NamedFormats,
  type Row,
  type TextComponent,
} from '@paperloom/core';
import { cellBarcodeValueOf, cellTextOf } from '../values/component-text.js';
import { tierBoxesOf, type CellBox, type FixedTableLayout } from './fixed-table-layout.js';

/** 固定行数の表に描くセル1つ分の情報。位置は表の左上からの mm。 */
export interface FixedTableCell extends CellBox {
  readonly key: string;
  readonly text: string;
  readonly fontPt: number;
  readonly align: NonNullable<TextComponent['align']>;
  readonly fit: NonNullable<FixedTableColumn['fit']>;
  readonly bold: boolean;
  /** 文字の色。省略すると既定の色。 */
  readonly color: string | undefined;
}

/** 行の書式（rowStyles）の背景。表の幅いっぱいに、行の高さで敷く。位置は表の左上からの mm。 */
export interface FixedTableRowFill {
  readonly key: string;
  readonly yMm: number;
  readonly heightMm: number;
  readonly fill: string;
}

/** 1つの行の1つの列の表示の文字。バーコードの列の上段は、バーコードにする値。下段のない列は lower がない。 */
export interface ColumnTexts {
  readonly upper: string;
  readonly lower: string | undefined;
}

/**
 * 表の本体の、行ごと・列ごとの表示の文字と、hideRepeated で表示しないセル。文字のセル（fixedTableCells）と
 * バーコード（fixedTableBarcodes）が同じものを使い、どのセルを隠すかが2つの間でずれないようにする。
 */
export interface FixedTableBody {
  readonly rows: readonly Row[];
  readonly texts: readonly (readonly ColumnTexts[])[];
  readonly hidden: readonly (readonly boolean[])[];
}

/** セルの文字の書式のうち、行で決まるもの（行の書式）。 */
interface CellStyle {
  readonly fontPt: number;
  readonly bold: boolean;
  readonly color: string | undefined;
}

/**
 * 表の本体（データのある行）の表示の文字と、隠すセルを決める。
 *
 * @example fixedTableBodyOf(table, scope.page?.rows ?? [], definition.formats)
 */
export function fixedTableBodyOf(
  table: FixedTableComponent,
  rows: readonly Row[],
  formats: NamedFormats = {},
): FixedTableBody {
  const texts = fixedTableTextsOf(table, rows, formats);
  return { rows, texts, hidden: hiddenCellsOf(table, texts) };
}

/** 見出し行と、データのある行のセルを作る。データのない行は罫線だけを描く。 */
export function fixedTableCells(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  body: FixedTableBody,
  texts: Readonly<Record<string, string>> = {},
): FixedTableCell[] {
  const fontPt = table.fontPt ?? DEFAULTS.tableFontPt;
  const headerFontPt = table.headerFontPt ?? fontPt;
  const headerCells =
    layout.headerHeightMm > 0 ? headerCellsOf(table, layout, headerFontPt, texts) : [];
  const { texts: bodyTexts, hidden } = body;
  const bodyCells = body.rows.flatMap((row, rowIndex) => {
    const rowStyle = findRowStyle(table.rowStyles, row);
    const style: CellStyle = { fontPt, bold: rowStyle?.bold === true, color: rowStyle?.color };
    return table.columns.flatMap((column, columnIndex): FixedTableCell[] => {
      if (hidden[rowIndex]?.[columnIndex] === true) return [];
      const box = layout.columns[columnIndex];
      if (box === undefined) return [];
      const tiers = tierBoxesOf(box, layout.rowTopsMm[rowIndex] ?? 0, table.rowHeightMm);
      const cellTexts = bodyTexts[rowIndex]?.[columnIndex] ?? { upper: '', lower: undefined };
      const key = `cell-${rowIndex}-${columnIndex}`;
      return [
        // バーコードの上段は、文字の代わりに fixedTableBarcodes で描く。
        ...(column.barcode === undefined
          ? [{ ...tiers.upper, ...style, key, text: cellTexts.upper, ...upperFitOf(column) }]
          : []),
        ...lowerCellsOf(column, tiers.lower, `${key}-lower`, cellTexts.lower ?? '', style),
      ];
    });
  });
  return [...headerCells, ...bodyCells];
}

function upperFitOf(column: FixedTableColumn): Pick<FixedTableCell, 'align' | 'fit'> {
  return {
    align: column.align ?? DEFAULTS.horizontalAlign,
    fit: column.fit ?? DEFAULTS.fixedTableCellFit,
  };
}

/** 下段のセル。下段のない列では何も描かない。 */
function lowerCellsOf(
  column: FixedTableColumn,
  box: CellBox | undefined,
  key: string,
  text: string,
  style: CellStyle,
): FixedTableCell[] {
  const lower = column.lower;
  if (lower === undefined || box === undefined) return [];
  return [
    {
      ...box,
      ...style,
      key,
      text,
      align: lower.align ?? DEFAULTS.horizontalAlign,
      fit: lower.fit ?? DEFAULTS.fixedTableCellFit,
    },
  ];
}

/** 行ごと・列ごとの表示の文字。バーコードの列の上段は、バーコードにする値（format だけを当てたもの）。 */
function fixedTableTextsOf(
  table: FixedTableComponent,
  rows: readonly Row[],
  formats: NamedFormats,
): ColumnTexts[][] {
  return rows.map((row) =>
    table.columns.map((column) => ({
      upper:
        column.barcode === undefined
          ? cellTextOf(column, row, formats)
          : cellBarcodeValueOf(column, row, formats),
      lower: column.lower === undefined ? undefined : cellTextOf(column.lower, row, formats),
    })),
  );
}

/**
 * hideRepeated で表示しないセル（上段と下段をまとめて隠す）。hideRepeated の列がなければ計算しない。
 * 下段のある列は、上段と下段の組で前の行と比べる。
 */
function hiddenCellsOf(
  table: FixedTableComponent,
  texts: readonly (readonly ColumnTexts[])[],
): boolean[][] {
  const flags = table.columns.map((column) => column.hideRepeated === true);
  if (!flags.includes(true)) return [];
  return findRepeatedCells(
    flags,
    texts.map((row) =>
      row.map(({ upper, lower }) => (lower === undefined ? upper : [upper, lower])),
    ),
  );
}

/** 行の書式に背景（fill）がある行の、背景の位置。2段の明細では上段と下段の両方に敷く。 */
export function fixedTableRowFills(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  rows: readonly Row[],
): FixedTableRowFill[] {
  return rows.flatMap((row, rowIndex): FixedTableRowFill[] => {
    const fill = findRowStyle(table.rowStyles, row)?.fill;
    return fill === undefined
      ? []
      : [
          {
            key: `fill-${rowIndex}`,
            yMm: layout.rowTopsMm[rowIndex] ?? 0,
            heightMm: table.rowHeightMm,
            fill,
          },
        ];
  });
}

/** 見出し行のセル。下段のある列は、見出しも上段と下段に分ける。 */
function headerCellsOf(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  fontPt: number,
  texts: Readonly<Record<string, string>>,
): FixedTableCell[] {
  const style = {
    fontPt,
    align: 'center',
    fit: 'shrink',
    bold: true,
    color: table.headerColor,
  } as const;
  return table.columns.flatMap((column, columnIndex): FixedTableCell[] => {
    const box = layout.columns[columnIndex];
    if (box === undefined) return [];
    const tiers = tierBoxesOf(box, 0, layout.headerHeightMm);
    const key = `header-${columnIndex}`;
    const upper = { ...tiers.upper, ...style, key, text: resolveLabel(column.header, texts) };
    if (column.lower === undefined || tiers.lower === undefined) return [upper];
    const lowerText = resolveLabel(column.lower.header, texts);
    return [upper, { ...tiers.lower, ...style, key: `${key}-lower`, text: lowerText }];
  });
}
