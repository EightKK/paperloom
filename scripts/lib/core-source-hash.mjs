// core のソースと検証に使うライブラリの版から、ハッシュを作る。
// SKILL に同梱した検証スクリプトが、今の core から作られたものかを確かめるために使う。
// OS によらず同じ値になるよう、パスは「/」区切りで並べ、改行は LF にそろえてから計算する。
import { createHash } from 'node:crypto';
import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));

/**
 * core のソースと、core が依存するライブラリの版のハッシュ（16文字）。
 *
 * @param {string} [root] リポジトリのフォルダ（テストで別のフォルダを渡す）
 * @returns {Promise<string>} ハッシュ
 */
export async function coreSourceHash(root = ROOT) {
  const coreSource = join(root, 'packages/core/src');
  const files = (await readdir(coreSource, { recursive: true }))
    .map((file) => file.replaceAll('\\', '/'))
    .filter((file) => file.endsWith('.ts'))
    .sort();
  const hash = createHash('sha256');
  for (const file of files) {
    hash.update(`packages/core/src/${file}`);
    hash.update((await readFile(join(coreSource, file), 'utf8')).replaceAll('\r\n', '\n'));
  }
  // 検証スクリプト（scripts/generate/skill-validator.mjs）は、core が使うライブラリ（zod・bwip-js）も1つのファイルに
  // まとめる。版が変わると検証の結果も変わりうるので、core の依存ライブラリの版をすべて含める。
  // 依存を足したときもここを直さずに済むよう、core の package.json から名前を読む。
  const corePackage = JSON.parse(await readFile(join(root, 'packages/core/package.json'), 'utf8'));
  for (const name of Object.keys(corePackage.dependencies ?? {}).sort()) {
    hash.update(`${name}@${await installedVersion(root, name)}`);
  }
  return hash.digest('hex').slice(0, 16);
}

/**
 * 入っているライブラリの版。npm は、版の違う依存を packages/core/node_modules に置くので、そちらを先に見る。
 * package.json の exports で package.json を公開していないライブラリ（bwip-js）もあるので、require.resolve は使わない。
 *
 * @param {string} root リポジトリのフォルダ
 * @param {string} name ライブラリの名前
 * @returns {Promise<string>} 版
 * @throws {Error} 入っていないとき
 */
async function installedVersion(root, name) {
  for (const directory of ['packages/core/node_modules', 'node_modules']) {
    const text = await readFile(join(root, directory, name, 'package.json'), 'utf8').catch(
      () => undefined,
    );
    if (text !== undefined) return JSON.parse(text).version;
  }
  throw new Error(`${name} が入っていません。npm install を実行してください`);
}
