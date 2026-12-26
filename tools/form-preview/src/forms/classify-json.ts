import { isPartInput } from '@paperloom/core';

/**
 * フォルダの中の JSON が何のファイルかを、中身の形から見分ける。
 * ファイル名の決まりに頼らず、どんなフォルダを開いても帳票定義を見つけられるようにする。
 */

export type JsonKind = 'definition' | 'part' | 'catalog' | 'data' | 'other';

export function classifyJson(json: unknown): JsonKind {
  if (Array.isArray(json)) {
    // まとめて印刷する印字データは、1件ずつのデータの配列。
    return json.length > 0 && json.every(isDataRecord) ? 'data' : 'other';
  }
  if (!isRecord(json)) {
    return 'other';
  }
  // 共通部品も formatVersion と body を持つので、帳票定義より先に見分ける。
  if (isPartInput(json)) {
    return 'part';
  }
  if ('formatVersion' in json && ('body' in json || 'extends' in json)) {
    return 'definition';
  }
  if (Array.isArray(json['forms'])) {
    return 'catalog';
  }
  return isDataRecord(json) ? 'data' : 'other';
}

/** 印字データ1件の形（values か lists のどちらかを持つ）。 */
function isDataRecord(value: unknown): boolean {
  if (!isRecord(value)) return false;
  const keys = Object.keys(value).filter((key) => key !== '$schema');
  return keys.length > 0 && keys.every((key) => key === 'values' || key === 'lists');
}

export function isRecord(value: unknown): value is Readonly<Record<string, unknown>> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}
