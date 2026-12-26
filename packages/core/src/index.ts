/**
 * @paperloom/core の公開API。
 * ここから公開していないモジュールは内部用で、予告なく変わる。
 */

// 帳票定義・印字データ・カタログの形
export * from './definition/components.js';
export * from './definition/form-definition.js';
export * from './definition/form-variant.js';
export type { ComponentOverride, ComponentOverrides } from './definition/component-override.js';
export * from './definition/form-part.js';
export * from './definition/sheet-options.js';
export * from './definition/fonts.js';
export * from './definition/condition.js';
export * from './definition/form-data.js';
export * from './definition/inputs.js';
export * from './definition/pagination.js';
export * from './definition/value-format.js';
export * from './definition/catalog.js';
export * from './definition/render-trace.js';
export { DEFAULTS } from './definition/defaults.js';
export { isAssetPath } from './definition/primitives.js';
export {
  bodyAreaOf,
  contentAreaOf,
  labelGridExtentOf,
  labelPitchOf,
  labelPositionOf,
  fixedTableWidthMm,
  fixedTableHeightMm,
  type PositionMm,
  type SizeMm,
} from './definition/geometry.js';
export {
  columnSpanOf,
  headerCellSpansOf,
  headerRowCountOf,
  isMergedColumn,
  type ColumnSpan,
  type HeaderCellSpan,
} from './definition/table-spans.js';
export { MM_PER_PT, ptToMm } from './definition/units.js';
export {
  columnCellsOf,
  hasLowerCells,
  mergedCellsOf,
  type ColumnCell,
  type ColumnCellPart,
  type RowTextSpec,
} from './definition/table-columns.js';

// 検証
export { withComponentIds } from './validation/component-ids.js';
export * from './validation/issue.js';
export { validateDefinition } from './validation/validate-definition.js';
export {
  resolveDefinition,
  type DefinitionLoader,
  type ResolvedDefinition,
} from './validation/resolve-definition.js';
export type { ResolvedOverride } from './validation/resolve-overrides.js';
export { validatePart } from './validation/parts/validate-part.js';
export {
  findPartAt,
  NOTHING_RESOLVED,
  withPartSources,
  type ResolvedPart,
  type ResolvedSources,
} from './validation/parts/part-sources.js';
export {
  listPartUsages,
  type FormWithParts,
  type PartPlace,
  type PartUsage,
} from './tools/list-part-usages.js';
export { validateRecords } from './validation/validate-data.js';
export { validateCatalog, findPublishedVersion } from './catalog/validate-catalog.js';
export { checkDefinitionMatchesCatalog } from './catalog/check-definition-matches.js';

// 値の解決と書式
export {
  parseFieldReference,
  isCopyReference,
  type FieldReference,
} from './values/field-reference.js';
export { resolveFieldValue, resolveRowValue, sumOf } from './values/resolve-value.js';
export { evaluateCondition } from './values/evaluate-condition.js';
export { evaluateRowCondition } from './values/row-condition.js';
export { findRowStyle, rowStyleIndexOf } from './values/row-style.js';
export {
  planTableRows,
  type KeepRule,
  type PlannedGroup,
  type PlannedRow,
} from './values/table-row-plan.js';
export { findRepeatedCells, type RepeatedCellText } from './values/repeated-cells.js';
export { formatValue, type ValueTextOptions } from './values/format-value.js';
export { resolveLabel, textNameOf } from './values/resolve-label.js';
export { ownValue } from './values/own-value.js';
export { resolveFormat } from './values/resolve-format.js';
export { referenceTypeOf } from './values/reference-type.js';
export type { RenderScope, PageScope, CopyScope } from './values/render-scope.js';

// ページ分割・バーコード・枠に収める計算・発行記録
export { paginate, splitIntoPages, type PaginateOptions } from './pagination/paginate.js';
export type { RenderLabel, RenderPage } from './pagination/render-page.js';
export {
  renderBarcode,
  findBarcodeProblem,
  isTwoDimensional,
  supportsHumanReadableText,
  type BarcodeRequest,
  type BarcodeResult,
  type BarcodeSymbology,
} from './barcode/render-barcode.js';
export { findFittingSize, type FitSearch, type FitResult } from './fit/find-fitting-size.js';
export {
  createPrintRecord,
  canonicalJson,
  type PrintRecord,
} from './record/create-print-record.js';
export { buildJsonSchemas } from './definition/json-schemas.js';
export { bodyPlacement, type Placement } from './definition/walk-components.js';
export { fontUsagesOf, type FontUsage } from './validation/font-usages.js';
export { buildDefinitionReference } from './tools/reference-markdown.js';

// 帳票定義を作る・直すための道具（試験データ・型の生成・点検）
export {
  generateSampleData,
  DEFAULT_SAMPLE_LENGTH,
  type SampleDataOptions,
} from './tools/generate-sample-data.js';
export {
  generateSampleCases,
  DEFAULT_SAMPLE_SEED,
  type SampleCasesOptions,
} from './tools/sample-cases/generate-sample-cases.js';
export {
  SAMPLE_RULES_VERSION,
  type InvalidSampleCase,
  type SampleCases,
  type SampleCasesResult,
  type UnmetCondition,
  type ValidSampleCase,
  type ValidSampleRule,
} from './tools/sample-cases/sample-case.js';
export { generateTypeScriptTypes } from './tools/generate-types.js';
export { generateJavaRecord, type JavaTypeOptions } from './tools/generate-java-record.js';
export {
  lintDefinition,
  DEFAULT_LINT_MIN_FONT_PT,
  type LintOptions,
} from './tools/lint-definition.js';
export { QUIET_ZONE_MM } from './tools/lint-barcodes.js';
