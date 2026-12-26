// 帳票定義の変更前と変更後を、同じ印字データで Java（packages/pdfbox）で PDF にして、違うところをすべて出す。
// 頼まれたところ以外が変わっていないかを確かめるのに使う。同じ環境・同じ描き方なので、許容値を持たず、
// 1画素でも違えば知らせる。
//
// 使い方：npm run compare-definitions -- <変更前.json> <変更後.json> <印字データ.json> [オプション]
//   --data-after <ファイル> 変更後に使う印字データ。項目を足した変更で、変更前の定義に渡せないデータがいるとき
//   --assets <フォルダ>     画像の相対パスの起点。既定は、変更後の帳票定義から上にたどって最初に catalog.json がある
//                          フォルダ（なければ帳票定義のフォルダ）
//   --fonts <フォルダ>      書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --dpi <数>             比べる解像度（既定 150）。細かい文字やバーコードは 300 にする
//   --out <フォルダ>        出力先（既定：output/compare-definitions）。帳票と版ごとのフォルダに、両方の PDF、結果
//                          （result.json）、違うところを赤くした画像と前後の切り抜きを出す
// ファイルとフォルダの相対パスは、コマンドを打った場所から読む。
// 前もって必要なもの：Java 21 と Maven、書体、poppler の pdftoppm と pdfinfo（Chrome とビルドは要らない）
// 終了コード：違いがなければ 0。違いがある・描けない・必要なものがないときは 1。引数の誤りは 2
import { mkdir, readFile, rm, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  numberOption,
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { findCatalogDirectory } from '../../packages/cli/src/lib/catalog-directory.mjs';
import { compareExactly } from '../lib/exact-compare.mjs';
import { buildJavaLibrary, fontDirectoryOf } from '../lib/java-library.mjs';
import { renderInJava, requireFonts } from '../../packages/cli/src/lib/java-renderer.mjs';
import { outputDirectoryOf } from '../../packages/cli/src/lib/output-directory.mjs';
import { hasPdftoppm } from '../../packages/cli/src/lib/page-diff.mjs';

const DEFAULT_OUTPUT = fileURLToPath(new URL('../../output/compare-definitions/', import.meta.url));
const DEFAULT_DPI = 150;
/** 解像度の範囲。低いと細い線が消え、高いと1ページの画像が数百 MB になる。 */
const DPI_RANGE = { integer: true, min: 72, max: 600 };
/** 画面に出す場所の数の、1ページごとの上限。result.json には全部を残す。 */
const MAX_SHOWN_AREAS = 5;
const USAGE =
  '使い方：npm run compare-definitions -- <変更前.json> <変更後.json> <印字データ.json> [--data-after <ファイル>] [--assets <フォルダ>] [--fonts <フォルダ>] [--dpi <数>] [--out <フォルダ>]';

/**
 * @typedef {object} Options 読んだ引数。パスはすべて絶対パス
 * @property {string} before 変更前の帳票定義
 * @property {string} after 変更後の帳票定義
 * @property {string} data 変更前の印字データ
 * @property {string} dataAfter 変更後の印字データ
 * @property {string} assets 画像の相対パスの起点
 * @property {string} fonts 書体のフォルダ
 * @property {number} dpi 比べる解像度
 * @property {string} out 出力先
 */

/** @typedef {import('../lib/exact-compare.mjs').PageDifference} PageDifference */

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Options} 読んだ引数
 * @throws {UsageError} 知らないオプション・足りないか多すぎるファイル・範囲の外の解像度のとき
 */
function parseArguments(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    {
      'data-after': { type: 'string' },
      assets: { type: 'string' },
      fonts: { type: 'string' },
      dpi: { type: 'string' },
      out: { type: 'string' },
    },
    3,
  );
  const [before, after, data] = positionals.map((path) => resolveArgumentPath(path));
  if (before === undefined || after === undefined || data === undefined) {
    throw new UsageError('変更前と変更後の帳票定義、印字データのファイルを指定してください');
  }
  const directory = dirname(after);
  const { assets, out } = values;
  const dataAfter = values['data-after'];
  return {
    before,
    after,
    data,
    dataAfter: dataAfter === undefined ? data : resolveArgumentPath(dataAfter),
    assets:
      assets === undefined
        ? (findCatalogDirectory(directory) ?? directory)
        : resolveArgumentPath(assets),
    fonts: fontDirectoryOf(values.fonts),
    dpi: numberOption(values.dpi, '--dpi', DPI_RANGE) ?? DEFAULT_DPI,
    out: out === undefined ? DEFAULT_OUTPUT : resolveArgumentPath(out),
  };
}

/**
 * @param {PageDifference} difference 違うページ
 * @returns {string[]} 画面に出す行
 */
function describe({ page, kind, before, after, areas = [] }) {
  const size = (/** @type {typeof before} */ value) => `${value?.widthMm}×${value?.heightMm}mm`;
  switch (kind) {
    case 'pageAdded':
      return [`${page} ページ目：変更後だけにあります`];
    case 'pageRemoved':
      return [`${page} ページ目：変更後にはありません`];
    case 'pageSize':
      return [
        `${page} ページ目：用紙の大きさが ${size(before)} から ${size(after)} に変わりました`,
      ];
    case 'image':
      return [`${page} ページ目：見た目の違うところ ${areas.length} か所`, ...describeAreas(areas)];
  }
}

/**
 * @param {readonly import('../../packages/cli/src/lib/diff-areas.mjs').AreaMm[]} areas 見た目の違うところ
 * @returns {string[]} 画面に出す行
 */
function describeAreas(areas) {
  const lines = areas
    .slice(0, MAX_SHOWN_AREAS)
    .map(
      ({ xMm, yMm, widthMm, heightMm }) =>
        `  左から ${xMm}mm・上から ${yMm}mm、幅 ${widthMm}mm・高さ ${heightMm}mm`,
    );
  const rest = areas.length - lines.length;
  return rest > 0 ? [...lines, `  ほか ${rest} か所（result.json）`] : lines;
}

/**
 * 変更前と変更後を描いて比べ、結果と画像を書き出す。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<number>} 終了コード。違いがなければ 0、あれば 1
 */
async function compare(options) {
  /** @type {unknown} */
  const definition = JSON.parse(await readFile(options.after, 'utf8'));
  await requireFonts(options.fonts);
  if (!hasPdftoppm()) throw new Error('pdftoppm（poppler）が見つかりません');
  const classpath = await buildJavaLibrary();
  // 前に比べたときの画像が残ると、今の違いと取り違えるので、空にしてから書き出す。
  const directory = outputDirectoryOf(options.out, definition);
  await rm(directory, { recursive: true, force: true });
  await mkdir(directory, { recursive: true });
  const beforePdf = join(directory, 'before.pdf');
  const afterPdf = join(directory, 'after.pdf');
  const { fonts, assets, dpi } = options;
  const common = { fonts, assets };
  renderInJava(classpath, {
    definition: options.before,
    data: options.data,
    file: beforePdf,
    ...common,
  });
  renderInJava(classpath, {
    definition: options.after,
    data: options.dataAfter,
    file: afterPdf,
    ...common,
  });
  const differences = await compareExactly(beforePdf, afterPdf, dpi, (name, png) =>
    writeFile(join(directory, name), png),
  );
  const result = { conditions: { renderer: 'java', dpi, tolerance: 0 }, differences };
  await writeFile(join(directory, 'result.json'), `${JSON.stringify(result, null, 2)}\n`);
  const lines = differences.length === 0 ? ['違いはありません'] : differences.flatMap(describe);
  console.log([...lines, `出力先：${directory}`].join('\n'));
  return differences.length === 0 ? 0 : 1;
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  // 描けない・必要なものがないときは、直し方を説明に書いた想定した失敗なので、場所ではなく説明だけを出す。
  return compare(options).catch((/** @type {unknown} */ error) => {
    console.error(error instanceof Error ? error.message : error);
    return 1;
  });
});
