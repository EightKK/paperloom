import { DEFAULTS, type Component, type Placement } from '@paperloom/core';
import type { CSSProperties } from 'vue';
import { mm } from './css-units.js';

/**
 * 部品の置き場所に応じた、位置と大きさのスタイル。
 * line と fixedTable は自分で位置を計算するので、ここでは扱わない。
 */
export function placementStyle(component: Component, placement: Placement): CSSProperties {
  const size = sizeOf(component);
  switch (placement) {
    case 'page':
      return { width: '100%', height: '100%' };
    case 'box':
      return {
        position: 'absolute',
        left: optionalMm(size.xMm),
        top: optionalMm(size.yMm),
        width: optionalMm(size.widthMm),
        height: optionalMm(size.heightMm),
      };
    case 'stack':
      return {
        flex: '0 0 auto',
        // 幅を指定した子は、左寄せのまま横に引き伸ばさない。
        alignSelf: size.widthMm === undefined ? undefined : 'flex-start',
        width: optionalMm(size.widthMm),
        height: optionalMm(size.heightMm),
      };
    case 'row':
      return { ...rowFlex(size), height: optionalMm(size.heightMm) };
  }
}

interface PlacementSize {
  readonly xMm?: number | undefined;
  readonly yMm?: number | undefined;
  readonly widthMm?: number | undefined;
  readonly heightMm?: number | undefined;
  readonly weight?: number | undefined;
}

function sizeOf(component: Component): PlacementSize {
  return component as PlacementSize;
}

/** row の子の幅。widthMm は固定幅、weight は残りの幅を比率で分ける。 */
function rowFlex(size: PlacementSize): CSSProperties {
  if (size.widthMm !== undefined) {
    return { flex: `0 0 ${mm(size.widthMm)}`, width: mm(size.widthMm) };
  }
  if (size.weight !== undefined) {
    return { flex: `${size.weight} 1 0`, minWidth: 0 };
  }
  return { flex: '0 1 auto', minWidth: 0 };
}

function optionalMm(valueMm: number | undefined): string | undefined {
  return valueMm === undefined ? undefined : mm(valueMm);
}

/** 部品を回す角度（時計回り）。回さない部品は 0。 */
export function rotationOf(component: Component): number {
  return 'rotateDeg' in component
    ? (component.rotateDeg ?? DEFAULTS.rotateDeg)
    : DEFAULTS.rotateDeg;
}

/**
 * 回す部品の中身の位置と大きさ。外側の枠（回した後の用紙の上の枠）の中央に置いて回す。
 * 90・270 度では、中身の幅と高さが外側の枠の高さと幅になる。
 */
export function rotatedContentStyle(component: Component, rotation: number): CSSProperties {
  const size = sizeOf(component);
  const widthMm = size.widthMm ?? 0;
  const heightMm = size.heightMm ?? 0;
  const turnsSideways = rotation === 90 || rotation === 270;
  const contentWidthMm = turnsSideways ? heightMm : widthMm;
  const contentHeightMm = turnsSideways ? widthMm : heightMm;
  return {
    position: 'absolute',
    left: mm((widthMm - contentWidthMm) / 2),
    top: mm((heightMm - contentHeightMm) / 2),
    width: mm(contentWidthMm),
    height: mm(contentHeightMm),
    transform: `rotate(${rotation}deg)`,
  };
}
