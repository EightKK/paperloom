import type { DefinitionEntry } from './forms/file-index.js';

/**
 * 並べて表示する帳票（帳票定義のパス）の選び方。画面に依存しないのでテストできる。
 */

/** 保存しておいた選択（パスの配列の JSON）を読む。読めなければ何も選ばない。 */
export function parseSavedSelection(text: string | null): string[] {
  try {
    const value: unknown = JSON.parse(text ?? '[]');
    return Array.isArray(value) ? value.filter((item) => typeof item === 'string') : [];
  } catch {
    return [];
  }
}

/** 帳票を選ぶ・外す。選んでいれば外し、選んでいなければ最後に加える（加えた帳票は最後に並ぶ）。 */
export function toggleSelection(paths: readonly string[], path: string): string[] {
  return paths.includes(path) ? paths.filter((item) => item !== path) : [...paths, path];
}

/** 選んだパスの帳票定義を、選んだ順に並べる。置き場にないパスは飛ばす。 */
export function selectedEntriesOf(
  paths: readonly string[],
  definitions: readonly DefinitionEntry[],
): DefinitionEntry[] {
  return paths.flatMap((path) => definitions.find((entry) => entry.path === path) ?? []);
}
