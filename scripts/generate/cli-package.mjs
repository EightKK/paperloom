// CLI の配布物（npm のパッケージの tgz）を作る。Java のライブラリを Maven でビルドし、実行に必要な JAR だけを
// packages/cli/dist/java に入れてから、output/cli に書き出す。
//
// JAR は1つにまとめず、配布元のまま並べる。まとめると、それぞれに入っているライセンスの文が重なって失われるため。
//
// 使い方：npm run pack:cli（CLI のビルドも行う。前もって必要なもの：Java 21 と Maven）
import { spawnSync } from 'node:child_process';
import { cp, mkdir, readdir, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { sha256Of } from '../../packages/cli/src/lib/baselines.mjs';
import { commandFailureOf } from '../../packages/cli/src/lib/command-failure.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const JAVA_LIBRARY = join(ROOT, 'packages/pdfbox');
const JAVA_OUTPUT = join(ROOT, 'packages/cli/dist/java');
const OUTPUT = join(ROOT, 'output/cli');
/** パスを書かず、1つの文字列にする理由は scripts/lib/java-library.mjs の MAVEN_COMMAND と同じ。 */
const MAVEN_COMMAND =
  'mvn -q -B -DskipTests package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/runtime-libraries';

/**
 * @param {string} command シェルで動かすコマンド
 * @param {string} cwd 作業フォルダ
 */
function run(command, cwd) {
  const failure = commandFailureOf(spawnSync(command, { cwd, shell: true, encoding: 'utf8' }));
  if (failure !== undefined) throw new Error(`${command} が失敗しました：${failure.reason}`);
}

/** @param {string} file package.json */
async function versionOf(file) {
  return JSON.parse(await readFile(file, 'utf8')).version;
}

async function copyJars() {
  const libraries = join(JAVA_LIBRARY, 'target/runtime-libraries');
  // 依存の版を上げたときに、前の版の JAR が残って一緒に入らないようにする。
  await rm(libraries, { recursive: true, force: true });
  run(MAVEN_COMMAND, JAVA_LIBRARY);
  const pom = await readFile(join(JAVA_LIBRARY, 'pom.xml'), 'utf8');
  const version = /<version>([^<]+)<\/version>/.exec(pom)?.[1] ?? '';
  const cliVersion = await versionOf(join(ROOT, 'packages/cli/package.json'));
  if (version !== cliVersion) {
    throw new Error(`CLI（${cliVersion}）と Java のライブラリ（${version}）の版をそろえてください`);
  }
  const own = `paperloom-pdfbox-${version}.jar`;
  const names = (await readdir(libraries)).filter((name) => name.endsWith('.jar')).sort();
  await rm(JAVA_OUTPUT, { recursive: true, force: true });
  await mkdir(JAVA_OUTPUT, { recursive: true });
  await cp(join(JAVA_LIBRARY, 'target', own), join(JAVA_OUTPUT, own));
  for (const name of names) await cp(join(libraries, name), join(JAVA_OUTPUT, name));
  const files = await Promise.all(
    [own, ...names].map(async (name) => [name, sha256Of(await readFile(join(JAVA_OUTPUT, name)))]),
  );
  const manifest = { version, files: Object.fromEntries(files) };
  await writeFile(join(JAVA_OUTPUT, 'manifest.json'), `${JSON.stringify(manifest, null, 2)}\n`);
}

await copyJars();
await rm(OUTPUT, { recursive: true, force: true });
await mkdir(OUTPUT, { recursive: true });
run('npm pack -w @paperloom/cli --pack-destination output/cli --ignore-scripts', ROOT);
for (const name of await readdir(OUTPUT)) console.log(`${join(OUTPUT, name)} を作りました`);
