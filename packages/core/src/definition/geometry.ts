import type { Component, FixedTableComponent } from './components.js';
import type { FormDefinition } from './form-definition.js';
import type { LabelSheetPagination } from './pagination.js';
import { DEFAULTS } from './defaults.js';

/**
 * 帳票定義から寸法を計算する関数。検証と描画の両方で使う。
 */

export interface SizeMm {
  readonly widthMm: number;
  readonly heightMm: number;
}

/** 用紙から余白を除いた、描ける領域の大きさ。 */
export function contentAreaOf(definition: Pick<FormDefinition, 'paper'>): SizeMm {
  const { widthMm, heightMm, marginMm } = definition.paper;
  return { widthMm: widthMm - marginMm * 2, heightMm: heightMm - marginMm * 2 };
}

/**
 * 描ける領域があるか（余白が用紙の幅・高さの半分より小さいか）。
 * ないときは検証で layout.out_of_bounds（/paper/marginMm）になり、描画には進まない。
 */
export function hasDrawableArea(definition: Pick<FormDefinition, 'paper'>): boolean {
  const area = contentAreaOf(definition);
  return area.widthMm > 0 && area.heightMm > 0;
}

/**
 * body の box が使える大きさ。labelSheet の帳票ではラベル1枚分、それ以外は描ける領域。
 */
export function bodyAreaOf(definition: Pick<FormDefinition, 'paper' | 'pagination'>): SizeMm {
  const { pagination } = definition;
  if (pagination.mode === 'labelSheet') {
    return { widthMm: pagination.labelWidthMm, heightMm: pagination.labelHeightMm };
  }
  return contentAreaOf(definition);
}

export interface PositionMm {
  readonly xMm: number;
  readonly yMm: number;
}

/**
 * ラベル用紙の、index 番目（0 から数える）の面の左上の位置。描ける領域の左上からの距離。
 */
export function labelPositionOf(pagination: LabelSheetPagination, index: number): PositionMm {
  const { columns, rows } = pagination;
  const column = pagination.order === 'down' ? Math.floor(index / rows) : index % columns;
  const row = pagination.order === 'down' ? index % rows : Math.floor(index / columns);
  return {
    xMm: (pagination.offsetXMm ?? DEFAULTS.labelOffsetMm) + column * labelPitchOf(pagination).xMm,
    yMm: (pagination.offsetYMm ?? DEFAULTS.labelOffsetMm) + row * labelPitchOf(pagination).yMm,
  };
}

/** 隣のラベルまでの距離。省略するとラベルの大きさ（すき間なし）。 */
export function labelPitchOf(pagination: LabelSheetPagination): PositionMm {
  return {
    xMm: pagination.pitchXMm ?? pagination.labelWidthMm,
    yMm: pagination.pitchYMm ?? pagination.labelHeightMm,
  };
}

/** ラベル用紙の全部の面を囲む範囲の右端と下端。描ける領域の左上からの距離。 */
export function labelGridExtentOf(pagination: LabelSheetPagination): ExtentMm {
  // 最後の面は、並べる順によらず右下の面になる。
  const last = labelPositionOf(pagination, pagination.columns * pagination.rows - 1);
  return {
    rightMm: last.xMm + pagination.labelWidthMm,
    bottomMm: last.yMm + pagination.labelHeightMm,
  };
}

/** 固定行数の表の全体の幅。列の幅の合計。 */
export function fixedTableWidthMm(table: FixedTableComponent): number {
  return table.columns.reduce((total, column) => total + column.widthMm, 0);
}

/** 固定行数の表の全体の高さ。見出し行と、1ページ分の行の合計。 */
export function fixedTableHeightMm(table: FixedTableComponent, rowsPerPage: number): number {
  const headerHeightMm = table.headerHeightMm ?? DEFAULTS.fixedTableHeaderHeightMm;
  return headerHeightMm + table.rowHeightMm * rowsPerPage;
}

export interface ExtentMm {
  readonly rightMm: number;
  readonly bottomMm: number;
}

/**
 * box の中に置いた部品の右端と下端。位置や大きさが未指定なら undefined を返す
 * （未指定の誤りは validation/rules/placement-size-checks.ts が知らせる）。
 */
export function extentInBox(component: Component, rowsPerPage: number): ExtentMm | undefined {
  if (component.type === 'line') {
    return {
      rightMm: Math.max(component.xMm, component.toXMm),
      bottomMm: Math.max(component.yMm, component.toYMm),
    };
  }
  if (component.type === 'fixedTable') {
    return {
      rightMm: component.xMm + fixedTableWidthMm(component),
      bottomMm: component.yMm + fixedTableHeightMm(component, rowsPerPage),
    };
  }
  if (!('xMm' in component) || !('widthMm' in component) || !('heightMm' in component)) {
    return undefined;
  }
  const { xMm, yMm, widthMm, heightMm } = component;
  if (xMm === undefined || yMm === undefined || widthMm === undefined || heightMm === undefined) {
    return undefined;
  }
  return { rightMm: xMm + widthMm, bottomMm: yMm + heightMm };
}
