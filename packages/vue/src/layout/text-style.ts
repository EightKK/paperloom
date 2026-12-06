import { DEFAULTS, type TextComponent } from '@paperloom/core';
import type { CSSProperties } from 'vue';
import { pt } from './css-units.js';
import { fontFamilyStyle, fontWeightOf } from './font-style.js';

type HorizontalAlign = NonNullable<TextComponent['align']>;
type VerticalAlign = NonNullable<TextComponent['verticalAlign']>;

/** 縦方向の揃えを、flex の並びの位置（justify-content・align-items の値）にする。row の子の揃えでも使う。 */
export const FLEX_ALIGN_BY_VERTICAL_ALIGN: Readonly<Record<VerticalAlign, string>> = {
  top: 'flex-start',
  middle: 'center',
  bottom: 'flex-end',
};

/**
 * 枠の高さを、縮める前の大きさの行の高さにする文字か（高さを決めない fit: shrink）。
 * Java の描画は、高さを決めない文字の枠の高さを縮める前の大きさで計算する。ブラウザも同じにして、
 * 枠の高さ（後ろに続く部品の位置）が印字データの長さで変わらないようにする。
 * 縮める前の大きさの見えない文字（支え）を重ねて高さを決める（paperloom.css の .pl-text--strut）。
 * 桁枠（cells）は fit を使わないので対象にしない。
 */
export function hasShrinkStrut(component: TextComponent): boolean {
  return (
    component.fit === 'shrink' && component.heightMm === undefined && component.cells === undefined
  );
}

/**
 * 文字の枠のスタイル。縦方向の揃えは、ふつうは枠を縦並びの flex にして主軸（justify-content）で決める。
 * 支えを重ねる枠（hasShrinkStrut）は1つの升の grid なので、升の中の位置（align-items）で決める。
 */
export function textBoxStyle(component: TextComponent): CSSProperties {
  const alignment = FLEX_ALIGN_BY_VERTICAL_ALIGN[component.verticalAlign ?? DEFAULTS.verticalAlign];
  return {
    color: component.color ?? DEFAULTS.textColor,
    backgroundColor: component.backgroundColor,
    fontFamily: fontFamilyStyle(component.font),
    ...(hasShrinkStrut(component) ? { alignItems: alignment } : { justifyContent: alignment }),
    ...writingModeStyle(component),
  };
}

/**
 * 縦書きの向き。枠ごと vertical-rl にすると、縦並びの flex の主軸が横（右から左）になり、
 * verticalAlign の top が右寄せ、text-align の left が上詰めになる（帳票定義の説明どおり）。
 */
function writingModeStyle(component: TextComponent): CSSProperties {
  if (component.writingMode !== 'vertical') {
    return {};
  }
  return {
    writingMode: 'vertical-rl',
    textOrientation: component.textOrientation ?? DEFAULTS.textOrientation,
  };
}

/** 文字そのもののスタイル。 */
export function textContentStyle(component: TextComponent, fontPt: number): CSSProperties {
  return {
    fontSize: pt(fontPt),
    fontWeight: fontWeightOf(component.bold === true),
    lineHeight: component.lineHeight ?? DEFAULTS.lineHeight,
    ...horizontalAlignStyle(component.align ?? DEFAULTS.horizontalAlign),
  };
}

/** 横方向の揃え。distribute（均等割付）は、最後の行も両端に揃えて文字の間を広げる。 */
export function horizontalAlignStyle(align: HorizontalAlign): CSSProperties {
  if (align === 'distribute') {
    return { textAlign: 'justify', textAlignLast: 'justify' };
  }
  return { textAlign: align };
}
