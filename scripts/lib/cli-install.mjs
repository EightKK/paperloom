// 配布する CLI（output/cli の tgz）を、空のプロジェクトにインストールする。
// cli-package-test と skill-task が、業務アプリのリポジトリと同じ状態を作るのに使う。
import { spawnSync } from 'node:child_process';
import { readdir, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PACKAGES = fileURLToPath(new URL('../../output/cli/', import.meta.url));

/** @returns {Promise<string>} 配布物の tgz */
async function packageFile() {
  const names = await readdir(PACKAGES).catch(() => []);
  const name = names.find((item) => item.endsWith('.tgz'));
  if (name === undefined)
    throw new Error('配布物がありません。先に npm run pack:cli を実行してください');
  return join(PACKAGES, name);
}

/**
 * package.json を作り、CLI をインストールする。CLI は npm run paperloom -- <コマンド> で動かせるようにする。
 *
 * @param {string} directory プロジェクトのフォルダ
 * @param {string} name package.json の name
 * @throws {Error} 配布物がないか、インストールできないとき
 * @example await installCli('/tmp/project', 'cli-package-test')
 */
export async function installCli(directory, name) {
  const file = await packageFile();
  const manifest = { name, private: true, scripts: { paperloom: 'paperloom' } };
  await writeFile(join(directory, 'package.json'), `${JSON.stringify(manifest, null, 2)}\n`);
  // npm audit は、インストールしたパッケージの名前を npm のサーバに送る。確認のたびに送る必要はないので止める。
  const command = ['npm install --save-dev --no-audit --no-fund', `"${file}"`].join(' ');
  const installed = spawnSync(command, { cwd: directory, shell: true, encoding: 'utf8' });
  if (installed.status !== 0) throw new Error(`npm install が失敗しました：${installed.stderr}`);
}
