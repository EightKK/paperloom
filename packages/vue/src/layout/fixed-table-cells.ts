import {
  DEFAULTS,
  columnSpanOf,
  isMergedColumn,
  resolveLabel,
  rowStyleIndexOf,
  type FixedTableColumn,
  type FixedTableComponent,
  type TextComponent,
} from '@paperloom/core';
import type { FixedTableBody } from './fixed-table-body.js';
import {
  columnRangeBoxOf,
  tierBoxesOf,
  type CellBox,
  type FixedTableLayout,
} from './fixed-table-layout.js';
import { headerCellKeyOf, mergedCellKeyOf } from './table-cell-keys.js';

/**
 * 固定行数の表の、文字のセル（見出しと本体）と行の背景の位置と書式を決める。
 * 本体の表示の文字と隠すセルは fixed-table-body.ts で決めたものを使う。
 */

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

/** セルの文字の書式のうち、行で決まるもの（行の書式）。 */
interface CellStyle {
  readonly fontPt: number;
  readonly bold: boolean;
  readonly color: string | undefined;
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
  const headerCells = headerCellsOf(table, layout, headerFontPt, texts);
  const { texts: bodyTexts, hidden } = body;
  const bodyCells = body.rows.flatMap((_, rowIndex) => {
    const rowStyle = body.rowStyles[rowIndex];
    const style: CellStyle = { fontPt, bold: rowStyle?.bold === true, color: rowStyle?.color };
    const columnCells = table.columns.flatMap((column, columnIndex): FixedTableCell[] => {
      if (hidden[rowIndex]?.[columnIndex] === true) return [];
      if (isMergedColumn(rowStyle?.mergedCells, columnIndex)) return [];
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
    return [...columnCells, ...mergedCellsOf(table, layout, body, rowIndex, style)];
  });
  return [...headerCells, ...bodyCells];
}

/** 横に結合したセル。行の高さいっぱいに、範囲の列の幅で描く。 */
function mergedCellsOf(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  body: FixedTableBody,
  rowIndex: number,
  style: CellStyle,
): FixedTableCell[] {
  const cells = body.rowStyles[rowIndex]?.mergedCells ?? [];
  const styleIndex = rowStyleIndexOf(table.rowStyles, body.rows[rowIndex] ?? {});
  return cells.map((cell, index) => ({
    ...columnRangeBoxOf(layout.columns, columnSpanOf(cell)),
    yMm: layout.rowTopsMm[rowIndex] ?? 0,
    heightMm: table.rowHeightMm,
    ...style,
    ...upperFitOf(cell),
    key: mergedCellKeyOf(rowIndex, styleIndex, index),
    text: body.mergedTexts[rowIndex]?.[index] ?? '',
  }));
}

function upperFitOf(
  column: Pick<FixedTableColumn, 'align' | 'fit'>,
): Pick<FixedTableCell, 'align' | 'fit'> {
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

/** 行の書式に背景（fill）がある行の、背景の位置。2段の明細では上段と下段の両方に敷く。 */
export function fixedTableRowFills(
  table: FixedTableComponent,
  layout: FixedTableLayout,
  body: FixedTableBody,
): FixedTableRowFill[] {
  return body.rowStyles.flatMap((rowStyle, rowIndex): FixedTableRowFill[] => {
    const fill = rowStyle?.fill;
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

/** 見出しのセル（まとめの見出し・列の見出し・下段の見出し）。 */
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
  return layout.headerCells.map(({ span, ...box }) => ({
    ...box,
    ...style,
    key: headerCellKeyOf(span),
    text: resolveLabel(span.header, texts),
  }));
}
