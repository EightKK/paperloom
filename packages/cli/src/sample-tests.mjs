// 帳票定義から試験データを作り、正常系は描いて、異常系は検証して確かめる。
import { mkdir, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { generateSampleCases, validateRecords } from '@paperloom/core';
import { readCatalog } from './checks.mjs';
import { readJsonFile } from './config.mjs';
import { SettingsError } from './errors.mjs';
import { loadDefinition } from './lib/form-tests.mjs';
import {
  BROWSER_PAGES,
  checkInBrowser,
  checkInJava,
  createPool,
  JAVA_WORKERS,
  validateInJava,
} from './lib/sample-renderer.mjs';
import { mountedFileUrl } from './lib/static-server.mjs';
import { FORMS_PREFIX, queryOf, withRenderSession } from './session.mjs';

/** @typedef {import('./config.mjs').Settings} Settings */
/** @typedef {import('./checks.mjs').CheckResult} CheckResult */
/** @typedef {import('./session.mjs').RendererContext} RendererContext */
/** @typedef {import('./lib/sample-renderer.mjs').SampleRendering} SampleRendering */
/** @typedef {import('./lib/sample-judge.mjs').SampleFinding} SampleFinding */
/** @typedef {import('@paperloom/core').SampleCases} SampleCases */

/** 作った試験データを、画面に配信する場所。 */
const SAMPLES_PREFIX = '/__samples/';
/** 同時に確かめる帳票の数。ブラウザと Java の片方だけが残って待つ時間を減らす。 */
const CONCURRENT_FORMS = 3;
/** 1つの帳票の結果に出す、異常系の不一致の上限。同じ原因で全項目が違うときに、画面が埋まらないようにする。 */
const MAX_INVALID_DETAILS = 20;

/** @typedef {SampleFinding & { sample: string, renderer: string }} SampleProblem 見つけた試験データと描画を付けた問題 */

/**
 * @typedef {object} SampleForm 確かめる帳票の版
 * @property {string} name 名前（<帳票の id>-v<版>）
 * @property {string} form 帳票の id
 * @property {boolean} isLatest 最も新しい版か
 * @property {string} definitionFile 帳票定義のファイル
 * @property {string | undefined} baseFile 基の印字データのファイル。試し刷りのデータの1つ目
 */

/**
 * 帳票の一覧から、確かめる帳票の版を作る。版を指定しなければ、帳票ごとに最も新しい版だけを確かめる。
 * 公開した版は書き換えられず、見つけた問題は次の版で直すので、前の版の不合格は残り続けるため。
 *
 * @param {Settings} settings 設定
 * @param {readonly string[]} only 帳票の id（最も新しい版）か、名前（その版）。空ならすべての帳票
 * @returns {Promise<SampleForm[]>}
 * @throws {SettingsError} 合う帳票がない指定があるとき
 * @example await loadSampleForms(settings, ['itemLabel'])
 */
export async function loadSampleForms(settings, only) {
  const { forms } = await readCatalog(settings);
  const all = forms.flatMap(({ id, versions, datasets }) => {
    const latest = Math.max(...versions.map(({ version }) => version));
    return versions.map(({ version, file }) => ({
      name: `${id}-v${version}`,
      form: id,
      isLatest: version === latest,
      definitionFile: join(settings.formsDirectory, file),
      baseFile: datasets?.[0] && join(settings.formsDirectory, datasets[0].file),
    }));
  });
  const unknown = only.filter((id) => !all.some(({ name, form }) => name === id || form === id));
  if (unknown.length > 0) {
    throw new SettingsError(`--only に合う帳票がありません：${unknown.join('、')}`);
  }
  const selected = all.filter(
    ({ name, form, isLatest }) =>
      only.includes(name) || (isLatest && (only.length === 0 || only.includes(form))),
  );
  if (selected.length === 0) throw new SettingsError('帳票の一覧に帳票がありません');
  return selected;
}

/**
 * 帳票ごとに試験データを作って確かめる。
 *
 * @param {Settings} settings 設定
 * @param {readonly SampleForm[]} forms 確かめる帳票
 * @param {number} seed 試験データを決める番号
 * @param {(line: string) => void} progress 進捗の出し方
 * @returns {Promise<CheckResult[]>}
 * @example await checkSamples(settings, forms, 1, console.error)
 */
export async function checkSamples(settings, forms, seed, progress) {
  const mounts = {
    [FORMS_PREFIX]: settings.formsDirectory,
    [SAMPLES_PREFIX]: settings.output,
  };
  return withRenderSession({ ...settings, mounts }, async (context) => {
    const session = await openSession(context);
    const withForm = createPool(Array.from({ length: CONCURRENT_FORMS }));
    return Promise.all(
      forms.map((form, index) =>
        withForm(async () => {
          progress(`試験データ ${index + 1}／${forms.length}：${form.name}`);
          const directory = join(settings.output, form.name);
          try {
            return await checkForm(session, form, directory, seed);
          } catch (error) {
            const reason = error instanceof Error ? error.message : String(error);
            return /** @type {CheckResult} */ ({
              ...{ name: form.name, status: 'failed', reason, directory },
            });
          }
        }),
      ),
    );
  });
}

/**
 * @typedef {object} SampleSession 帳票をまたいで使い回す、描くためのもの
 * @property {string} formsDirectory 帳票の一覧のあるフォルダ
 * @property {ReturnType<typeof createPool<NonNullable<RendererContext['browser']>>> | undefined} withBrowser
 *   空いている Chrome のページで動かす。ブラウザで描かないなら undefined
 * @property {ReturnType<typeof createPool<NonNullable<RendererContext['java']>>> | undefined} withJava
 *   同時に動かす数を抑えて Java を動かす。Java で描かないなら undefined
 */

/**
 * @param {RendererContext} context 描くのに必要なもの
 * @returns {Promise<SampleSession>}
 */
async function openSession({ browser, java, formsDirectory }) {
  const chrome = browser?.page.context().browser();
  const pages =
    browser === undefined || !chrome
      ? []
      : [
          browser,
          ...(await Promise.all(
            Array.from({ length: BROWSER_PAGES - 1 }, async () => ({
              page: await chrome.newPage(),
              url: browser.url,
            })),
          )),
        ];
  return {
    formsDirectory,
    withBrowser: browser === undefined ? undefined : createPool(pages),
    withJava:
      java === undefined ? undefined : createPool(Array.from({ length: JAVA_WORKERS }, () => java)),
  };
}

/**
 * @param {SampleSession} context 描くのに必要なもの
 * @param {SampleForm} form 確かめる帳票
 * @param {string} directory 出力先。先に空にする
 * @param {number} seed
 * @returns {Promise<CheckResult>}
 */
async function checkForm(context, form, directory, seed) {
  const { name, definitionFile, baseFile } = form;
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const definition = await loadDefinition(definitionFile);
  const generated = generateSampleCases(definition, { base: await readBase(baseFile), seed });
  if (!generated.ok) {
    const details = generated.issues.map(({ code, path, message }) => `${code} ${path} ${message}`);
    const reason =
      '試験データを作れません。帳票の一覧の datasets の1つ目に、問題のない印字データを指定してください';
    return { name, status: 'failed', reason, details, directory };
  }
  const { valid, invalid, unmetConditions } = generated.value;
  const findings = await renderSamples(context, form, definition, generated.value, directory);
  const mismatches = await checkInvalid(context, form, definition, generated.value, directory);
  const failed = findings.filter(({ isFailure }) => isFailure);
  const failedNames = new Set(failed.map(({ sample }) => sample));
  await writeJson(join(directory, 'cases.json'), summaryOf(generated.value, findings));
  const counts = `正常系 ${valid.length} 件・異常系 ${invalid.length} 件`;
  const unmet = unmetConditions.map(
    ({ path, outcome }) => `${path} を${outcome ? '満たす' : '満たさない'}データを作れません`,
  );
  const notes = [...groupByMessage(findings.filter(({ isFailure }) => !isFailure)), ...unmet];
  const isOk = failed.length === 0 && mismatches.length === 0;
  const reason = isOk
    ? counts
    : `${counts}のうち、正常系 ${failedNames.size} 件・異常系 ${mismatches.length} 件が不合格`;
  const details = [...groupByMessage(failed), ...mismatches.slice(0, MAX_INVALID_DETAILS)];
  return { name, status: isOk ? 'passed' : 'failed', reason, details, notes, directory };
}

/**
 * 正常系を描いて確かめる。
 *
 * @param {SampleSession} context
 * @param {SampleForm} form
 * @param {import('@paperloom/core').FormDefinition} definition
 * @param {SampleCases} cases
 * @param {string} directory
 * @returns {Promise<SampleProblem[]>}
 */
async function renderSamples(context, { name, definitionFile }, definition, { valid }, directory) {
  const { withBrowser, withJava, formsDirectory } = context;
  const renderings = await Promise.all(
    valid.map(async (sample) => {
      const file = join(directory, sample.id);
      const dataFile = `${file}.json`;
      await writeJson(dataFile, sample.records);
      const query = new URLSearchParams(
        queryOf(formsDirectory, { definition: definitionFile, data: definitionFile }),
      );
      query.set('data', mountedFileUrl(`${SAMPLES_PREFIX}${name}/`, `${sample.id}.json`));
      query.set('labelSkip', String(sample.labelSkip));
      query.set('trace', '1');
      return { definition, definitionFile, sample, dataFile, query: query.toString(), file };
    }),
  );
  /**
   * @param {string} renderer
   * @param {(rendering: SampleRendering) => Promise<SampleFinding[]>} check
   */
  const checkAll = (renderer, check) =>
    renderings.map(async (rendering) =>
      (await check(rendering)).map((finding) => ({
        ...finding,
        renderer,
        sample: rendering.sample.id,
      })),
    );
  const results = await Promise.all([
    ...(withBrowser === undefined
      ? []
      : checkAll('ブラウザ', (item) => withBrowser((browser) => checkInBrowser(browser, item)))),
    ...(withJava === undefined
      ? []
      : checkAll('Java', (item) => withJava((java) => checkInJava(java, formsDirectory, item)))),
  ]);
  return results.flat();
}

/**
 * 異常系が、想定した診断だけになるかを確かめる。1件ずつ Java を起動すると遅いので、1つの配列にまとめて検証する。
 *
 * @param {SampleSession} context
 * @param {SampleForm} form
 * @param {import('@paperloom/core').FormDefinition} definition
 * @param {SampleCases} cases
 * @param {string} directory
 * @returns {Promise<string[]>} 想定と違うものの説明
 */
async function checkInvalid({ withJava }, { definitionFile }, definition, { invalid }, directory) {
  const records = invalid.map(({ record }) => record);
  const dataFile = join(directory, 'invalid.json');
  await writeJson(dataFile, records);
  const outputs = [
    { name: 'TypeScript', issues: validateRecords(definition, records).issues },
    ...(withJava === undefined
      ? []
      : [
          {
            name: 'Java',
            issues: await withJava((java) =>
              validateInJava(java, { definitionFile, dataFile, directory }),
            ),
          },
        ]),
  ];
  return outputs.flatMap(({ name, issues }) => {
    /** @type {string[][]} */
    const actual = invalid.map(() => []);
    for (const { code, path } of issues) {
      const [, index = '', rest = ''] = /^\/(\d+)(.*)$/.exec(path) ?? [];
      actual[Number(index)]?.push(`${code} ${rest}`);
    }
    return invalid.flatMap(({ description, expectedIssues }, index) => {
      const expected = expectedIssues.map(({ code, path }) => `${code} ${path}`).sort();
      const found = (actual[index] ?? []).sort();
      if (expected.join('\n') === found.join('\n')) return [];
      const text = found.length === 0 ? '診断なし' : found.join('、');
      return [`${name} の検証：${description}：想定 ${expected.join('、')}、実際 ${text}`];
    });
  });
}

/**
 * 同じ問題を、起きた描画と試験データの名前を付けて1行にまとめる。
 *
 * @param {readonly SampleProblem[]} problems
 * @returns {string[]}
 */
function groupByMessage(problems) {
  /** @type {Map<string, { renderers: Set<string>, samples: Set<string> }>} */
  const groups = new Map();
  for (const { message, renderer, sample } of problems) {
    const group = groups.get(message) ?? { renderers: new Set(), samples: new Set() };
    group.renderers.add(renderer);
    group.samples.add(sample);
    groups.set(message, group);
  }
  return [...groups].map(
    ([message, { renderers, samples }]) =>
      `${message}［${[...renderers].join('・')}：${[...samples].join('・')}］`,
  );
}

/**
 * 後から同じデータを作り直せるように残す記録。
 *
 * @param {SampleCases} cases
 * @param {readonly SampleProblem[]} findings
 */
function summaryOf({ rulesVersion, seed, valid, invalid }, findings) {
  return {
    rulesVersion,
    seed,
    valid: valid.map(({ id, rule, description, labelSkip, expectedPages }) => ({
      ...{ id, rule, description, labelSkip, expectedPages },
      findings: findings
        .filter(({ sample }) => sample === id)
        .map(({ renderer, isFailure, message }) => ({ renderer, isFailure, message })),
    })),
    invalid: invalid.map(({ id, description, expectedIssues }) => ({
      ...{ id, description, expectedIssues },
    })),
  };
}

/**
 * @param {string | undefined} file
 * @returns {Promise<import('@paperloom/core').FormData | undefined>} 印字データの1件目
 */
async function readBase(file) {
  if (file === undefined) return undefined;
  const data = /** @type {any} */ (await readJsonFile(file, '印字データ'));
  return Array.isArray(data) ? data[0] : data;
}

/** @param {string} file @param {unknown} value */
async function writeJson(file, value) {
  await writeFile(file, `${JSON.stringify(value, null, 2)}\n`);
}
