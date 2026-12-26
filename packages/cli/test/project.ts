import { cpSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, vi } from 'vitest';
import { main } from '../src/main.mjs';

/** 作例の現品票。帳票定義だけを読むテストに使う。 */
const SAMPLES = new URL('../../../samples/', import.meta.url);
const directories: string[] = [];

afterEach(() => {
  for (const directory of directories.splice(0))
    rmSync(directory, { recursive: true, force: true });
  vi.unstubAllEnvs();
  vi.restoreAllMocks();
});

/** 帳票の一覧と設定だけがある、利用側のプロジェクトを作る。コマンドは、ここで打ったものとして動かす。 */
export function createProject(config: Record<string, unknown> = {}): string {
  const directory = mkdtempSync(join(tmpdir(), 'paperloom-cli-test-'));
  directories.push(directory);
  mkdirSync(join(directory, 'forms'));
  for (const [from, to] of [
    ['definitions/item-label-v2.json', 'forms/item-label-v2.json'],
    ['data/item-label-batch.json', 'forms/batch.json'],
  ] as const) {
    cpSync(new URL(from, SAMPLES), join(directory, to));
  }
  const versions = [{ version: 2, file: 'item-label-v2.json' }];
  const datasets = [{ id: 'batch', name: '3枚', file: 'batch.json' }];
  writeJson(directory, 'forms/catalog.json', {
    forms: [{ id: 'itemLabel', title: '現品票', publishedVersion: 2, versions, datasets }],
  });
  writeJson(directory, 'paperloom.config.json', { catalog: 'forms/catalog.json', ...config });
  vi.stubEnv('INIT_CWD', directory);
  return directory;
}

export function writeJson(directory: string, path: string, value: unknown): void {
  writeFileSync(join(directory, path), JSON.stringify(value));
}

/** --json を付けて CLI を動かし、終了コードと、標準出力に出た JSON を返す。 */
export async function runCli(...args: string[]) {
  const stdout = vi.spyOn(console, 'log').mockImplementation(() => undefined);
  const stderr = vi.spyOn(console, 'error').mockImplementation(() => undefined);
  stdout.mockClear();
  stderr.mockClear();
  const exitCode = await main([...args, '--json']);
  const text = stdout.mock.calls.map(([line]) => String(line)).join('\n');
  return {
    exitCode,
    json: JSON.parse(text) as Record<string, any>,
    messages: stderr.mock.calls.map(([line]) => String(line)).join('\n'),
  };
}
