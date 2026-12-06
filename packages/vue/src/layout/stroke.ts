/**
 * 線と枠線を SVG で描くための計算。
 *
 * CSS の枠線（border）や背景は、印刷すると画面の点（1/96 インチ ≒ 0.265mm）の単位に丸められる。
 * 0.1mm も 0.5mm も同じ 0.265mm になってしまうため、太さが意味を持つ線はすべて SVG の線で描く
 * （SVG の線は指定どおりの太さで PDF に出ることを Chrome で確かめた）。
 * SVG の中の座標は mm を単位にする（viewBox を mm の数値で作る）。
 */
import type { LineComponent } from '@paperloom/core';

/** 線の種類（line・rule の style）。 */
export type StrokeStyle = NonNullable<LineComponent['style']>;

export interface LineSpec {
  readonly fromXMm: number;
  readonly fromYMm: number;
  readonly toXMm: number;
  readonly toYMm: number;
  readonly thicknessMm: number;
  readonly color: string;
  readonly style: StrokeStyle;
}

/** 破線・点線の間隔（mm）。細い線でも見分けられるよう、最小の長さを持たせる。 */
const MIN_DASH_MM = 1;
const MIN_DASH_GAP_MM = 0.6;
const MIN_DOT_GAP_MM = 0.5;

/** 破線・点線の線と間の長さ（mm）。実線は undefined。点線は端を丸めた長さ0の線で点を描く。 */
export function dashLengthsMmOf(style: StrokeStyle, thicknessMm: number): number[] | undefined {
  switch (style) {
    case 'dashed':
      return [Math.max(thicknessMm * 4, MIN_DASH_MM), Math.max(thicknessMm * 2, MIN_DASH_GAP_MM)];
    case 'dotted':
      return [0, Math.max(thicknessMm * 2, MIN_DOT_GAP_MM)];
    case 'solid':
      return undefined;
  }
}

/** mm を単位にした SVG（viewBox）の stroke-dasharray の値。実線は undefined。 */
export function dashArrayOf(style: StrokeStyle, thicknessMm: number): string | undefined {
  return dashLengthsMmOf(style, thicknessMm)?.join(' ');
}

export function lineCapOf(style: StrokeStyle): 'round' | 'butt' {
  return style === 'dotted' ? 'round' : 'butt';
}

export interface BoxMm {
  readonly xMm: number;
  readonly yMm: number;
  readonly widthMm: number;
  readonly heightMm: number;
}

/** 1本の線を描く SVG の配置。SVG の領域は、線の太さの半分だけ外側に広げる。 */
export interface LineSvgLayout {
  /** 親の領域の中での、SVG の位置と大きさ。 */
  readonly box: BoxMm;
  /** SVG の中での線の座標（mm）。 */
  readonly x1: number;
  readonly y1: number;
  readonly x2: number;
  readonly y2: number;
}

export function lineSvgLayout(line: LineSpec): LineSvgLayout {
  const padMm = line.thicknessMm / 2;
  const leftMm = Math.min(line.fromXMm, line.toXMm) - padMm;
  const topMm = Math.min(line.fromYMm, line.toYMm) - padMm;
  return {
    box: {
      xMm: leftMm,
      yMm: topMm,
      widthMm: Math.abs(line.toXMm - line.fromXMm) + padMm * 2,
      heightMm: Math.abs(line.toYMm - line.fromYMm) + padMm * 2,
    },
    x1: line.fromXMm - leftMm,
    y1: line.fromYMm - topMm,
    x2: line.toXMm - leftMm,
    y2: line.toYMm - topMm,
  };
}

/** 枠線を図形の内側に収めた四角形（mm）。枠線の中心は、太さの半分だけ内側を通る。 */
export function insetRect(widthMm: number, heightMm: number, strokeMm: number): BoxMm {
  const inset = strokeMm / 2;
  return {
    xMm: inset,
    yMm: inset,
    widthMm: Math.max(widthMm - strokeMm, 0),
    heightMm: Math.max(heightMm - strokeMm, 0),
  };
}

/** SVG の viewBox（mm の数値）。 */
export function viewBoxOf(widthMm: number, heightMm: number): string {
  return `0 0 ${widthMm} ${heightMm}`;
}
