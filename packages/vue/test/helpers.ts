import {
  validateDefinition,
  validateRecords,
  type FormData,
  type FormDefinition,
} from '@paperloom/core';
import { flushPromises, mount } from '@vue/test-utils';
import { PaperloomDocument, type AssetResolver } from '../src/index.js';

export {
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
  copy,
} from '../../core/test/fixtures.js';

/** 検証を通した帳票定義と印字データで、帳票を描画する。 */
export async function renderForm(
  definitionInput: unknown,
  dataInput: unknown,
  resolveAsset?: AssetResolver,
  labelSkip = 0,
) {
  const definition = expectValid(validateDefinition(definitionInput));
  const records = expectValid(validateRecords(definition, dataInput));
  const wrapper = mount(PaperloomDocument, {
    props: { definition, records, resolveAsset, labelSkip },
    attachTo: document.body,
  });
  await settle();
  return wrapper;
}

/** 描画の完了（フォント・画像・次の描画の待ち）まで進める。 */
export async function settle(): Promise<void> {
  await flushPromises();
  await new Promise((resolve) => requestAnimationFrame(() => resolve(undefined)));
  await flushPromises();
}

function expectValid<T>(
  result: { ok: true; value: T } | { ok: false; issues: readonly unknown[] },
): T {
  if (!result.ok) throw new Error(JSON.stringify(result.issues, null, 2));
  return result.value;
}

export type { FormData, FormDefinition };
