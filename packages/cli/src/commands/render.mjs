// 描画。帳票の一覧の組か、指定した帳票定義と印字データを、PDF・描画の記録・ページ画像にする。
import { existsSync } from 'node:fs';
import { basename, dirname } from 'node:path';
import { loadCases, renderCase, renderCases } from '../checks.mjs';
import { CONFIG_FILE_NAME, fontsOf, loadSettings, RENDERERS } from '../config.mjs';
import { requireEnvironment } from '../environment.mjs';
import { SettingsError } from '../errors.mjs';
import { parseCommandArguments, resolveArgumentPath, UsageError } from '../lib/arguments.mjs';
import { findCatalogDirectory } from '../lib/catalog-directory.mjs';
import { loadDefinition } from '../lib/form-tests.mjs';
import { outputDirectoryOf } from '../lib/output-directory.mjs';
import { checkStep, finishChecks } from '../report.mjs';
import { directFiles, withRenderSession } from '../session.mjs';

const usage = [
  'paperloom render [--config <設定ファイル>] [--only <名前>]... [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
  'paperloom render <帳票定義> <印字データ> [--renderer browser|java]... [--assets <フォルダ>] [--fonts <フォルダ>] [--out <フォルダ>] [--json]',
].join('\n  ');

/** @param {readonly string[]} argv */
function parse(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    {
      config: { type: 'string' },
      only: { type: 'string', multiple: true },
      renderer: { type: 'string', multiple: true },
      assets: { type: 'string' },
      fonts: { type: 'string' },
      out: { type: 'string' },
    },
    2,
  );
  const isDirect = positionals.length > 0;
  if (positionals.length === 1) throw new UsageError('印字データのファイルも指定してください');
  if (isDirect && (values.config !== undefined || values.only !== undefined)) {
    throw new UsageError('--config・--only と帳票定義のファイルは、同時に指定できません');
  }
  if (!isDirect && (values.renderer !== undefined || values.assets !== undefined)) {
    throw new UsageError(
      '--renderer と --assets は、帳票定義と印字データのファイルと一緒に指定してください',
    );
  }
  return { values, files: positionals.map((file) => resolveArgumentPath(file)) };
}

/** @typedef {ReturnType<typeof parse>['values']} Values */

/**
 * @param {readonly string[] | undefined} names --renderer の値
 * @param {readonly import('../config.mjs').Renderer[]} configured 指定がないときの描画
 * @returns {readonly import('../config.mjs').Renderer[]}
 */
function renderersOf(names, configured) {
  if (names === undefined) return configured;
  const unknown = names.filter((name) => !RENDERERS.some((renderer) => renderer === name));
  if (unknown.length > 0)
    throw new UsageError(`--renderer は browser か java です：${unknown.join('、')}`);
  return RENDERERS.filter((name) => names.includes(name));
}

/**
 * 帳票定義を直接描くときの書体・出力先・描画。設定ファイルがあれば、ほかのコマンドと同じものを使う。
 * 設定ファイルがないフォルダでも、1つの帳票を描けるようにする。
 *
 * @param {Values} values 引数
 */
async function directSettings(values) {
  const directory = resolveArgumentPath('.');
  if (existsSync(resolveArgumentPath(CONFIG_FILE_NAME))) return loadSettings(values);
  const output = resolveArgumentPath(values.out ?? 'output/paperloom');
  return { fonts: fontsOf(values.fonts, undefined, directory), output, renderers: RENDERERS };
}

/**
 * @param {readonly string[]} files 帳票定義と印字データ
 * @param {Values} values 引数
 * @param {import('../report.mjs').CommandOutput} io 出し方
 */
async function renderDirect([definition = '', data = ''], values, io) {
  const formsDirectory =
    values.assets === undefined
      ? (findCatalogDirectory(dirname(definition)) ?? dirname(definition))
      : resolveArgumentPath(values.assets);
  const form = await loadDefinition(definition).catch((/** @type {Error} */ error) => {
    throw new SettingsError(error.message);
  });
  const { mounts, query } = directFiles({ definition, data, assets: formsDirectory });
  const base = resolveArgumentPath('.');
  const { fonts, output, renderers } = await directSettings(values);
  const directory = outputDirectoryOf(output, form);
  const name = basename(directory);
  const settings = {
    ...{ renderers: renderersOf(values.renderer, renderers), formsDirectory, mounts, fonts },
  };
  await requireEnvironment(settings);
  const { id, version } = form;
  const formCase = {
    name,
    form: id,
    version,
    dataset: basename(data, '.json'),
    query,
    definition,
    data,
  };
  const result = await withRenderSession(settings, (context) =>
    renderCase(context, formCase, directory),
  );
  return finishChecks({ steps: [checkStep('render', [result])], directory: base, output }, io);
}

/** @type {import('../main.mjs').Command} */
export const render = {
  usage,
  async run(argv, io) {
    const { values, files } = parse(argv);
    if (files.length > 0) return renderDirect(files, values, io);
    const settings = await loadSettings(values);
    const cases = await loadCases(settings, values.only ?? []);
    await requireEnvironment(settings);
    const steps = [checkStep('render', await renderCases(settings, cases, io.progress))];
    return finishChecks({ steps, ...settings }, io);
  },
};
