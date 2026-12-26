// 描くための準備（Chrome・画面の配信・Java のクラスパス）をまとめ、1つの帳票を描く処理に渡す。
import { basename, dirname, relative, sep } from 'node:path';
import { bundledClasspath } from './environment.mjs';
import { withAppInChrome } from './lib/chrome.mjs';
import { readEnvironment } from './lib/measurement.mjs';
import { mountedFileUrl } from './lib/static-server.mjs';
import { WEB_DIRECTORY } from './tool.mjs';

/** @typedef {import('./lib/baseline-renderer.mjs').RendererContext} RendererContext */
/** @typedef {import('./config.mjs').Renderer} Renderer */

/** 帳票の一覧のあるフォルダを、画面に配信する場所。 */
export const FORMS_PREFIX = '/forms/';

/**
 * 描く準備をして main を動かし、終わったら Chrome と配信を閉じる。
 *
 * @template T
 * @param {{ renderers: readonly Renderer[], fonts: string, formsDirectory: string, mounts?: Record<string, string> }} settings 使う描画と、配信するフォルダ
 * @param {(context: RendererContext) => Promise<T>} main 描く処理
 * @returns {Promise<T>}
 * @example await withRenderSession(settings, (context) => renderBaseline(context, formCase, directory))
 */
export async function withRenderSession({ renderers, fonts, formsDirectory, mounts }, main) {
  const java = renderers.includes('java')
    ? { classpath: await bundledClasspath(), fonts }
    : undefined;
  const base = { formsDirectory, ...(java === undefined ? {} : { java }) };
  const javaFonts = java === undefined ? undefined : fonts;
  if (!renderers.includes('browser')) {
    return main({ ...base, environment: await readEnvironment(undefined, javaFonts) });
  }
  return withAppInChrome(
    WEB_DIRECTORY,
    mounts ?? { [FORMS_PREFIX]: formsDirectory },
    async (page, url) => {
      const chrome = page.context().browser()?.version() ?? '不明';
      const environment = await readEnvironment(chrome, javaFonts);
      return main({ ...base, browser: { page, url: `${url}render.html` }, environment });
    },
  );
}

/**
 * 帳票の一覧にある帳票定義と印字データを、画面で描くときの URL の問い合わせ。
 *
 * @param {string} formsDirectory 帳票の一覧のあるフォルダ
 * @param {{ definition: string, data: string }} files 帳票定義と印字データのファイル
 * @returns {string}
 * @example queryOf('/work/forms', { definition: '/work/forms/a.json', data: '/work/forms/b.json' })
 */
export function queryOf(formsDirectory, { definition, data }) {
  /** @param {string} file */
  const urlOf = (file) =>
    FORMS_PREFIX + relative(formsDirectory, file).split(sep).map(encodeURIComponent).join('/');
  const query = { definition: urlOf(definition), data: urlOf(data), assets: FORMS_PREFIX };
  return new URLSearchParams(query).toString();
}

/**
 * 帳票の一覧を使わずに、ファイルを直接描くときの、配信するフォルダと URL の問い合わせ。
 *
 * @param {{ definition: string, data: string, assets: string }} files 帳票定義・印字データのファイルと、画像の起点のフォルダ
 * @returns {{ mounts: Record<string, string>, query: string }}
 * @example directFiles({ definition: '/a/form.json', data: '/b/data.json', assets: '/a' })
 */
export function directFiles({ definition, data, assets }) {
  const prefixes = { definition: '/__definition/', data: '/__data/', assets: '/__assets/' };
  const query = {
    definition: mountedFileUrl(prefixes.definition, basename(definition)),
    data: mountedFileUrl(prefixes.data, basename(data)),
    assets: prefixes.assets,
  };
  return {
    mounts: {
      [prefixes.definition]: dirname(definition),
      [prefixes.data]: dirname(data),
      [prefixes.assets]: assets,
    },
    query: new URLSearchParams(query).toString(),
  };
}
