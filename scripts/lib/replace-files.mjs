// 帳票の一覧にない帳票定義や印字データを、一覧の組の代わりに描く（baseline の --definition など）。
import { basename, dirname } from 'node:path';
import { mountedFileUrl } from '../../packages/cli/src/lib/static-server.mjs';
import { FORMS_MOUNTS } from './sample-app.mjs';

/** @typedef {import('../../packages/cli/src/lib/form-cases.mjs').CompareCase} CompareCase */

/**
 * 組を、一覧にない帳票定義か印字データで描くものに差し替える。ブラウザに渡す配信の割り当ても返す。
 *
 * @param {CompareCase} testCase 差し替える組
 * @param {{ definition?: string | undefined, data?: string | undefined }} files 代わりに使うファイル（絶対パス）
 * @returns {{ testCase: CompareCase, mounts: Record<string, string> }}
 * @example replaceFiles(testCase, { definition: '/work/item-label-v3.json' })
 */
export function replaceFiles(testCase, files) {
  const definition = files.definition ?? testCase.definition;
  const data = files.data ?? testCase.data;
  const query = new URLSearchParams({
    definition: mountedFileUrl('/__check/definition/', basename(definition)),
    data: mountedFileUrl('/__check/data/', basename(data)),
    assets: '/forms/',
  });
  return {
    testCase: { ...testCase, definition, data, query: query.toString() },
    mounts: {
      ...FORMS_MOUNTS,
      '/__check/definition/': dirname(definition),
      '/__check/data/': dirname(data),
    },
  };
}
