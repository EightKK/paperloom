// 帳票定義を、基の帳票定義・共通部品・上書きをすべて反映した1つの帳票定義（展開済みの JSON）にして出す。
// 派生定義と共通部品を分けて書いても、実際に印刷する内容を1つのファイルで確かめられるようにする。
import { mkdir, realpath, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import { formatIssueReport, loadDefinitionFile } from '@paperloom/core/cli';
import { EXIT_CODES } from '../errors.mjs';
import { parseCommandArguments, resolveArgumentPath, UsageError } from '../lib/arguments.mjs';

/** @typedef {import('@paperloom/core').ResolvedPart} ResolvedPart */
/** @typedef {import('@paperloom/core').ResolvedOverride} ResolvedOverride */

/** @type {import('../main.mjs').Command} */
export const resolve = {
  usage: 'paperloom resolve <帳票定義> [--out <ファイル>] [--json]',
  async run(argv, { print, progress }) {
    const { values, positionals } = parseCommandArguments(argv, { out: { type: 'string' } }, 1);
    const [name] = positionals;
    if (name === undefined) throw new UsageError('帳票定義を指定してください');
    const file = resolveArgumentPath(name);
    const out = values.out === undefined ? undefined : resolveArgumentPath(values.out);
    if (out !== undefined) await checkOutput(file, out);

    const definition = await loadDefinitionFile(file);
    // 標準出力をそのままファイルに保存できるように、説明は標準エラーに出す。
    if (definition.issues.length > 0) {
      progress(formatIssueReport([{ file: name, issues: definition.issues }]));
    }
    const { issues } = definition;
    if (!definition.ok) return { exitCode: EXIT_CODES.failed, result: { issues } };

    const { value, parts, overrides } = definition;
    for (const line of [...parts.map(lineOfPart), ...overrides.map(lineOfOverride)]) progress(line);
    const text = JSON.stringify(value, null, 2);
    if (out === undefined) {
      print(text);
    } else {
      await mkdir(dirname(out), { recursive: true });
      await writeFile(out, `${text}\n`);
      progress(`展開済みの帳票定義を書き出しました：${values.out}`);
    }
    return { exitCode: EXIT_CODES.ok, result: { definition: value, parts, overrides, issues } };
  },
};

/**
 * 元の帳票定義を展開済みの内容で上書きすると、派生定義と共通部品の指定が失われるので、同じファイルには書かせない。
 *
 * @param {string} file 帳票定義
 * @param {string} out 出力先
 */
async function checkOutput(file, out) {
  const [source, target] = await Promise.all(
    [file, out].map((path) => realpath(path).catch(() => path)),
  );
  if (source === target) {
    throw new UsageError('--out に、展開する帳票定義と同じファイルは指定できません');
  }
}

/**
 * @param {ResolvedPart} part 組み込んだ共通部品
 * @returns {string}
 */
function lineOfPart({ id, partId, version, file }) {
  return `共通部品　${id}：${partId} 第${version}版（${file}）`;
}

/**
 * @param {ResolvedOverride} override 派生定義で変えた属性
 * @returns {string}
 */
function lineOfOverride({ componentId, attribute, before, after }) {
  return `上書き　${componentId} の ${attribute}：${before ?? '指定なし'} → ${after}`;
}
