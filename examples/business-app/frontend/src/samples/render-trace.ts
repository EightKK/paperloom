import { collectRenderTrace } from '@paperloom/vue';
import type { LoadedForm } from '../forms-source.js';

/**
 * 描画の記録を画面に出すか（URL の問い合わせの trace=1）。ブラウザと Java を比べる compare-renderers だけが使う。
 *
 * @example isTraceRequested('?form=itemLabel&trace=1') // true
 */
export function isTraceRequested(search: string): boolean {
  return new URLSearchParams(search).get('trace') === '1';
}

/**
 * 描き終えた帳票の記録の JSON。見本の画面は試し刷りのデータだけを扱うので、印字データの値も含める
 * （業務の画面で使うときは、得意先名などが残らないよう includeValues を指定しない）。
 */
export function renderTraceJson(
  element: HTMLElement,
  { definition, records }: LoadedForm,
  labelSkip: number,
): string {
  if (definition === undefined) return '';
  return JSON.stringify(
    collectRenderTrace(element, { definition, records, labelSkip, includeValues: true }),
  );
}
