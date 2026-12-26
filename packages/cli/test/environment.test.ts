import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { checkJavaLibrary } from '../src/environment.mjs';
import { sha256Of } from '../src/lib/baselines.mjs';

/** 同梱した JAR の検査。版の違う JAR や壊れた JAR で描くと、その影響が帳票の問題に見える。 */
describe('checkJavaLibrary', () => {
  let directory: string;

  beforeEach(() => {
    directory = mkdtempSync(join(tmpdir(), 'paperloom-java-'));
    writeFileSync(join(directory, 'a.jar'), 'jar');
    const manifest = { version: '1.0.0', files: { 'a.jar': sha256Of('jar') } };
    writeFileSync(join(directory, 'manifest.json'), JSON.stringify(manifest));
  });
  afterEach(() => rmSync(directory, { recursive: true, force: true }));

  it('版と中身が合っていれば合格にする', async () => {
    expect(await checkJavaLibrary(directory, '1.0.0')).toMatchObject({ ok: true, detail: '1.0.0' });
  });

  it('CLI と版が違えば知らせる', async () => {
    const check = await checkJavaLibrary(directory, '1.1.0');
    expect(check).toMatchObject({ ok: false });
    expect(check.detail).toContain('CLI は 1.1.0、JAR は 1.0.0');
  });

  it('壊れた JAR・足りない JAR・JAR のフォルダがないことを知らせる', async () => {
    writeFileSync(join(directory, 'a.jar'), 'broken');
    expect((await checkJavaLibrary(directory, '1.0.0')).detail).toContain('壊れています');
    rmSync(join(directory, 'a.jar'));
    expect((await checkJavaLibrary(directory, '1.0.0')).detail).toContain('a.jar がありません');
    expect((await checkJavaLibrary(join(directory, 'none'), '1.0.0')).ok).toBe(false);
  });
});
