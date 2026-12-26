import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { validateDefinition } from '@paperloom/core';
import { describe, expect, it, vi } from 'vitest';
import { main } from '../src/main.mjs';
import { createProject, runCli, writeJson } from './project.js';

/** ロゴを持つ共通部品を使う帳票と、そのロゴを変える派生定義。 */
function createVariantProject(overrides: unknown): string {
  const directory = createProject();
  writeJson(directory, 'forms/company.json', {
    ...{ formatVersion: 1, kind: 'part', id: 'company', version: 2, title: '自社情報' },
    body: {
      ...{ type: 'box', widthMm: 40, heightMm: 10 },
      children: [
        { type: 'image', id: 'logo', src: 'a.png', xMm: 0, yMm: 0, widthMm: 10, heightMm: 5 },
      ],
    },
  });
  writeJson(directory, 'forms/base.json', {
    ...{ formatVersion: 1, id: 'base', version: 1, title: '納品書', inputs: {} },
    paper: { widthMm: 100, heightMm: 50, marginMm: 0 },
    pagination: { mode: 'single' },
    body: {
      type: 'box',
      children: [{ type: 'part', id: 'issuer', file: 'company.json', version: 2, xMm: 0, yMm: 0 }],
    },
  });
  writeJson(directory, 'forms/a.json', {
    ...{ formatVersion: 1, id: 'a', version: 1, title: 'A社向け', extends: 'base.json' },
    overrides,
  });
  return directory;
}

const LOGO = { issuer_logo: { src: 'b.png', alt: 'B' } };

describe('paperloom resolve', () => {
  it('基の定義・共通部品・上書きを反映した定義を標準出力に、説明を標準エラーに出す', async () => {
    createVariantProject(LOGO);
    const log = vi.spyOn(console, 'log').mockImplementation(() => undefined);
    const error = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    expect(await main(['resolve', 'forms/a.json'])).toBe(0);
    expect(log).toHaveBeenCalledTimes(1);
    const definition = JSON.parse(String(log.mock.calls[0]![0]));
    expect(definition).toMatchObject({ id: 'a', title: 'A社向け' });
    expect(definition.body.children[0].children[0]).toMatchObject({
      ...{ id: 'issuer_logo', src: 'b.png' },
    });
    expect(validateDefinition(definition).issues).toEqual([]);
    expect(error.mock.calls.map(([line]) => line)).toEqual([
      '共通部品　issuer：company 第2版（company.json）',
      '上書き　issuer_logo の src：a.png → b.png',
      '上書き　issuer_logo の alt：指定なし → B',
    ]);
  });

  it('--out でファイルに書き出し、--json では変えた属性も返す', async () => {
    const directory = createVariantProject(LOGO);
    const { exitCode, json } = await runCli('resolve', 'forms/a.json', '--out', 'out/a.json');
    expect(exitCode).toBe(0);
    const written: unknown = JSON.parse(readFileSync(join(directory, 'out/a.json'), 'utf8'));
    expect(written).toEqual(json['definition']);
    expect(json['parts']).toMatchObject([{ id: 'issuer', partId: 'company' }]);
    expect(json['overrides']).toMatchObject([{ attribute: 'src' }, { attribute: 'alt' }]);
  });

  it('誤りのある帳票定義は、書き出さずに 1 にする', async () => {
    const directory = createVariantProject({ logo: { src: 'b.png' } });
    const result = await runCli('resolve', 'forms/a.json', '--out', 'out/a.json');
    expect(result.exitCode).toBe(1);
    expect(result.json['issues']).toMatchObject([{ code: 'reference.unknown_component' }]);
    expect(result.messages).toContain('/overrides/logo');
    expect(existsSync(join(directory, 'out/a.json'))).toBe(false);
  });

  it('元の帳票定義への上書きと、ファイルの指定がないときは 2 にする', async () => {
    const directory = createVariantProject(LOGO);
    const before = readFileSync(join(directory, 'forms/a.json'), 'utf8');
    const same = await runCli('resolve', 'forms/a.json', '--out', './forms/../forms/a.json');
    expect(same.exitCode).toBe(2);
    expect(readFileSync(join(directory, 'forms/a.json'), 'utf8')).toBe(before);
    expect((await runCli('resolve')).exitCode).toBe(2);
  });
});
