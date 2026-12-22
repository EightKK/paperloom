// 1つのファイルにまとめた（バンドルした）他のライブラリの著作権表示と許諾の文を、JavaScript の注釈として作る。
// SKILL に同梱する検証スクリプト（scripts/generate/skill-validator.mjs）は zod・bwip-js を含めて配る。MIT などの
// ライセンスは、複製に著作権表示と許諾の文を含めることを条件にしているが、minify すると元のファイルの注釈は消える。
// bwip-js は BWIPP と stb_truetype を移植しており、それらの著作権表示は LICENSE ではなくソースの注釈にしかないので、
// パッケージの LICENSE に加えて、まとめたファイルの中の「Copyright」を含む注釈も写す。
import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';

const LICENSE_FILE = /^(licen[cs]e|copying|notice)(\.md|\.txt)?$/i;
// 最後の node_modules の後ろがパッケージ（@scope/name も）。npm は版の違う依存を入れ子の node_modules に置く。
const PACKAGE_DIRECTORY = /^(.*[\\/]node_modules[\\/](?:@[^\\/]+[\\/])?[^\\/]+)[\\/]/;
// JavaScript では U+2028・U+2029 も行の終わりなので、注釈の行を分けるときに含める（含めないと // の後ろがコードになる）。
const LINE_BREAK = /\r\n|[\n\r\p{Zl}\p{Zp}]/u;
const HEADER = [
  '// ---------------------------------------------------------------------------',
  '// Third-party software bundled in this file, with its copyright and license notices:',
  "// each package's license file and the copyright comments of its bundled source files.",
].join('\n');

/**
 * まとめたモジュールのうち node_modules から来たものについて、パッケージごとに LICENSE と著作権表示の注釈を並べる。
 * どの行も // で始まるので、まとめたファイルの末尾に足してもコードの意味を変えない。
 *
 * @param {readonly string[]} moduleIds まとめたモジュールの ID（ビルドの結果のチャンクの moduleIds）
 * @returns {Promise<string>} 注釈（末尾に改行あり）。node_modules から来たモジュールがなければ空文字列
 * @example await thirdPartyNotices(chunk.moduleIds) // '// ---…\n// == zod 4.6.7 (MIT) ==\n// MIT License\n…'
 */
export async function thirdPartyNotices(moduleIds) {
  const packages = bundledPackages(moduleIds);
  if (packages.size === 0) return '';
  const sections = [];
  for (const [directory, files] of [...packages].sort(([a], [b]) => a.localeCompare(b))) {
    sections.push(await packageSection(directory, files));
  }
  return `${[HEADER, ...sections].join('\n//\n')}\n`;
}

/**
 * @param {readonly string[]} moduleIds まとめたモジュールの ID
 * @returns {Map<string, string[]>} パッケージのフォルダと、そこからまとめたファイル
 */
function bundledPackages(moduleIds) {
  const packages = new Map();
  for (const id of moduleIds) {
    // ?commonjs-proxy のような印の付いた ID もあるので、ファイルのパスだけにする
    const file = id.replace(/\?.*$/s, '');
    const directory = PACKAGE_DIRECTORY.exec(file)?.[1];
    if (directory === undefined) continue;
    packages.set(directory, [...(packages.get(directory) ?? []), file]);
  }
  return packages;
}

/**
 * @param {string} directory パッケージのフォルダ
 * @param {readonly string[]} files そこからまとめたファイル
 * @returns {Promise<string>} パッケージの名前・版・ライセンスの見出しと、LICENSE と著作権表示の注釈
 */
async function packageSection(directory, files) {
  const manifest = JSON.parse(await readFile(join(directory, 'package.json'), 'utf8'));
  const notices = [];
  for (const entry of (await readdir(directory)).filter((name) => LICENSE_FILE.test(name)).sort()) {
    notices.push(asLineComments(await readFile(join(directory, entry), 'utf8')));
  }
  for (const file of [...new Set(files)].sort()) {
    const blocks = commentBlocks(await readFile(file, 'utf8'));
    notices.push(...blocks.filter((block) => /copyright/i.test(block)));
  }
  const heading = `// == ${manifest.name} ${manifest.version} (${manifest.license ?? 'license unknown'}) ==`;
  // 同じ表示をファイルごとに書いているライブラリ（bwip-js）があるので、1度だけ書く
  return [heading, ...new Set(notices)].join('\n//\n');
}

/**
 * @param {string} text ライセンスの文
 * @returns {string} 1行ずつ // を付けた注釈
 */
function asLineComments(text) {
  return text
    .trimEnd()
    .split(LINE_BREAK)
    .map((line) => (line.trimEnd() === '' ? '//' : `// ${line.trimEnd()}`))
    .join('\n');
}

/**
 * 行の先頭（空白を除く）から始まる注釈のまとまり（続けて書いた // の行か、/* から *\/ まで）。
 * 空行やコードの行で区切る。文字列の中の // を注釈と取り違えないよう、行の先頭から始まるものだけを見る。
 *
 * @param {string} source JavaScript のソース
 * @returns {string[]} 注釈のまとまり。どの行も // で始まるように、/* の注釈の行には // を付ける
 */
function commentBlocks(source) {
  /** @type {string[][]} */
  const blocks = [[]];
  let isInBlockComment = false;
  for (const line of source.split(LINE_BREAK)) {
    const trimmed = line.trim();
    const current = /** @type {string[]} */ (blocks.at(-1));
    if (isInBlockComment || trimmed.startsWith('/*')) {
      current.push(`// ${trimmed}`);
      isInBlockComment = !trimmed.slice(isInBlockComment ? 0 : 2).includes('*/');
    } else if (trimmed.startsWith('//')) {
      current.push(trimmed);
    } else if (current.length > 0) {
      blocks.push([]);
    }
  }
  // 前後の中身のない // の行は、まとまりの区切りの // と重なるので落とす
  return blocks
    .filter((block) => block.length > 0)
    .map((block) => block.join('\n').replace(/^(\/\/\n)+|(\n\/\/)+$/g, ''));
}
