import { readFileSync } from 'node:fs';
import { hasErrors, type Catalog } from '@paperloom/core';
import { beforeAll, describe, expect, it, vi } from 'vitest';
import type * as forms from '../src/forms-source.js';
import { selectionOf } from '../src/form-selection.js';

/**
 * カタログから選んだ帳票定義の id・版が、カタログの記載と違うとき、別の帳票・版を描かないことを確かめる。
 * カタログは有効な帳票定義を指しているが、その中身は別の帳票（wrongForm）の第1版、という状況を
 * テストの中で作る（公開済みの帳票定義は書き換えない）。
 */

// forms-source は読み込むときに document を使うので、node で動かすこのテストでは先に用意する。
vi.stubGlobal('document', { baseURI: 'http://localhost/' });

const itemLabelV1 = JSON.parse(
  readFileSync(
    new URL('../../../../samples/definitions/item-label-v1.json', import.meta.url),
    'utf8',
  ),
) as Record<string, unknown>;

const catalog: Catalog = {
  forms: [
    {
      id: 'itemLabel',
      title: '現品票',
      publishedVersion: 2,
      versions: [
        { version: 1, file: 'definitions/ok-v1.json' },
        { version: 2, file: 'definitions/wrong.json' },
      ],
    },
  ],
};

const files: Record<string, unknown> = {
  '/forms/definitions/ok-v1.json': itemLabelV1,
  // 有効な帳票定義だが、別の帳票の第1版
  '/forms/definitions/wrong.json': { ...itemLabelV1, id: 'wrongForm' },
};

let source: typeof forms;

beforeAll(async () => {
  vi.stubGlobal('fetch', async (url: URL) => {
    const body = files[new URL(url).pathname];
    return body === undefined
      ? new Response('', { status: 404 })
      : new Response(JSON.stringify(body), { status: 200 });
  });
  source = await import('../src/forms-source.js');
});

describe('loadForm（カタログから読む）', () => {
  it('中身がカタログと一致する版は読める', async () => {
    const loaded = await source.loadForm(selectionOf(catalog.forms[0]!, 1), catalog);
    expect(loaded.definitionIssues).toEqual([]);
    expect(loaded.definition?.id).toBe('itemLabel');
  });

  it('別の帳票の中身なら、定義を返さず、指定と実際の値を問題に出す', async () => {
    // 第2版（公開版）が wrongForm の第1版を指している
    const loaded = await source.loadForm(selectionOf(catalog.forms[0]!), catalog);
    expect(loaded.definition).toBeUndefined();
    expect(loaded.records).toEqual([]);
    expect(hasErrors(loaded.definitionIssues)).toBe(true);
    const [issue] = loaded.definitionIssues;
    expect(issue).toMatchObject({
      code: 'catalog.definition_mismatch',
      path: '/forms/0/versions/1/file',
    });
    expect(issue?.message).toContain('「itemLabel」の第2版');
    expect(issue?.message).toContain('「wrongForm」の第1版');
  });
});

describe('loadFiles（ファイルを直接指定）', () => {
  it('カタログの指定がなければ、中身が何であってもそのまま読む', async () => {
    const loaded = await source.loadFiles(
      new URL('/forms/definitions/wrong.json', 'http://localhost/'),
      undefined,
    );
    expect(loaded.definitionIssues).toEqual([]);
    expect(loaded.definition?.id).toBe('wrongForm');
  });
});

describe('loadDefinitionFile（サーバが示したファイルを読む）', () => {
  it('サーバが示した帳票・版と中身が違えば失敗する（読み込み済みでも毎回確かめる）', async () => {
    const wanted = { id: 'itemLabel', version: 2 };
    for (let times = 0; times < 2; times += 1) {
      await expect(source.loadDefinitionFile('definitions/wrong.json', wanted)).rejects.toThrow(
        /「itemLabel」の第2版.*「wrongForm」の第1版/,
      );
    }
  });

  it('一致すれば読める。指定がなければ確かめない', async () => {
    const matched = await source.loadDefinitionFile('definitions/ok-v1.json', {
      id: 'itemLabel',
      version: 1,
    });
    expect(matched.id).toBe('itemLabel');
    expect((await source.loadDefinitionFile('definitions/wrong.json')).id).toBe('wrongForm');
  });
});
