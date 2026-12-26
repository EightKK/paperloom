/**
 * @paperloom/vue の公開API。
 * ここから公開していないモジュールは内部用で、予告なく変わる。
 */
import './paperloom.css';

export { default as PaperloomDocument } from './components/PaperloomDocument.vue';
export type { AssetResolver, PrintOffset } from './injection.js';
export { printDocument } from './print/print-document.js';
export { buildPageCss, DEFAULT_FONT_FAMILY, type PageCssOptions } from './print/page-css.js';
export { READY_ATTRIBUTE, waitUntilReady } from './print/readiness.js';
export { collectDiagnostics } from './diagnostics/collect-diagnostics.js';
export { findMissingFonts, type LoadedFontFace } from './diagnostics/missing-fonts.js';
export { collectRenderTrace, type RenderTraceInput } from './diagnostics/collect-render-trace.js';
