import {
  DEFAULTS,
  isContainerComponent,
  type BarcodeComponent,
  type Component,
  type ImageComponent,
  type TextComponent,
  type TraceEntry,
} from '@paperloom/core';
import {
  componentIdOf,
  displayTextOf,
  encodedValueOf,
  hasRenderError,
  hiddenEntry,
  shownEntry,
  sourceOf,
  type TraceArea,
} from './trace-area.js';
import { traceFixedTableCells, traceTableCells } from './trace-tables.js';

/**
 * 部品と、その中の部品の記録。描いたかどうかは要素があるかで決め、描かなかった部品も理由を付けて記録する
 * （「描いていない」ことの確認が、書き間違えた id で通らないようにするため）。
 *
 * @param isParentHidden 親の部品を描いていないか
 */
export function traceComponent(
  area: TraceArea,
  component: Component,
  path: string,
  isParentHidden = false,
): TraceEntry[] {
  const element = area.elements.get(path);
  const own =
    element === undefined
      ? [
          hiddenEntry(area, path, component.type, isParentHidden ? 'parentHidden' : 'condition', {
            ...componentIdOf(component),
            ...('field' in component ? sourceOf(area, component.field) : {}),
          }),
        ]
      : traceDrawn(area, component, path, element);
  if (!isContainerComponent(component)) return own;
  const children = component.children.flatMap((child, index) =>
    traceComponent(area, child, `${path}/children/${index}`, element === undefined),
  );
  return [...own, ...children];
}

function traceDrawn(
  area: TraceArea,
  component: Component,
  path: string,
  element: Element,
): TraceEntry[] {
  const common = { ...componentIdOf(component), boundsMm: area.measure.boundsOf(element) };
  switch (component.type) {
    case 'text':
      return [
        shownEntry(area, path, 'text', { ...common, ...textDetailsOf(area, component, element) }),
      ];
    case 'barcode':
      return [barcodeEntry(area, component, path, element)];
    case 'image':
      return [imageEntry(area, component, path, element)];
    case 'line': {
      // 線の SVG は太さの半分だけ外に広げてある（stroke.ts）。記録するのは線の座標の範囲。
      const insetMm = (component.thicknessMm ?? DEFAULTS.lineMm) / 2;
      const boundsMm = area.measure.boundsOf(element, insetMm);
      return [shownEntry(area, path, 'line', { ...common, boundsMm })];
    }
    case 'row': {
      const overflowMm =
        element instanceof HTMLElement ? area.measure.rowOverflowOf(element) : null;
      return [shownEntry(area, path, 'row', { ...common, overflowMm })];
    }
    case 'table':
      return [
        shownEntry(area, path, 'table', common),
        ...traceTableCells(area, component, path, element),
      ];
    case 'fixedTable':
      return [
        shownEntry(area, path, 'fixedTable', common),
        ...traceFixedTableCells(area, component, path, element),
      ];
    default:
      return [shownEntry(area, path, component.type, common)];
  }
}

function textDetailsOf(
  area: TraceArea,
  component: TextComponent,
  element: Element,
): Partial<TraceEntry> {
  const content = element.firstElementChild;
  const fontPt = content === null ? null : area.measure.fontPtOf(content);
  const overflowMm =
    element instanceof HTMLElement && content instanceof HTMLElement
      ? area.measure.textOverflowOf(element, content)
      : null;
  return {
    ...sourceOf(area, component.field),
    ...displayTextOf(area, content?.textContent ?? null),
    fontPt,
    ...(recordsOverflow(element, overflowMm) ? { overflowMm } : {}),
  };
}

/**
 * はみ出しを記録する文字か。診断と同じ文字だけを測る（data-pl-check。TextNode.vue）。高さを決めない shrink の文字
 * （overflow-width）は、収まっているときは書かない。書くと、すべての帳票の承認済みの記録と違ってしまう。
 */
function recordsOverflow(element: Element, overflowMm: TraceEntry['overflowMm']): boolean {
  const check = element.getAttribute('data-pl-check');
  if (check === 'overflow-width') return overflowMm?.width !== 0;
  return check !== null;
}

function barcodeEntry(
  area: TraceArea,
  component: BarcodeComponent,
  path: string,
  element: Element,
): TraceEntry {
  const source = { ...componentIdOf(component), ...sourceOf(area, component.field) };
  if (hasRenderError(element)) return hiddenEntry(area, path, 'barcode', 'renderError', source);
  return shownEntry(area, path, 'barcode', {
    ...source,
    ...displayTextOf(area, encodedValueOf(element)),
    boundsMm: area.measure.boundsOf(element),
  });
}

function imageEntry(
  area: TraceArea,
  component: ImageComponent,
  path: string,
  element: Element,
): TraceEntry {
  const source = { ...componentIdOf(component), ...sourceOf(area, component.field) };
  if (hasRenderError(element)) return hiddenEntry(area, path, 'image', 'renderError', source);
  if (element.childElementCount === 0)
    return hiddenEntry(area, path, 'image', 'emptyValue', source);
  return shownEntry(area, path, 'image', {
    ...source,
    boundsMm: area.measure.boundsOf(element),
  });
}
