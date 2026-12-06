import { join, relative, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { outputDirectoryOf } from '../scripts/lib/output-directory.mjs';

/**
 * render-check が結果を書き出す（先に中を空にする）フォルダ。帳票定義を検証する前に決めるので、
 * 形の合わない id・version でも、出力先の外のフォルダを指さないことを確かめる。
 */
const OUT = resolve('output', 'render-check');

function isInside(directory: string): boolean {
  const path = relative(OUT, directory);
  return path !== '' && !path.startsWith('..') && resolve(OUT, path) === directory;
}

describe('render-check の書き出し先', () => {
  it('帳票の id と版ごとのフォルダにする', () => {
    expect(outputDirectoryOf(OUT, { id: 'deliveryNote', version: 2 })).toBe(
      join(OUT, 'deliveryNote-v2'),
    );
  });

  it.each([
    ['../../src', 1, 'form-v1'],
    ['..', 1, 'form-v1'],
    ['/etc', 1, 'form-v1'],
    ['C:\\Windows', 1, 'form-v1'],
    ['a/../../..', 1, 'form-v1'],
    ['label', '/../../../packages', 'label-v0'],
    ['label', '1\\..\\..\\..', 'label-v0'],
  ])(
    '形の合わない id（%s）・version（%s）は名前に使わず、出力先の中の %s にする',
    (id, version, name) => {
      const directory: string = outputDirectoryOf(OUT, { id, version });
      expect(directory).toBe(join(OUT, name));
      expect(isInside(directory)).toBe(true);
    },
  );

  it('id・version がない、または帳票定義がオブジェクトでなければ form-v0 にする', () => {
    for (const definition of [{}, null, [], 'text', 3]) {
      expect(outputDirectoryOf(OUT, definition)).toBe(join(OUT, 'form-v0'));
    }
    expect(outputDirectoryOf(OUT, { id: 'label', version: 1.5 })).toBe(join(OUT, 'label-v0'));
    expect(outputDirectoryOf(OUT, { id: 'label', version: 0 })).toBe(join(OUT, 'label-v0'));
  });
});
