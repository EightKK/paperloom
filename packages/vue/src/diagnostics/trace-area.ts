import {
  resolveFieldValue,
  type Component,
  type HiddenReason,
  type NamedFormats,
  type RenderScope,
  type ScalarValue,
  type TraceEntry,
} from '@paperloom/core';
import type { TraceMeasure } from './trace-measure.js';

/** 1ページ（ラベル用紙では1面）の記録を作るときに使うもの。 */
export interface TraceArea {
  readonly scope: RenderScope;
  readonly formats: NamedFormats;
  /** この範囲の中の、場所（data-pl-path）ごとの要素。描いていない部品は入っていない。 */
  readonly elements: ReadonlyMap<string, Element>;
  readonly measure: TraceMeasure;
  /** 印字データの値と、描いた文字を記録するか。 */
  readonly includesValues: boolean;
  /** どのページ・件・部・面か。 */
  readonly position: TracePosition;
}

export type TracePosition = Pick<TraceEntry, 'page' | 'recordIndex' | 'copyId' | 'slotIndex'>;

/** 記録1件のうち、場所と、描いたかどうかを除いたもの。 */
type EntryDetails = Omit<TraceEntry, 'path' | 'type' | 'visible' | keyof TracePosition>;

export function shownEntry(
  area: TraceArea,
  path: string,
  type: TraceEntry['type'],
  details: EntryDetails,
): TraceEntry {
  return { path, type, ...area.position, visible: true, ...details };
}

export function hiddenEntry(
  area: TraceArea,
  path: string,
  type: TraceEntry['type'],
  hiddenReason: HiddenReason,
  details: EntryDetails = {},
): TraceEntry {
  return { path, type, ...area.position, visible: false, hiddenReason, ...details };
}

/** 部品の id。なければ項目ごと書かない（undefined の項目があると、JSON にした後と形が変わる）。 */
export function componentIdOf(component: Component): Pick<TraceEntry, 'componentId'> {
  return component.id === undefined ? {} : { componentId: component.id };
}

/** field を持つ部品の、値の参照元と、書式を当てる前の値。 */
export function sourceOf(
  area: TraceArea,
  field: string | undefined,
  resolve: (field: string) => ScalarValue = (name) => resolveFieldValue(name, area.scope),
): Pick<TraceEntry, 'sourceField' | 'value'> {
  if (field === undefined) return {};
  return area.includesValues
    ? { sourceField: field, value: resolve(field) }
    : { sourceField: field };
}

/** 描いた文字。値を記録しない指定では、固定の文言も含めて書かない（どちらの文字かを後から見分けられないため）。 */
export function displayTextOf(
  area: TraceArea,
  text: string | null,
): Pick<TraceEntry, 'displayText'> {
  return area.includesValues ? { displayText: text } : {};
}

/** 描けなかった部品の代わりの表示（ErrorPlaceholder.vue）になっているか。 */
export function hasRenderError(element: Element): boolean {
  return element.querySelector('[data-pl-error-code]') !== null;
}

/** バーコードにした値。BarcodeNode.vue が画像の alt に入れる。 */
export function encodedValueOf(element: Element): string | null {
  return element.querySelector('img')?.getAttribute('alt') ?? null;
}
