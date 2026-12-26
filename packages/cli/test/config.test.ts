import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { buildConfigJsonSchema, loadSettings } from '../src/config.mjs';
import { createProject } from './project.js';

describe('loadSettings', () => {
  it('相対パスを、設定ファイルのあるフォルダから読む', async () => {
    const directory = createProject({ tests: 'forms/tests', fonts: 'shared/fonts' });
    const settings = await loadSettings({});
    expect(settings).toMatchObject({
      catalog: join(directory, 'forms/catalog.json'),
      formsDirectory: join(directory, 'forms'),
      tests: join(directory, 'forms/tests'),
      baselines: undefined,
      fonts: join(directory, 'shared/fonts'),
      output: join(directory, 'output/paperloom'),
      renderers: ['browser', 'java'],
    });
  });

  it('引数の fonts と out を、設定より優先する', async () => {
    const directory = createProject({ fonts: 'a', output: 'b' });
    const settings = await loadSettings({ fonts: 'c', out: 'd' });
    expect(settings).toMatchObject({ fonts: join(directory, 'c'), output: join(directory, 'd') });
  });

  it.each([
    [{ renderer: ['browser'] }, 'renderer'],
    [{ renderers: [] }, '/renderers'],
    [{ renderers: ['java', 'java'] }, '同じ名前が2つあります'],
    [{ renderers: ['print'] }, '/renderers/0'],
  ])('書き間違えた設定（%j）を無視しない', async (config, message) => {
    createProject(config);
    await expect(loadSettings({})).rejects.toThrow(message);
  });
});

describe('設定の JSON Schema', () => {
  it('すべての項目に説明がある', () => {
    const { properties } = buildConfigJsonSchema() as {
      properties?: Record<string, { description?: string }>;
    };
    const names = Object.entries(properties ?? {});
    expect(names.length).toBeGreaterThan(0);
    expect(names.filter(([, { description }]) => !description)).toEqual([]);
  });
});
