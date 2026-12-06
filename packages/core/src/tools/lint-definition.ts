import type { Component } from '../definition/components.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { bodyAreaOf } from '../definition/geometry.js';
import { isTwoDimensional } from '../barcode/render-barcode.js';
import { createWarning, type Issue } from '../validation/issue.js';
import { walkComponents, type ComponentVisit } from '../validation/walk-components.js';
import { checkColors } from './lint-colors.js';
import { checkFontSizes } from './lint-font-sizes.js';

/**
 * 帳票定義の点検（lint）。形式としては正しいが、印刷して困りやすい書き方を警告で知らせる。
 * 基準はプリンタの確認（docs/printer-check.md）で決めた値を、オプションで渡す。
 *
 * | code | 内容 |
 * |---|---|
 * | lint.small_font | 文字が小さすぎる（縮小の下限・表の列・ページ番号・透かしを含む。lint-font-sizes.ts） |
 * | lint.barcode_module | dpi を渡したとき、バーコードの moduleMm がない・ドットの整数倍でない |
 * | lint.quiet_zone | 1次元バーコードの左右に、読み取りに要る余白がない |
 * | lint.color_on_monochrome | 白黒のプリンタで、色のついた文字・線・塗りを使っている（lint-colors.ts） |
 */

export interface LintOptions {
  /** 読める最も小さい文字（pt）。省略すると 6（プリンタの確認の目安）。 */
  readonly minFontPt?: number | undefined;
  /** ラベルプリンタの解像度（dpi）。書くとバーコードのモジュールの幅を確かめる。 */
  readonly dpi?: number | undefined;
  /** 白黒のプリンタで刷るか。true なら色を使う書き方を知らせる。 */
  readonly isMonochrome?: boolean | undefined;
}

export const DEFAULT_LINT_MIN_FONT_PT = 6;
/** 1次元バーコードの左右に要る余白（mm）。読み取り機の多くが求める 10 モジュール（0.25mm）分。 */
export const QUIET_ZONE_MM = 2.5;
const MM_PER_INCH = 25.4;
/** ドットの整数倍かを比べるときの許容（mm）。0.333mm のような丸めた書き方を受け付ける。 */
const DOT_TOLERANCE_MM = 0.002;

export function lintDefinition(definition: FormDefinition, options: LintOptions = {}): Issue[] {
  const visits = walkComponents(definition);
  const minFontPt = options.minFontPt ?? DEFAULT_LINT_MIN_FONT_PT;
  return [
    ...checkFontSizes(definition, visits, minFontPt),
    ...(options.dpi === undefined
      ? []
      : visits.flatMap((visit) => checkModule(visit, options.dpi ?? 0))),
    ...visits.flatMap((visit) => checkQuietZone(definition, visit, visits)),
    ...(options.isMonochrome === true ? checkColors(definition, visits) : []),
  ];
}

// ---- バーコードのモジュールの幅 ----

function checkModule({ component, path }: ComponentVisit, dpi: number): Issue[] {
  if (component.type !== 'barcode' || component.symbology === 'japanpost') {
    return [];
  }
  const dotMm = MM_PER_INCH / dpi;
  if (component.moduleMm === undefined) {
    return [
      createWarning(
        'lint.barcode_module',
        path,
        `moduleMm がないので枠いっぱいに引き伸ばし、モジュールの幅が ${dpi}dpi のドット（${dotMm.toFixed(4)}mm）の半端になります。ドットの整数倍の moduleMm を書いてください`,
      ),
    ];
  }
  const dots = component.moduleMm / dotMm;
  if (Math.abs(dots - Math.round(dots)) * dotMm <= DOT_TOLERANCE_MM && Math.round(dots) >= 1) {
    return [];
  }
  const lower = Math.max(Math.floor(dots), 1) * dotMm;
  const upper = Math.ceil(dots) * dotMm;
  return [
    createWarning(
      'lint.barcode_module',
      `${path}/moduleMm`,
      `moduleMm ${component.moduleMm}mm は ${dpi}dpi のドット（${dotMm.toFixed(4)}mm）の整数倍ではありません。${lower.toFixed(3)}mm か ${upper.toFixed(3)}mm にしてください`,
    ),
  ];
}

// ---- 1次元バーコードの左右の余白 ----

interface Box {
  readonly left: number;
  readonly right: number;
  readonly top: number;
  readonly bottom: number;
}

function boxOf(component: Component): Box | undefined {
  if (!('xMm' in component) || component.xMm === undefined || component.yMm === undefined)
    return undefined;
  if (
    !('widthMm' in component) ||
    component.widthMm === undefined ||
    component.heightMm === undefined
  )
    return undefined;
  return {
    left: component.xMm,
    right: component.xMm + component.widthMm,
    top: component.yMm,
    bottom: component.yMm + component.heightMm,
  };
}

/** 枠いっぱいに引き伸ばす1次元バーコード（moduleMm がない）で、box の中のもの。 */
function checkQuietZone(
  definition: FormDefinition,
  visit: ComponentVisit,
  visits: readonly ComponentVisit[],
): Issue[] {
  const { component, path } = visit;
  const box = boxOf(component);
  if (
    component.type !== 'barcode' ||
    component.moduleMm !== undefined ||
    isTwoDimensional(component.symbology) ||
    component.symbology === 'japanpost' ||
    box === undefined ||
    isVertical(component.rotateDeg)
  ) {
    return [];
  }
  const parentWidth = parentWidthOf(definition, visit);
  const tooClose =
    box.left < QUIET_ZONE_MM ||
    (parentWidth !== undefined && parentWidth - box.right < QUIET_ZONE_MM) ||
    hasNeighbor(box, visit, visits);
  return tooClose
    ? [
        createWarning(
          'lint.quiet_zone',
          path,
          `1次元バーコードの左右に ${QUIET_ZONE_MM}mm の余白がありません（枠の端か、隣の文字・画像・バーコードが近い）。読み取り機が読めないことがあります`,
        ),
      ]
    : [];
}

/**
 * 90・270度回した（縦向きの）バーコード。左右の余白は枠の上下になるので、ここでは確かめない。
 * 180度は上下が逆なだけで横向きのままなので、左右の余白を確かめる。
 */
function isVertical(rotateDeg: number | undefined): boolean {
  return rotateDeg === 90 || rotateDeg === 270;
}

/** 部品を置いた box の幅。body の box で幅を書いていなければ、描ける領域の幅。 */
function parentWidthOf(definition: FormDefinition, { parent }: ComponentVisit): number | undefined {
  if (parent?.type !== 'box') return undefined;
  return (
    parent.widthMm ?? (parent === definition.body ? bodyAreaOf(definition).widthMm : undefined)
  );
}

/** 同じ box の中で、縦に重なり、左右に QUIET_ZONE_MM より近い文字・画像・バーコード。 */
function hasNeighbor(box: Box, visit: ComponentVisit, visits: readonly ComponentVisit[]): boolean {
  return visits.some((other) => {
    if (other === visit || other.parent !== visit.parent) return false;
    if (
      other.component.type !== 'text' &&
      other.component.type !== 'image' &&
      other.component.type !== 'barcode'
    )
      return false;
    const near = boxOf(other.component);
    if (near === undefined || near.bottom <= box.top || near.top >= box.bottom) return false;
    return near.right > box.left - QUIET_ZONE_MM && near.left < box.right + QUIET_ZONE_MM;
  });
}
