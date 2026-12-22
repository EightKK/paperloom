import type { FormData } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';

/**
 * 発行の記録。どの帳票の、どの版に、どのデータを差し込んで発行したかを残す。
 * ブラウザの印刷ダイアログでキャンセルされたかどうかは分からないため、
 * 「発行を要求した記録」として扱う（ADR 0001）。
 */
export interface PrintRecord {
  readonly formId: string;
  readonly formVersion: number;
  readonly recordCount: number;
  /** 印字データの SHA-256。キーの順序に左右されないよう、キーを並べ替えたJSONから計算する。 */
  readonly dataSha256: string;
  readonly requestedAt: string;
}

/**
 * 発行の記録を作る。保存先（データベースなど）への書き込みは利用側のアプリが行う。
 * ハッシュの計算（Web Crypto）は、ブラウザでは https か localhost で開いた画面でしか使えない。それ以外で
 * 開かれることがあるアプリでは、例外を受けて、記録なしで印刷を続けるかを決める。
 *
 * @example
 * const record = await createPrintRecord(definition, records);
 * await api.savePrintRecord(record);
 * @throws Error ハッシュを計算できない環境で呼んだとき
 */
export async function createPrintRecord(
  definition: Pick<FormDefinition, 'id' | 'version'>,
  records: readonly FormData[],
  requestedAt: Date = new Date(),
): Promise<PrintRecord> {
  return {
    formId: definition.id,
    formVersion: definition.version,
    recordCount: records.length,
    dataSha256: await sha256Hex(canonicalJson(records)),
    requestedAt: requestedAt.toISOString(),
  };
}

/** キーを辞書順に並べたJSON。同じ内容なら、キーの順序が違っても同じ文字列になる。 */
export function canonicalJson(value: unknown): string {
  return JSON.stringify(value, (_key, item: unknown) => {
    if (item === null || typeof item !== 'object' || Array.isArray(item)) {
      return item;
    }
    const entries = Object.entries(item as Record<string, unknown>);
    return Object.fromEntries(entries.sort(([a], [b]) => compareCodePoints(a, b)));
  });
}

/** 文字コード順の比較。地域の設定に左右されないよう localeCompare は使わない。 */
function compareCodePoints(a: string, b: string): number {
  if (a === b) return 0;
  return a < b ? -1 : 1;
}

async function sha256Hex(text: string): Promise<string> {
  // 使えない環境では subtle がない（型の上では必ずある）。そのまま呼ぶと、理由の分からない TypeError になる。
  const subtle = (globalThis.crypto as Partial<typeof globalThis.crypto> | undefined)?.subtle;
  if (subtle === undefined) {
    throw new Error(
      '発行の記録を作れません：印字データのハッシュは、https か localhost で開いた画面でだけ計算できます',
    );
  }
  const bytes = new TextEncoder().encode(text);
  const digest = await subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join('');
}
