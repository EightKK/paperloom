import { isTwoDimensional } from '../barcode/render-barcode.js';
import type { BarcodeComponent, ImageComponent, TextComponent } from '../definition/components.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { bodyAreaOf } from '../definition/geometry.js';
import { MM_PER_INCH } from '../definition/units.js';
import type { ComponentVisit } from '../definition/walk-components.js';
import { createWarning, type Issue } from '../validation/issue.js';

/**
 * 点検（lint.barcode_module・lint.quiet_zone）：読み取りにくいバーコードの書き方。
 * - lint.barcode_module：dpi を渡したとき、moduleMm がない・ドットの整数倍でない（モジュールの幅がドットの半端になる）
 * - lint.quiet_zone：枠いっぱいに引き伸ばす1次元バーコードの左右に、読み取りに要る余白がない
 */

/** 1次元バーコードの左右に要る余白（mm）。読み取り機の多くが求める 10 モジュール（0.25mm）分。 */
export const QUIET_ZONE_MM = 2.5;
/** ドットの整数倍かを比べるときの許容（mm）。0.333mm のような丸めた書き方を受け付ける。 */
const DOT_TOLERANCE_MM = 0.002;

/**
 * バーコードの点検。モジュールの幅（dpi を渡したときだけ）、左右の余白の順に、部品の出てきた順で返す。
 *
 * @param dpi ラベルプリンタの解像度。undefined ならモジュールの幅は確かめない
 * @example checkBarcodes(definition, walkComponents(definition), 203) // [{ code: 'lint.barcode_module', … }]
 */
export function checkBarcodes(
  definition: FormDefinition,
  visits: readonly ComponentVisit[],
  dpi: number | undefined,
): Issue[] {
  return [
    ...(dpi === undefined ? [] : visits.flatMap((visit) => checkModule(visit, dpi))),
    ...visits.flatMap((visit) => checkQuietZone(definition, visit, visits)),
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
  // 1ドットより細いときは前後の幅がどちらも1ドットになるので、同じ値を2つ並べない。
  const candidates = new Set([Math.max(Math.floor(dots), 1), Math.ceil(dots)]);
  const advice = [...candidates].map((count) => `${(count * dotMm).toFixed(3)}mm`).join(' か ');
  return [
    createWarning(
      'lint.barcode_module',
      `${path}/moduleMm`,
      `moduleMm ${component.moduleMm}mm は ${dpi}dpi のドット（${dotMm.toFixed(4)}mm）の整数倍ではありません。${advice} にしてください`,
    ),
  ];
}

// ---- 1次元バーコードの左右の余白 ----

/** 余白を確かめる部品（バーコードと、その隣にあると読み取りの邪魔になる文字・画像）。 */
type PlacedComponent = TextComponent | ImageComponent | BarcodeComponent;

interface Box {
  readonly left: number;
  readonly right: number;
  readonly top: number;
  readonly bottom: number;
}

/**
 * box の中での部品の枠。位置か大きさを書いていなければ undefined（その誤りは placement-size-checks.ts が知らせる）。
 * geometry.ts の extentInBox は右端と下端だけを返すので、左端と上端も要るここでは使わない。
 */
function boxOf(component: PlacedComponent): Box | undefined {
  const { xMm, yMm, widthMm, heightMm } = component;
  if (xMm === undefined || yMm === undefined || widthMm === undefined || heightMm === undefined) {
    return undefined;
  }
  return { left: xMm, right: xMm + widthMm, top: yMm, bottom: yMm + heightMm };
}

/** 枠いっぱいに引き伸ばす1次元バーコード（moduleMm がない）で、box の中のもの。 */
function checkQuietZone(
  definition: FormDefinition,
  visit: ComponentVisit,
  visits: readonly ComponentVisit[],
): Issue[] {
  const { component, path } = visit;
  if (component.type !== 'barcode') {
    return [];
  }
  const box = boxOf(component);
  if (
    component.moduleMm !== undefined ||
    isTwoDimensional(component.symbology) ||
    component.symbology === 'japanpost' ||
    box === undefined ||
    isQuarterTurn(component.rotateDeg)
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
 * 90・270度回した（縦向きの）バーコードか。左右の余白は枠の上下になるので、ここでは確かめない。
 * 180度は上下が逆なだけで横向きのままなので、左右の余白を確かめる。
 */
function isQuarterTurn(rotateDeg: number | undefined): boolean {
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
    const { component } = other;
    if (other === visit || other.parent !== visit.parent) return false;
    if (component.type !== 'text' && component.type !== 'image' && component.type !== 'barcode') {
      return false;
    }
    const near = boxOf(component);
    if (near === undefined || near.bottom <= box.top || near.top >= box.bottom) return false;
    return near.right > box.left - QUIET_ZONE_MM && near.left < box.right + QUIET_ZONE_MM;
  });
}
