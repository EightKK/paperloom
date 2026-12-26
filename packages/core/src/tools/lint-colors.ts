import type { Component } from '../definition/components.js';
import { DEFAULTS } from '../definition/defaults.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { createWarning, type Issue } from '../validation/issue.js';
import type { ComponentVisit } from '../definition/walk-components.js';

/**
 * 点検（lint.color_on_monochrome）：白黒のプリンタで、色のついた文字・線・塗りを使っている。
 * 部品の色のほか、桁枠の線（text の cells）、表の列・行の書式、ページ番号、透かしの色を確かめる。
 */

/** 色を書ける項目の名前。部品・桁枠・表の列・行の書式・ページ番号に共通。 */
const COLOR_KEYS = [
  'color',
  'backgroundColor',
  'fill',
  'stroke',
  'lineColor',
  'headerFill',
  'headerColor',
  'stripeFill',
] as const;

/** 赤・緑・青の差がこれ以下なら灰色とみなす。 */
const GRAY_TOLERANCE = 16;

/** 色を確かめる値（部品や、その中の桁枠・列・行の書式）と、その場所。 */
interface ColorOwner {
  readonly owner: object;
  readonly path: string;
}

export function checkColors(
  definition: FormDefinition,
  visits: readonly ComponentVisit[],
): Issue[] {
  const owners = [
    ...visits.flatMap(({ component, path }) => colorOwnersOf(component, path)),
    ...sheetColorOwnersOf(definition),
  ];
  const watermarkColor =
    definition.watermark === undefined
      ? undefined
      : (definition.watermark.color ?? DEFAULTS.watermarkColor);
  return [
    ...owners.flatMap(({ owner, path }) => colorIssues(owner, path)),
    ...(watermarkColor !== undefined && !isGray(watermarkColor)
      ? [monochromeIssue('/watermark/color', watermarkColor)]
      : []),
  ];
}

/** 部品と、その中の色を書ける値（桁枠・表の列・行の書式・グループの見出し）。 */
function colorOwnersOf(component: Component, path: string): ColorOwner[] {
  const owners: ColorOwner[] = [{ owner: component, path }];
  if (component.type === 'text' && component.cells !== undefined) {
    owners.push({ owner: component.cells, path: `${path}/cells` });
  }
  if (component.type === 'table' || component.type === 'fixedTable') {
    const columns: readonly object[] = component.columns;
    columns.forEach((column, index) =>
      owners.push({ owner: column, path: `${path}/columns/${index}` }),
    );
    (component.rowStyles ?? []).forEach((style, index) =>
      owners.push({ owner: style, path: `${path}/rowStyles/${index}` }),
    );
    if (component.type === 'table' && component.group !== undefined) {
      owners.push({ owner: component.group.header, path: `${path}/group/header` });
    }
  }
  return owners;
}

/** 用紙の余白のページ番号。 */
function sheetColorOwnersOf(definition: FormDefinition): ColorOwner[] {
  const { pagination } = definition;
  const pageNumber = 'pageNumber' in pagination ? pagination.pageNumber : undefined;
  return pageNumber === undefined ? [] : [{ owner: pageNumber, path: '/pagination/pageNumber' }];
}

function colorIssues(owner: object, path: string): Issue[] {
  return COLOR_KEYS.flatMap((key) => {
    const value: unknown = (owner as Record<string, unknown>)[key];
    return typeof value === 'string' && !isGray(value)
      ? [monochromeIssue(`${path}/${key}`, value)]
      : [];
  });
}

function monochromeIssue(path: string, color: string): Issue {
  return createWarning(
    'lint.color_on_monochrome',
    path,
    `色 ${color} は、白黒のプリンタでは網点になるか消えます。黒・灰色にするか、太字・枠・網掛けの濃さで表してください`,
  );
}

function isGray(color: string): boolean {
  const [red, green, blue] = [1, 3, 5].map((start) =>
    Number.parseInt(color.slice(start, start + 2), 16),
  );
  if (red === undefined || green === undefined || blue === undefined) return true;
  return Math.max(red, green, blue) - Math.min(red, green, blue) <= GRAY_TOLERANCE;
}
