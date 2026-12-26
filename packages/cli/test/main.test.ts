import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it, vi } from 'vitest';
import { main } from '../src/main.mjs';
import { createProject, runCli, writeJson } from './project.js';

/** 終了コードと JSON は、利用側の CI が合否の判定に使う（ADR 0013）。 */
describe('CLI の終了コードと出力', () => {
  it('合格なら 0 にし、標準出力には JSON だけを出す', async () => {
    createProject();
    const { exitCode, json } = await runCli('validate');
    expect(exitCode).toBe(0);
    expect(json).toMatchObject({
      ...{ reportVersion: 1, command: 'validate', ok: true, exitCode: 0 },
      tool: { name: '@paperloom/cli' },
    });
    expect(json['files'][0].file).toBe('forms/catalog.json');
  });

  it('帳票か印字データの誤りは 1 にする', async () => {
    const directory = createProject();
    writeJson(directory, 'forms/batch.json', [{}]);
    const { exitCode, json } = await runCli('validate');
    expect(exitCode).toBe(1);
    expect(json['ok']).toBe(false);
  });

  it.each([
    ['ないファイル', ['validate', 'none.json']],
    ['知らないオプション', ['validate', '--unknown']],
    ['--lint のない点検の基準', ['validate', '--dpi', '203']],
    ['対象のない --only', ['verify', '--only', 'nothing']],
    ['設定にない期待値ファイル', ['test']],
    ['ない設定ファイル', ['verify', '--config', 'none.json']],
    ['承認する対象のない approve', ['approve']],
    ['設定にない承認先', ['approve', '--all']],
    ['片方だけのフォルダ', ['diff', '--baseline', 'forms']],
    ['描画結果のないフォルダ', ['diff', '--baseline', 'forms', '--candidate', 'forms']],
    ['印字データのない render', ['render', 'forms/item-label-v2.json']],
    ['対象のない sample-test', ['sample-test', '--only', 'nothing']],
    ['数でない --seed', ['sample-test', '--seed', 'abc']],
    ['ないフォルダの preview', ['preview', 'none']],
  ])('引数か設定の誤り（%s）は 2 にする', async (_title, args) => {
    createProject();
    const { exitCode, json } = await runCli(...args);
    expect(exitCode).toBe(2);
    expect(json['error']).not.toBe('');
  });

  it('期待値ファイルが1つもなければ、合格にせず 2 にする', async () => {
    createProject({ tests: 'forms' });
    expect((await runCli('test')).exitCode).toBe(2);
  });

  it('知らないコマンドは 2 にする', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    expect(await main(['unknown'])).toBe(2);
  });
});

describe('必要なものが足りないとき', () => {
  it('verify は、検証の結果を残し、描画から後を実行していないものとして 3 にする', async () => {
    const directory = createProject({ renderers: ['browser'], output: 'result' });
    vi.stubEnv('CHROME_PATH', join(directory, 'no-chrome'));
    const { exitCode, json, messages } = await runCli('verify');
    expect(exitCode).toBe(3);
    expect(json['steps'].map(({ step, status }: any) => [step, status])).toEqual([
      ['validate', 'passed'],
      ['render', 'notRun'],
      ['test', 'notRun'],
      ['diff', 'notRun'],
    ]);
    expect(json['environment'].missing.map(({ name }: any) => name)).toContain('Chrome・Edge');
    expect(messages).toContain('CHROME_PATH');
    const saved = JSON.parse(readFileSync(join(directory, 'result/result.json'), 'utf8'));
    expect(saved.exitCode).toBe(3);
  });

  it('doctor は、足りないものと対処を知らせて 3 にする', async () => {
    const directory = createProject();
    vi.stubEnv('CHROME_PATH', join(directory, 'no-chrome'));
    const { exitCode, json } = await runCli('doctor', '--fonts', 'no-fonts');
    expect(exitCode).toBe(3);
    const missing = json['checks'].filter(({ ok }: any) => !ok);
    expect(missing.map(({ name }: any) => name)).toContain('書体（TTF）');
    expect(missing.every(({ remedy }: any) => remedy !== undefined)).toBe(true);
  });

  it('帳票定義を直接描くときも、設定ファイルの fonts・renderers を使う', async () => {
    const files = ['forms/item-label-v2.json', 'forms/batch.json'];
    // どちらも、描き始める前の確認で止める。
    vi.stubEnv('CHROME_PATH', '/none/chrome');
    vi.stubEnv('PAPERLOOM_FONTS', '');
    const directory = createProject({ fonts: 'shared/fonts' });
    const both = await runCli('render', ...files);
    expect(both.exitCode).toBe(3);
    expect(JSON.stringify(both.json['checks'])).toContain(
      JSON.stringify(join(directory, 'shared/fonts')).slice(1, -1),
    );
    createProject({ renderers: ['browser'] });
    const browser = await runCli('render', ...files);
    const names = browser.json['checks'].map(({ name }: { name: string }) => name);
    expect(names).not.toContain('Java');
  });
});
