/**
 * 検証結果（Issue）の型。帳票定義・印字データ・描画結果の問題を同じ形で返す。
 * code は公開APIの一部なので、変更・削除は互換性を壊す変更として扱う（開発標準 7章）。
 */

export type IssueSeverity = 'error' | 'warning';

export const ISSUE_CODES = [
  'schema.invalid',
  'schema.exactly_one_of',
  'layout.not_allowed_here',
  'layout.position_required',
  'layout.position_not_allowed',
  'layout.size_required',
  'layout.weight_outside_row',
  'layout.out_of_bounds',
  'layout.body_must_be_box',
  'layout.page_break_not_available',
  'layout.fixed_table_count',
  'layout.fixed_table_source_mismatch',
  'layout.page_number_margin',
  'layout.labels_overlap',
  'layout.flow_not_supported',
  'layout.background_margin',
  'layout.vertical_text_cells',
  'layout.module_not_supported',
  'layout.invalid_column_range',
  'layout.column_range_overlap',
  'reference.invalid_syntax',
  'reference.unknown_field',
  'reference.unknown_list',
  'reference.unknown_list_field',
  'reference.not_a_number_field',
  'reference.page_value_not_available',
  'reference.copy_value_not_available',
  'reference.duplicate_id',
  'reference.unknown_format',
  'reference.unknown_text',
  'reference.format_type_mismatch',
  'reference.extends_unresolved',
  'reference.extends_not_found',
  'reference.extends_chain',
  'reference.extends_base_invalid',
  'reference.unused_override',
  'reference.unknown_component',
  'reference.override_not_allowed',
  'part.unresolved',
  'part.not_found',
  'part.invalid',
  'part.version_mismatch',
  'part.cycle',
  'part.too_many',
  'part.missing_field',
  'part.unknown_field',
  'part.field_type_mismatch',
  'part.duplicate_name',
  'part.not_supported',
  'data.invalid',
  'data.missing_required',
  'data.type_mismatch',
  'data.too_long',
  'data.out_of_range',
  'data.too_many_rows',
  'data.unknown_field',
  'data.unknown_list',
  'data.invalid_asset_path',
  'data.barcode_invalid',
  'data.unsupported_character',
  'catalog.duplicate_form',
  'catalog.duplicate_version',
  'catalog.published_version_missing',
  'catalog.duplicate_dataset',
  'catalog.definition_mismatch',
  'lint.small_font',
  'lint.barcode_module',
  'lint.quiet_zone',
  'lint.color_on_monochrome',
  'render.text_overflow',
  'render.row_overflow',
  'render.font_unavailable',
  'render.barcode_invalid',
  'render.asset_missing',
  'render.page_overflow',
  'render.row_too_tall',
  'render.missing_glyph',
] as const;

export type IssueCode = (typeof ISSUE_CODES)[number];

export interface Issue {
  readonly severity: IssueSeverity;
  readonly code: IssueCode;
  /** 問題のある場所。JSON Pointer（例：/body/children/2/fontPt）。 */
  readonly path: string;
  readonly message: string;
  /** 問題のある部品の id。部品が特定でき、その部品に id があるときだけ入る（component-ids.ts）。 */
  readonly componentId?: string;
  /** 共通部品の中の問題のときの、直すファイルとその中の場所（part-sources.ts）。 */
  readonly source?: IssueSource;
}

/** 共通部品のファイル（帳票定義のファイルからの相対パス）と、その中の場所（JSON Pointer）。 */
export interface IssueSource {
  readonly file: string;
  readonly path: string;
}

/** 検証の結果。エラーがなければ型の付いた値を返す。警告はどちらの場合も issues に入る。 */
export type ValidationResult<T> =
  | { readonly ok: true; readonly value: T; readonly issues: readonly Issue[] }
  | { readonly ok: false; readonly issues: readonly Issue[] };

export function createError(code: IssueCode, path: string, message: string): Issue {
  return { severity: 'error', code, path, message };
}

export function createWarning(code: IssueCode, path: string, message: string): Issue {
  return { severity: 'warning', code, path, message };
}

export function hasErrors(issues: readonly Issue[]): boolean {
  return issues.some((issue) => issue.severity === 'error');
}

/** パスの要素を JSON Pointer の文字列にする。「~」と「/」は仕様どおりに置き換える。 */
export function toJsonPointer(segments: readonly PropertyKey[]): string {
  return segments
    .map((segment) => `/${String(segment).replaceAll('~', '~0').replaceAll('/', '~1')}`)
    .join('');
}

/** JSON Pointer の末尾に要素を足す。 */
export function appendPointer(path: string, ...segments: readonly PropertyKey[]): string {
  return path + toJsonPointer(segments);
}
