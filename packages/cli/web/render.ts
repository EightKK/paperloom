// CLI（packages/cli/src）が Chrome で開き、帳票を1つ描く画面。URL の definition・data・assets で描くファイルを、
// trace=1 で描画の記録を出すこと、labelSkip でラベル用紙の1枚目の飛ばす面の数を指定する。結果は、CLI（src/lib/form-page.mjs・chrome.mjs）が読む属性と class で出す。
import '@fontsource/biz-udgothic/400.css';
import '@fontsource/biz-udgothic/700.css';
import '@fontsource/biz-udmincho/400.css';
import '@fontsource/biz-udmincho/700.css';
import '@fontsource/biz-udpgothic/400.css';
import '@fontsource/biz-udpgothic/700.css';
import '@fontsource/biz-udpmincho/400.css';
import '@fontsource/biz-udpmincho/700.css';
import '@fontsource/zen-old-mincho/400.css';
import '@fontsource/zen-old-mincho/700.css';
import '@fontsource/zen-maru-gothic/400.css';
import '@fontsource/zen-maru-gothic/700.css';
import '@paperloom/vue/style.css';
import {
  resolveDefinition,
  validateRecords,
  withPartSources,
  type FormData,
  type FormDefinition,
  type Issue,
  type ResolvedSources,
} from '@paperloom/core';
import { collectRenderTrace, PaperloomDocument } from '@paperloom/vue';
import { createApp, h } from 'vue';

const result = elementOf('result');

function elementOf(id: string): HTMLElement {
  const element = document.getElementById(id);
  if (element === null) throw new Error(`画面に ${id} がありません`);
  return element;
}

function append(className: string, text = ''): HTMLElement {
  const element = document.createElement('div');
  element.className = className;
  element.textContent = text;
  result.append(element);
  return element;
}

function showIssues(issues: readonly Issue[]): void {
  for (const { severity, code, path, message, componentId, source } of issues) {
    const data = { severity, code, path, message, ...(componentId ? { componentId } : {}) };
    const from = source ? { sourceFile: source.file, sourcePath: source.path } : {};
    Object.assign(append('issue', message).dataset, data, from);
  }
}

async function fetchJson(url: URL): Promise<unknown> {
  const response = await fetch(url, { cache: 'no-store' });
  if (!response.ok) {
    throw new Error(`${url.pathname} を読み込めませんでした（HTTP ${response.status}）`);
  }
  return JSON.parse((await response.text()).replace(/^\uFEFF/, ''));
}

function urlOf(params: URLSearchParams, name: string): URL {
  const value = params.get(name);
  if (value === null) throw new Error(`URL に ${name} の指定がありません`);
  return new URL(value, location.origin);
}

interface LoadedForm {
  readonly resolved: ResolvedSources;
  readonly form: { definition: FormDefinition; records: FormData[] };
}

/** 帳票定義と印字データを読んで検証する。誤りがあれば undefined（検証の結果は画面に出す）。 */
async function load(definitionUrl: URL, dataUrl: URL): Promise<LoadedForm | undefined> {
  const definition = await resolveDefinition(await fetchJson(definitionUrl), (reference) =>
    fetchJson(new URL(reference, definitionUrl)),
  );
  showIssues(definition.issues);
  if (!definition.ok) return undefined;
  const records = validateRecords(definition.value, await fetchJson(dataUrl));
  showIssues(records.issues);
  if (!records.ok) return undefined;
  const form = { definition: definition.value, records: [...records.value] };
  return { form, resolved: definition };
}

async function main(): Promise<void> {
  const params = new URLSearchParams(location.search);
  const assets = urlOf(params, 'assets');
  const loaded = await load(urlOf(params, 'definition'), urlOf(params, 'data'));
  if (loaded === undefined) {
    append('invalid').dataset['loadState'] = 'invalid';
    return;
  }
  const { form, resolved } = loaded;
  const container = elementOf('app');
  const labelSkip = Number(params.get('labelSkip') ?? 0);
  const onRendered = (issues: Issue[]): void => {
    showIssues(withPartSources(issues, resolved));
    if (params.get('trace') !== '1') return;
    const trace = collectRenderTrace(container, { ...form, labelSkip, includeValues: true });
    append('render-trace', JSON.stringify(trace)).hidden = true;
  };
  const resolveAsset = (path: string): string => new URL(path, assets).href;
  const props = { ...form, labelSkip, resolveAsset, onRendered };
  createApp({ render: () => h(PaperloomDocument, props) }).mount(container);
}

main().catch((error: unknown) => {
  append('load-error', error instanceof Error ? error.message : String(error));
});
