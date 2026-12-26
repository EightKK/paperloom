import type { TraceOverflow } from '@paperloom/core';
import { GEOMETRY_KEYS, type ComponentSummary } from './describe-component.js';
import { GEOMETRY_LABELS } from './labels.js';
import type { PixelBox } from './measure-sheet.js';

/**
 * 部品の位置と大きさを、画面に出す文にする。
 */

/** 描いた位置と大きさ（mm）は小数1桁まで出す。測った値の細かい端数は、枠の位置を確かめるのに要らない。 */
const MM_FRACTION_DIGITS = 1;

/** mm の値を小数1桁の文字にする。 */
export function formatMm(valueMm: number): string {
  return valueMm.toFixed(MM_FRACTION_DIGITS);
}

/**
 * 部品の一覧に出す、描いた位置と大きさ（mm）。
 *
 * @example formatBoxMmShort({ x: 10, y: 5.25, width: 40, height: 6 }) // '10.0, 5.3 / 40.0×6.0'
 */
export function formatBoxMmShort(box: PixelBox): string {
  const { x, y, width, height } = box;
  return `${formatMm(x)}, ${formatMm(y)} / ${formatMm(width)}×${formatMm(height)}`;
}

/**
 * 部品の詳しい情報に出す、描いた位置と大きさ（mm）。
 *
 * @example formatBoxMm({ x: 10, y: 5, width: 40, height: 6 }) // '左上 10.0, 5.0 / 幅 40.0 × 高さ 6.0'
 */
export function formatBoxMm(box: PixelBox): string {
  const { x, y, width, height } = box;
  return `左上 ${formatMm(x)}, ${formatMm(y)} / 幅 ${formatMm(width)} × 高さ ${formatMm(height)}`;
}

/**
 * 枠からはみ出した長さ（mm）。はみ出した向きだけを書く。
 *
 * @example formatOverflow({ width: 2.31, height: 0 }) // '横 2.3'
 */
export function formatOverflow({ width, height = 0 }: TraceOverflow): string {
  return [
    ...(width > 0 ? [`横 ${formatMm(width)}`] : []),
    ...(height > 0 ? [`縦 ${formatMm(height)}`] : []),
  ].join(' / ');
}

/**
 * 帳票定義に書いた位置と大きさ。書いた項目だけを、定義の値のまま並べる。
 *
 * @example formatGeometry({ xMm: 17, yMm: 10, widthMm: 49.5 }) // 'x 17 / y 10 / 幅 49.5'
 */
export function formatGeometry(geometry: ComponentSummary['geometry']): string {
  return GEOMETRY_KEYS.flatMap((key) => {
    const value = geometry[key];
    return value === undefined ? [] : [`${GEOMETRY_LABELS[key]} ${value}`];
  }).join(' / ');
}
