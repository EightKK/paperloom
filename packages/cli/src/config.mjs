// 設定ファイル（paperloom.config.json）の形と読み方。
import { readFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { z } from 'zod';
import { SettingsError } from './errors.mjs';
import { resolveArgumentPath } from './lib/arguments.mjs';
import { foldersOverlap } from './lib/folders.mjs';

export const CONFIG_FILE_NAME = 'paperloom.config.json';

/** @typedef {'browser' | 'java'} Renderer */

/** @type {readonly [Renderer, Renderer]} */
export const RENDERERS = ['browser', 'java'];

const pathSchema = z.string().min(1);

export const configSchema = z
  .object({
    $schema: z.string().optional().describe('エディタの補完に使う JSON Schema の場所'),
    catalog: pathSchema.describe(
      '帳票の一覧（catalog.json）。帳票定義・印字データ・画像は、このファイルのあるフォルダから探す',
    ),
    tests: pathSchema
      .optional()
      .describe('期待値ファイルのフォルダ。省略すると、期待値の検査を行わない'),
    baselines: pathSchema
      .optional()
      .describe('承認済みの描画結果のフォルダ。省略すると、承認済みの描画結果と比べない'),
    fonts: pathSchema
      .optional()
      .describe(
        'Java が使う書体（TTF）のフォルダ。省略すると環境変数 PAPERLOOM_FONTS、それもなければ fonts',
      ),
    output: pathSchema
      .optional()
      .describe(
        '描画結果と result.json の出力先。省略すると output/paperloom。baselines と同じフォルダや、一方が他方の中にあるフォルダは指定できない',
      ),
    renderers: z
      .array(z.enum(RENDERERS))
      .min(1)
      .refine((names) => new Set(names).size === names.length, { message: '同じ名前が2つあります' })
      .optional()
      .describe('検査に使う描画。省略すると browser と java の両方'),
  })
  .strict()
  .describe('Paperloom の CLI の設定。相対パスは、このファイルのあるフォルダから読む');

/**
 * @typedef {object} Settings 読んだ設定。パスはすべて絶対パス
 * @property {string} directory 設定ファイルのあるフォルダ。結果に書く相対パスの起点
 * @property {string} catalog 帳票の一覧
 * @property {string} formsDirectory 帳票の一覧のあるフォルダ
 * @property {string | undefined} tests 期待値ファイルのフォルダ
 * @property {string | undefined} baselines 承認済みの描画結果のフォルダ
 * @property {string} fonts 書体のフォルダ
 * @property {string} output 出力先
 * @property {readonly Renderer[]} renderers 使う描画（browser・java の順）
 */

/**
 * 設定ファイルを読む。
 *
 * @param {{ config?: string | undefined, fonts?: string | undefined, out?: string | undefined }} options コマンドの引数。fonts と out は設定より優先する
 * @returns {Promise<Settings>}
 * @throws {SettingsError} 読めない・形の誤りがあるとき
 * @example await loadSettings({ config: 'paperloom.config.json' })
 */
export async function loadSettings({ config, fonts, out }) {
  const file = resolveArgumentPath(config ?? CONFIG_FILE_NAME);
  const directory = dirname(file);
  const values = parseConfig(file, await readJsonFile(file, '設定ファイル'));
  /** @param {string | undefined} path */
  const pathOf = (path) => (path === undefined ? undefined : resolve(directory, path));
  const catalog = resolve(directory, values.catalog);
  const renderers = values.renderers ?? RENDERERS;
  const baselines = pathOf(values.baselines);
  const output =
    out === undefined
      ? resolve(directory, values.output ?? 'output/paperloom')
      : resolveArgumentPath(out);
  if (baselines !== undefined) await requireSeparateOutput(output, baselines);
  return {
    directory,
    catalog,
    formsDirectory: dirname(catalog),
    tests: pathOf(values.tests),
    baselines,
    fonts: fontsOf(fonts, pathOf(values.fonts), directory),
    output,
    // 結果の並びが、書いた順で変わらないようにする。
    renderers: RENDERERS.filter((name) => renderers.includes(name)),
  };
}

/**
 * 出力先と、承認済みの描画結果のフォルダが重なっていないことを確かめる。描く前に出力先の組のフォルダを消すので、
 * 重なっていると、承認済みの描画結果を失い、描いた結果どうしを比べて合格にしてしまう。
 *
 * @param {string} output 出力先
 * @param {string} baselines 承認済みの描画結果のフォルダ
 * @throws {SettingsError} 重なっているとき
 * @example await requireSeparateOutput('output/paperloom', 'forms/approved')
 */
export async function requireSeparateOutput(output, baselines) {
  if (!(await foldersOverlap(output, baselines))) return;
  throw new SettingsError(
    `出力先と、承認済みの描画結果のフォルダが重なっています：${output}・${baselines}（互いに含まれない、別のフォルダを指定してください）`,
  );
}

/**
 * 書体のフォルダを決める。
 *
 * @param {string | undefined} option --fonts の値
 * @param {string | undefined} configured 設定の値（絶対パス）
 * @param {string} directory どちらもないときの起点
 * @returns {string}
 * @example fontsOf(undefined, undefined, '/work') // '/work/fonts'
 */
export function fontsOf(option, configured, directory) {
  if (option !== undefined) return resolveArgumentPath(option);
  return configured ?? resolve(process.env.PAPERLOOM_FONTS ?? join(directory, 'fonts'));
}

/**
 * @param {string} file 設定ファイル
 * @param {unknown} input 読んだ値
 * @returns {z.infer<typeof configSchema>}
 */
function parseConfig(file, input) {
  const parsed = configSchema.safeParse(input);
  if (parsed.success) return parsed.data;
  const problems = parsed.error.issues.map(
    ({ path, message }) => `  /${path.join('/')} ${message}`,
  );
  throw new SettingsError(`設定ファイル ${file} の形が正しくありません\n${problems.join('\n')}`);
}

/**
 * @param {string} file JSON のファイル
 * @param {string} label 誤りの説明に使う呼び方
 * @returns {Promise<unknown>}
 * @throws {SettingsError} ない・JSON でないとき
 * @example await readJsonFile('forms/catalog.json', '帳票の一覧')
 */
export async function readJsonFile(file, label) {
  try {
    return JSON.parse((await readFile(file, 'utf8')).replace(/^\uFEFF/, ''));
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    throw new SettingsError(`${label}を読めません：${file}（${reason}）`);
  }
}

/** 設定ファイルの JSON Schema。schema/cli-config.schema.json に書き出す（npm run schema）。 */
export function buildConfigJsonSchema() {
  const { $schema, ...rest } = z.toJSONSchema(configSchema);
  return { $schema, title: 'Paperloom の CLI の設定', ...rest };
}
