import { errorReasonOf } from '../../definition/unknown-value.js';
import { isPartInput, type FormPart } from '../../definition/form-part.js';
import type { IssueCode } from '../issue.js';
import { validatePart } from './validate-part.js';

export type LoadedPart =
  | { readonly ok: true; readonly part: FormPart }
  | { readonly ok: false; readonly code: IssueCode; readonly message: string };

/** 共通部品のファイル（帳票定義のファイルからの相対パス）を読み込んで検証する関数。 */
export type PartLoader = (file: string) => Promise<LoadedPart>;

/** 同じファイルを何度も使う帳票のために、1つの帳票の中では1回だけ読み込む。 */
export function createPartLoader(loadJson: (reference: string) => Promise<unknown>): PartLoader {
  const loaded = new Map<string, Promise<LoadedPart>>();
  return (file) => {
    const part = loaded.get(file) ?? loadPart(file, loadJson);
    loaded.set(file, part);
    return part;
  };
}

async function loadPart(
  file: string,
  loadJson: (reference: string) => Promise<unknown>,
): Promise<LoadedPart> {
  let input: unknown;
  try {
    input = await loadJson(file);
  } catch (error) {
    const message = `共通部品「${file}」を読み込めません：${errorReasonOf(error)}`;
    return { ok: false, code: 'part.not_found', message };
  }
  if (!isPartInput(input)) {
    const message = `「${file}」は共通部品のファイル（kind が part）ではありません`;
    return { ok: false, code: 'part.invalid', message };
  }
  const result = validatePart(input);
  if (result.ok) return { ok: true, part: result.value };
  const errors = result.issues.filter((issue) => issue.severity === 'error');
  const first = errors[0];
  const place = first === undefined ? '' : `（最初のエラー：${first.code} ${first.path || '/'}）`;
  const message = `共通部品「${file}」にエラーが ${errors.length} 件あります${place}。先に共通部品を直してください`;
  return { ok: false, code: 'part.invalid', message };
}
