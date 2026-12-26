import { describe, expect, it } from 'vitest';
import { loadSettings } from '../src/config.mjs';
import { loadSampleForms } from '../src/sample-tests.mjs';
import { createProject, writeJson } from './project.js';

describe('試験データで検査する帳票の版', () => {
  async function namesOf(...only: string[]) {
    const directory = createProject();
    const versionOf = (version: number) => ({ version, file: `v${version}.json` });
    writeJson(directory, 'forms/catalog.json', {
      forms: [
        { id: 'a', title: 'A', publishedVersion: 1, versions: [versionOf(2), versionOf(1)] },
        { id: 'b', title: 'B', publishedVersion: 1, versions: [versionOf(1)] },
      ],
    });
    return (await loadSampleForms(await loadSettings({}), only)).map(({ name }) => name);
  }

  it('指定しなければ、帳票ごとに最も新しい版にする', async () => {
    expect(await namesOf()).toEqual(['a-v2', 'b-v1']);
  });

  it('id を指定すると最も新しい版、版まで指定するとその版にする', async () => {
    expect(await namesOf('a')).toEqual(['a-v2']);
    expect(await namesOf('a-v1', 'b')).toEqual(['a-v1', 'b-v1']);
  });
});
