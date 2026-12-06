// PDF のページを画像にして、2つの PDF の見た目の違いを数える。poppler の pdftoppm を使う。
import { spawnSync } from 'node:child_process';
import { mkdtemp, readdir, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

/**
 * @typedef {object} GrayImage 濃さ（0〜255）の画像
 * @property {number} width 幅（画素）
 * @property {number} height 高さ（画素）
 * @property {Uint8Array} pixels 左上から行ごとに並べた濃さ。width × height 個
 */

/** 違いとみなす濃さの差（0〜255）。文字の輪郭のわずかなずれは数えない。 */
const DIFFERENCE = 64;

/**
 * PGM（P5）の頭書き。種類・幅・高さ・濃さの最大値を空白か注釈（# から行末まで）で区切り、空白1文字の後に画素が続く。
 */
const PGM_HEADER = /^P5(?:\s|#[^\n]*\n)+(\d+)(?:\s|#[^\n]*\n)+(\d+)(?:\s|#[^\n]*\n)+(\d+)\s/;
/** 頭書きを探す長さ（バイト）。pdftoppm の頭書きは注釈がなく、20 バイトほど。 */
const PGM_HEADER_MAX_BYTES = 1024;
/** 1画素を1バイトで書く PGM の、濃さの最大値の上限。pdftoppm -gray は 255 で書く。 */
const MAX_BYTE_VALUE = 255;

/**
 * PDF のページ数（pdfinfo で数える。圧縮されたオブジェクトの中のページも数えられる）。
 *
 * @param {string} pdfFile PDF のファイル
 * @returns {number} ページ数
 * @throws {Error} pdfinfo で読めないとき
 */
export function pdfPageCount(pdfFile) {
  const result = spawnSync('pdfinfo', [pdfFile], { encoding: 'utf8' });
  const match = /^Pages:\s+(\d+)/m.exec(result.stdout ?? '');
  if (match === null) throw new Error(`pdfinfo で ${pdfFile} のページ数を読めません`);
  return Number(match[1]);
}

/**
 * pdftoppm があるか。
 *
 * @returns {boolean} 起動できれば true
 */
export function hasPdftoppm() {
  const result = spawnSync('pdftoppm', ['-v']);
  return result.error === undefined;
}

/**
 * PGM（P5）を読む。形が違うときや途中で切れているときは、例外にする。
 * 以前は頭書きが途中で切れていると読み終わらず、画素が足りないと足りない分を同じ画素として数えていた。
 *
 * @param {Buffer} buffer PGM のファイルの中身
 * @returns {GrayImage} 画像
 * @throws {Error} P5 でない・頭書きか画素が途中で切れている・1画素が1バイトでないとき
 * @example parsePgm(Buffer.from('P5\n2 1\n255\n\x10\x20', 'latin1')) // { width: 2, height: 1, pixels: [16, 32] }
 */
export function parsePgm(buffer) {
  const header = PGM_HEADER.exec(buffer.toString('latin1', 0, PGM_HEADER_MAX_BYTES));
  if (header === null) throw new Error('PGM（P5）の頭書きを読めません');
  const width = Number(header[1]);
  const height = Number(header[2]);
  if (Number(header[3]) > MAX_BYTE_VALUE) {
    throw new Error(`1画素が1バイトでない PGM は読めません（濃さの最大値 ${header[3]}）`);
  }
  const start = header[0].length;
  const pixels = buffer.subarray(start, start + width * height);
  if (pixels.length !== width * height) {
    throw new Error(`PGM の画素が足りません（${width}×${height} のうち ${pixels.length}）`);
  }
  return { width, height, pixels };
}

/** ぼかす半径（画素）。文字の形やバーコードの細い線の、描き方の小さな違いを数えないため。 */
const BLUR_RADIUS = 2;

/**
 * (x, y) の周りの画素の平均。
 *
 * @param {GrayImage} image 画像
 * @param {number} x 横の位置
 * @param {number} y 縦の位置
 * @returns {number} 平均の濃さ
 */
function averageAround({ width, height, pixels }, x, y) {
  let sum = 0;
  let count = 0;
  for (
    let ny = Math.max(0, y - BLUR_RADIUS);
    ny <= Math.min(height - 1, y + BLUR_RADIUS);
    ny += 1
  ) {
    for (
      let nx = Math.max(0, x - BLUR_RADIUS);
      nx <= Math.min(width - 1, x + BLUR_RADIUS);
      nx += 1
    ) {
      sum += pixels[ny * width + nx] ?? 0;
      count += 1;
    }
  }
  return sum / count;
}

/**
 * 周りの画素の平均でぼかす。
 *
 * @param {GrayImage} image 画像
 * @returns {GrayImage} ぼかした画像
 */
function blur(image) {
  const { width, height } = image;
  const out = new Uint8Array(width * height);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      out[y * width + x] = averageAround(image, x, y);
    }
  }
  return { width, height, pixels: out };
}

/**
 * PDF のページを、ぼかした画像にする。
 *
 * @param {string} pdfFile PDF のファイル
 * @param {string} directory 画像を書き出すフォルダ
 * @param {string} prefix 画像のファイル名の先頭
 * @param {number} dpi 解像度
 * @returns {Promise<GrayImage[]>} ページごとの画像
 */
async function rasterize(pdfFile, directory, prefix, dpi) {
  const result = spawnSync('pdftoppm', [
    '-r',
    String(dpi),
    '-gray',
    pdfFile,
    join(directory, prefix),
  ]);
  if (result.status !== 0) throw new Error(`pdftoppm で ${pdfFile} を画像にできません`);
  const files = (await readdir(directory)).filter((name) => name.startsWith(`${prefix}-`)).sort();
  return Promise.all(
    files.map(async (name) => blur(parsePgm(await readFile(join(directory, name))))),
  );
}

/**
 * 2つの画像の、違う画素の割合（%）。
 *
 * @param {GrayImage} a 画像
 * @param {GrayImage} b 画像
 * @returns {number} 違う画素の割合（%）。大きさが違えば 100
 */
function differencePercent(a, b) {
  if (a.width !== b.width || a.height !== b.height) return 100;
  let differing = 0;
  // 大きさが同じなら、画素の数も同じ（parsePgm が確かめている）。
  for (const [index, value] of a.pixels.entries()) {
    if (Math.abs(value - (b.pixels[index] ?? 0)) > DIFFERENCE) differing += 1;
  }
  return (differing / a.pixels.length) * 100;
}

/**
 * 2つの PDF をページごとに比べ、違う画素の割合（%）を返す。大きさの違うページは 100%。
 * ページ数が違うときは、少ないほうのページ数まで比べる。
 *
 * @param {string} pdfA PDF のファイル
 * @param {string} pdfB PDF のファイル
 * @param {number} [dpi] 比べる解像度
 * @returns {Promise<number[]>} ページごとの違う画素の割合（%）
 */
export async function comparePdfPages(pdfA, pdfB, dpi = 50) {
  const directory = await mkdtemp(join(tmpdir(), 'paperloom-diff-'));
  try {
    const [pagesA, pagesB] = await Promise.all([
      rasterize(pdfA, directory, 'a', dpi),
      rasterize(pdfB, directory, 'b', dpi),
    ]);
    return pagesA.flatMap((a, index) => {
      const b = pagesB[index];
      return b === undefined ? [] : [differencePercent(a, b)];
    });
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}
