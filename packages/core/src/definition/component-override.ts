import { z } from 'zod';
import { placementShape } from './component-shapes.js';
import { isContainerComponent, type Component } from './components.js';
import { assetPathSchema, fontPtSchema, identifierSchema, lengthMmSchema } from './primitives.js';
import { ownValue } from '../values/own-value.js';

/**
 * 派生定義で、基の帳票定義の部品を id で指定して変える属性（ADR 0018）。変えられるのは、位置と大きさ・文字の大きさ・
 * 画像のファイルだけ。値の参照先・表示の条件・部品の種類を変えられると、同じ印字データの別の見せ方ではなくなり、
 * 基の帳票定義を見ても派生定義の印字内容が分からなくなるため。
 */
const componentOverrideSchema = z
  .object({
    xMm: placementShape.xMm.describe('左端の位置（mm）。line では始点'),
    yMm: placementShape.yMm.describe('上端の位置（mm）。line では始点'),
    widthMm: placementShape.widthMm,
    heightMm: placementShape.heightMm,
    weight: placementShape.weight,
    toXMm: lengthMmSchema.optional().describe('line の終点の左からの位置（mm）'),
    toYMm: lengthMmSchema.optional().describe('line の終点の上からの位置（mm）'),
    fontPt: fontPtSchema.optional().describe('文字の大きさ（pt）。text と表の本文'),
    minFontPt: fontPtSchema.optional().describe('text を縮小するときの下限（pt）'),
    headerFontPt: fontPtSchema.optional().describe('表の見出しの文字の大きさ（pt）'),
    textFontPt: fontPtSchema.optional().describe('バーコードの下の文字の大きさ（pt）'),
    src: assetPathSchema
      .optional()
      .describe(
        '画像の相対パス。帳票定義に決めた画像（src）だけを変えられる。印字データの値で選ぶ画像（field）は変えられない',
      ),
    alt: z.string().optional().describe('画像の説明'),
  })
  .strict()
  .describe('部品の上書き。書いた属性だけが変わる');

export const componentOverridesSchema = z.record(identifierSchema, componentOverrideSchema);

export type ComponentOverride = z.infer<typeof componentOverrideSchema>;
export type ComponentOverrides = z.infer<typeof componentOverridesSchema>;
export type OverrideAttribute = keyof ComponentOverride;

/**
 * 部品の木の、id が一致する部品の属性を置き換える。元の木は変えない。
 *
 * @example
 * overrideComponents(body, { logo: { src: 'images/a.png' } })
 */
export function overrideComponents(component: Component, overrides: ComponentOverrides): Component {
  const override = component.id === undefined ? undefined : ownValue(overrides, component.id);
  const children = isContainerComponent(component)
    ? { children: component.children.map((child) => overrideComponents(child, overrides)) }
    : {};
  // 部品の種類に合わない属性は、重ねる前に resolveOverrides で止めている。
  return { ...component, ...override, ...children } as Component;
}
