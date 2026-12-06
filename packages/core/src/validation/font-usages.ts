import type { FontKey } from '../definition/fonts.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { walkComponents } from '../definition/walk-components.js';

export interface FontUsage {
  readonly font: FontKey;
  /** font を書いた場所（JSON Pointer）。 */
  readonly path: string;
}

/**
 * 帳票定義が使う書体（帳票全体・透かし・部品の font）と、それを書いた場所の一覧。書体ごとに最初の場所だけを返す。
 * 描画時に、アプリがその書体を読み込んでいるかを確かめるのに使う。
 */
export function fontUsagesOf(definition: FormDefinition): FontUsage[] {
  const usages: FontUsage[] = [];
  if (definition.font !== undefined) {
    usages.push({ font: definition.font, path: '/font' });
  }
  // 透かしの文言も書体で描くので、読み込まれていなければ同じように知らせる。
  if (definition.watermark?.font !== undefined) {
    usages.push({ font: definition.watermark.font, path: '/watermark/font' });
  }
  for (const { component, path } of walkComponents(definition)) {
    if ('font' in component && component.font !== undefined) {
      usages.push({ font: component.font, path: `${path}/font` });
    }
  }
  return usages.filter(
    (usage, index) => usages.findIndex((other) => other.font === usage.font) === index,
  );
}
