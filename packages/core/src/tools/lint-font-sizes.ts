import { supportsHumanReadableText } from '../barcode/render-barcode.js';
import type {
  Component,
  FixedTableColumn,
  FixedTableComponent,
  TableColumn,
  TableComponent,
} from '../definition/components.js';
import { mergedCellsOf } from '../definition/table-columns.js';
import { DEFAULTS } from '../definition/defaults.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { createWarning, type Issue } from '../validation/issue.js';
import type { ComponentVisit } from '../definition/walk-components.js';

/**
 * 点検（lint.small_font）：読める大きさの目安より小さい文字。部品の文字のほか、縮小したときの文字
 * （text の shrink・wrapShrink、fixedTable の列）、表の列のバーコードの文字、ページ番号・透かしの文字を確かめる。
 * バーコードの文字は、文字を添えて描く種類だけを確かめる（2次元などでは showText を書いても描かない）。
 */

interface FontSize {
  /** 知らせる場所（JSON Pointer）。 */
  readonly path: string;
  readonly sizePt: number;
  readonly what: string;
}

export function checkFontSizes(
  definition: FormDefinition,
  visits: readonly ComponentVisit[],
  minFontPt: number,
): Issue[] {
  return [
    ...visits.flatMap(({ component, path }) => componentFontSizesOf(component, path)),
    ...sheetFontSizesOf(definition),
  ]
    .filter(({ sizePt }) => sizePt < minFontPt)
    .map(({ path, sizePt, what }) =>
      createWarning(
        'lint.small_font',
        path,
        `${what}が ${sizePt}pt で、読める大きさの目安（${minFontPt}pt）より小さくなります`,
      ),
    );
}

/**
 * 縮小の下限。描画は文字の大きさより大きくはしない（findFittingSize）ので、下限が文字より大きければ
 * 文字の大きさまでしか縮めない。
 */
function shrunkPtOf(fontPt: number, minFontPt: number): number {
  return Math.min(fontPt, minFontPt);
}

function componentFontSizesOf(component: Component, path: string): FontSize[] {
  switch (component.type) {
    case 'text': {
      const fontPt = component.fontPt ?? DEFAULTS.fontPt;
      const isShrinking = component.fit === 'shrink' || component.fit === 'wrapShrink';
      const minFontPt = component.minFontPt ?? DEFAULTS.shrinkMinFontPt;
      return [
        { path: `${path}/fontPt`, sizePt: fontPt, what: '文字' },
        ...(isShrinking
          ? [
              {
                path: `${path}/minFontPt`,
                sizePt: shrunkPtOf(fontPt, minFontPt),
                what: '縮小したときの文字',
              },
            ]
          : []),
      ];
    }
    case 'table':
    case 'fixedTable':
      return tableFontSizesOf(component, path);
    case 'barcode':
      return component.showText === true && supportsHumanReadableText(component.symbology)
        ? [
            {
              path: `${path}/textFontPt`,
              sizePt: component.textFontPt ?? DEFAULTS.barcodeTextFontPt,
              what: 'バーコードの下の文字',
            },
          ]
        : [];
    default:
      return [];
  }
}

/** 表の文字・見出しと、列ごとの文字。 */
function tableFontSizesOf(
  component: TableComponent | FixedTableComponent,
  path: string,
): FontSize[] {
  const fontPt = component.fontPt ?? DEFAULTS.tableFontPt;
  const columns: readonly (TableColumn | FixedTableColumn)[] = component.columns;
  return [
    { path: `${path}/fontPt`, sizePt: fontPt, what: '表の文字' },
    ...(component.headerFontPt === undefined
      ? []
      : [{ path: `${path}/headerFontPt`, sizePt: component.headerFontPt, what: '表の見出し' }]),
    ...columns.flatMap((column, index) =>
      columnFontSizesOf(column, `${path}/columns/${index}`, fontPt),
    ),
    ...(component.type === 'fixedTable' ? mergedCellsOf(component) : []).flatMap(
      ({ cell, pointer }) =>
        shrunkCellFontSizesOf('fit' in cell ? cell.fit : undefined, `${path}${pointer}`, fontPt),
    ),
  ];
}

/**
 * 列の文字。バーコードの列は、下に添える文字（showText）を確かめる。fixedTable の文字の段（上段・下段）は、
 * clip のほかは DEFAULTS.shrinkMinFontPt まで縮小する（省略すると shrink）ので、縮小したときの文字を確かめる。
 * 下段はバーコードにできないので、バーコードの列でも文字の段として確かめる。
 */
function columnFontSizesOf(
  column: TableColumn | FixedTableColumn,
  path: string,
  fontPt: number,
): FontSize[] {
  // table の列（widthMm がない）は折り返すだけで縮小しない。
  const isShrinking = 'widthMm' in column;
  const lower =
    isShrinking && column.lower !== undefined
      ? shrunkCellFontSizesOf(column.lower.fit, `${path}/lower`, fontPt)
      : [];
  if (column.barcode === undefined) {
    return [...(isShrinking ? shrunkCellFontSizesOf(column.fit, path, fontPt) : []), ...lower];
  }
  const barcodeText =
    column.barcode.showText === true && supportsHumanReadableText(column.barcode.symbology)
      ? [
          {
            path: `${path}/barcode/textFontPt`,
            sizePt: column.barcode.textFontPt ?? DEFAULTS.barcodeTextFontPt,
            what: '表の列のバーコードの下の文字',
          },
        ]
      : [];
  return [...barcodeText, ...lower];
}

/** fixedTable の段（上段・下段）の、縮小したときの文字。clip の段は縮小しない。 */
function shrunkCellFontSizesOf(
  fit: FixedTableColumn['fit'],
  path: string,
  fontPt: number,
): FontSize[] {
  return fit === 'clip'
    ? []
    : [
        {
          path: `${path}/fit`,
          sizePt: shrunkPtOf(fontPt, DEFAULTS.shrinkMinFontPt),
          what: '縮小したときの表の文字',
        },
      ];
}

/** 用紙の余白のページ番号と、透かしの文字。 */
function sheetFontSizesOf(definition: FormDefinition): FontSize[] {
  const { pagination, watermark } = definition;
  const pageNumber = 'pageNumber' in pagination ? pagination.pageNumber : undefined;
  return [
    ...(pageNumber === undefined
      ? []
      : [
          {
            path: '/pagination/pageNumber/fontPt',
            sizePt: pageNumber.fontPt ?? DEFAULTS.pageNumberFontPt,
            what: 'ページ番号',
          },
        ]),
    ...(watermark === undefined
      ? []
      : [
          {
            path: '/watermark/fontPt',
            sizePt: watermark.fontPt ?? DEFAULTS.watermarkFontPt,
            what: '透かしの文字',
          },
        ]),
  ];
}
