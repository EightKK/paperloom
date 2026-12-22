import {
  createPrintRecord,
  type FormData,
  type FormDefinition,
  type PrintRecord,
} from '@paperloom/core';
import { messageOf } from '../api/http.js';

/** 発行の記録と、作れなかった理由（作れたときは空の文字列）。 */
export interface PrintRecordResult {
  readonly record?: PrintRecord;
  readonly error: string;
}

/**
 * 発行の記録を作る。作れなくても例外にせず、理由を返す。
 * 記録に使うハッシュは、別の PC から http://（IP アドレス）で開いた画面では計算できない。記録は例として
 * 見せているだけなので、作れないことを理由に印刷まで止めない。
 */
export async function tryCreatePrintRecord(
  definition: Pick<FormDefinition, 'id' | 'version'>,
  records: readonly FormData[],
): Promise<PrintRecordResult> {
  try {
    return { record: await createPrintRecord(definition, records), error: '' };
  } catch (cause) {
    return { error: messageOf(cause) };
  }
}
