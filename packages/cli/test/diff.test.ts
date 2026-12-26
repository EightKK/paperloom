import { cpSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { createProject, runCli } from './project.js';

const NAME = 'itemLabel-v2-batch';
const APPROVED = fileURLToPath(new URL(`../../../samples/baselines/${NAME}/`, import.meta.url));

/** 承認済みの描画結果と、その写し（今の描画結果）を用意する。 */
function createResults(): string {
  const directory = createProject();
  for (const name of ['approved', 'candidate']) {
    mkdirSync(join(directory, name));
    cpSync(APPROVED, join(directory, name, NAME), { recursive: true });
  }
  return directory;
}

const DIFF = ['diff', '--baseline', 'approved', '--candidate', 'candidate'];

/** 結果の JSON の、1件ごとの結果。 */
const resultsOf = (json: Record<string, any>) => json['steps'][0].results;

describe('diff', () => {
  it('同じ描画結果は合格にする', async () => {
    createResults();
    const { exitCode, json } = await runCli(...DIFF);
    expect(exitCode).toBe(0);
    expect(resultsOf(json)).toMatchObject([
      { name: NAME, status: 'passed', directory: `candidate/${NAME}` },
    ]);
  });

  it('組のフォルダを直接指定できる', async () => {
    createResults();
    const folders = ['--baseline', `approved/${NAME}`, '--candidate', `candidate/${NAME}`];
    expect((await runCli('diff', ...folders)).exitCode).toBe(0);
  });

  it('印字した値の違いを不合格にする', async () => {
    const directory = createResults();
    const file = join(directory, 'candidate', NAME, 'java.trace.json');
    const text = readFileSync(file, 'utf8');
    writeFileSync(file, text.replaceAll('TAG-261204-017', 'TAG-261204-999'));
    const { exitCode, json } = await runCli(...DIFF);
    expect(exitCode).toBe(1);
    expect(resultsOf(json)[0].details.length).toBeGreaterThan(0);
  });

  it('片方にしかない組を、合格にせず知らせる', async () => {
    const directory = createResults();
    cpSync(APPROVED, join(directory, 'approved', 'removed'), { recursive: true });
    cpSync(APPROVED, join(directory, 'candidate', 'added'), { recursive: true });
    const { exitCode, json } = await runCli(...DIFF);
    expect(exitCode).toBe(1);
    expect(resultsOf(json).map(({ name, status }: any) => [name, status])).toEqual([
      ['added', 'failed'],
      [NAME, 'passed'],
      ['removed', 'failed'],
    ]);
  });

  it('使った描画が違えば、記録が一致していても不合格にする', async () => {
    const directory = createResults();
    const file = join(directory, 'candidate', NAME, 'baseline.json');
    const info = JSON.parse(readFileSync(file, 'utf8'));
    info.renderers.traces = ['java'];
    writeFileSync(file, JSON.stringify(info));
    const { exitCode, json } = await runCli(...DIFF);
    expect(exitCode).toBe(1);
    expect(resultsOf(json)[0].details.join('\n')).toContain('使う描画（renderers）');
  });
});
