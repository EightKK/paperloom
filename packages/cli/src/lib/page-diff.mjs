// PDF のページを画像にして、2つの PDF の見た目の違いを数える。poppler の pdftoppm を使う。
import { spawnSync } from 'node:child_process';
import { commandFailureOf } from './command-failure.mjs';
import { findAreas, toAreaMm } from './diff-areas.mjs';
import { blur, differencePercent, isDifferentAt } from './image-diff.mjs';

/** @typedef {import('./image-diff.mjs').GrayImage} GrayImage */
/** @typedef {import('./color-image.mjs').ColorImage} ColorImage */

/**
 * PGM（P5）・PPM（P6）の頭書き。種類・幅・高さ・濃さの最大値を空白か注釈（# から行末まで）で区切り、空白1文字の後に画素が続く。
 */
const HEADER = /^(P[56])(?:\s|#[^\n]*\n)+(\d+)(?:\s|#[^\n]*\n)+(\d+)(?:\s|#[^\n]*\n)+(\d+)\s/;
/** 頭書きを探す長さ（バイト）。pdftoppm の頭書きは注釈がなく、20 バイトほど。 */
const HEADER_MAX_BYTES = 1024;
/** 1色を1バイトで書くときの、濃さの最大値の上限。pdftoppm は 255 で書く。 */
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
  return parsePixels(buffer, 'P5', 'PGM', 1);
}

/**
 * PPM（P6）を読む。誤りの扱いは parsePgm と同じ。
 *
 * @param {Buffer} buffer PPM のファイルの中身
 * @returns {ColorImage} 画像
 * @throws {Error} P6 でない・頭書きか画素が途中で切れている・1色が1バイトでないとき
 * @example parsePpm(Buffer.from('P6\n1 1\n255\n\x10\x20\x30', 'latin1')) // { width: 1, height: 1, pixels: [16, 32, 48] }
 */
export function parsePpm(buffer) {
  return parsePixels(buffer, 'P6', 'PPM', 3);
}

/**
 * @param {Buffer} buffer ファイルの中身
 * @param {string} type 頭書きの種類（P5・P6）
 * @param {string} name 誤りの説明に使う名前
 * @param {number} channels 1画素のバイト数
 * @returns {{ width: number, height: number, pixels: Buffer }} 画像
 */
function parsePixels(buffer, type, name, channels) {
  const header = HEADER.exec(buffer.toString('latin1', 0, HEADER_MAX_BYTES));
  if (header === null || header[1] !== type) {
    throw new Error(`${name}（${type}）の頭書きを読めません`);
  }
  const width = Number(header[2]);
  const height = Number(header[3]);
  if (Number(header[4]) > MAX_BYTE_VALUE) {
    throw new Error(`1画素が1バイトでない ${name} は読めません（濃さの最大値 ${header[4]}）`);
  }
  const start = header[0].length;
  const size = width * height * channels;
  const pixels = buffer.subarray(start, start + size);
  if (pixels.length !== size) {
    throw new Error(
      `${name} の画素が足りません（${width}×${height} のうち ${Math.floor(pixels.length / channels)}）`,
    );
  }
  return { width, height, pixels };
}

/**
 * PDF の1ページを画像にする。pdftoppm は、出力の名前を書かなければ標準出力に書く。
 *
 * @param {string} pdfFile PDF のファイル
 * @param {number} page 何ページ目か（1 から）
 * @param {number} dpi 解像度
 * @param {readonly string[]} options 加えるオプション（-gray など）
 * @returns {Buffer} PGM か PPM
 * @throws {Error} 画像にできないとき
 */
function rasterizePage(pdfFile, page, dpi, options) {
  const range = ['-f', String(page), '-l', String(page)];
  const result = spawnSync('pdftoppm', ['-r', String(dpi), ...range, ...options, pdfFile], {
    // 既定の上限（1MiB）では、A4 の1ページも入らない。
    maxBuffer: Infinity,
  });
  const failure = commandFailureOf(result);
  if (failure !== undefined) {
    throw new Error(
      `pdftoppm で ${pdfFile} の ${page} ページ目を画像にできません：${failure.reason}`,
    );
  }
  return result.stdout;
}

/**
 * PDF の1ページを、灰色の画像にする。
 *
 * @param {string} pdfFile PDF のファイル
 * @param {number} page 何ページ目か（1 から）
 * @param {number} dpi 解像度
 * @returns {ReturnType<typeof parsePgm>} 画像
 * @throws {Error} 画像にできないとき
 * @example renderGrayPage('label.pdf', 1, 600)
 */
export function renderGrayPage(pdfFile, page, dpi) {
  return parsePgm(rasterizePage(pdfFile, page, dpi, ['-gray']));
}

/**
 * PDF の1ページを、色の付いた画像にする。
 *
 * @param {string} pdfFile PDF のファイル
 * @param {number} page 何ページ目か（1 から）
 * @param {number} dpi 解像度
 * @returns {ColorImage} 画像
 * @throws {Error} 画像にできないとき
 * @example renderColorPage('label.pdf', 1, 150)
 */
export function renderColorPage(pdfFile, page, dpi) {
  return parsePpm(rasterizePage(pdfFile, page, dpi, []));
}

/**
 * @typedef {object} PageSize 用紙の大きさ
 * @property {number} widthMm 幅
 * @property {number} heightMm 高さ
 */

const PT_PER_INCH = 72;
const MM_PER_INCH = 25.4;

/**
 * PDF のページごとの用紙の大きさ（pdfinfo で読む）。
 *
 * @param {string} pdfFile PDF のファイル
 * @returns {PageSize[]} ページの順の、用紙の大きさ
 * @throws {Error} pdfinfo で全ページの大きさを読めないとき
 * @example pdfPageSizes('a4.pdf') // [{ widthMm: 210, heightMm: 297 }]
 */
export function pdfPageSizes(pdfFile) {
  const count = pdfPageCount(pdfFile);
  const result = spawnSync('pdfinfo', ['-f', '1', '-l', String(count), pdfFile], {
    encoding: 'utf8',
  });
  const sizes = parsePageSizes(result.stdout ?? '');
  if (sizes.length !== count) {
    throw new Error(`pdfinfo で ${pdfFile} の用紙の大きさを読めません`);
  }
  return sizes;
}

/**
 * pdfinfo の出力から、ページごとの用紙の大きさを読む。90 度・270 度回したページは、見える向きの幅と高さにする。
 *
 * @param {string} output pdfinfo -f 1 -l <ページ数> の出力
 * @returns {PageSize[]} ページの順の、用紙の大きさ（0.01mm 単位）
 * @example parsePageSizes('Page 1 size: 72 x 144 pts\nPage 1 rot: 0') // [{ widthMm: 25.4, heightMm: 50.8 }]
 */
export function parsePageSizes(output) {
  const mm = (/** @type {string | undefined} */ pt) =>
    Math.round(((Number(pt) * MM_PER_INCH) / PT_PER_INCH) * 100) / 100;
  const pattern = /^Page\s+\d+ size:\s+([\d.]+) x ([\d.]+) pts.*\r?\n^Page\s+\d+ rot:\s+(\d+)/gm;
  return [...output.matchAll(pattern)].map(([, width, height, rotation]) =>
    Number(rotation) % 180 === 0
      ? { widthMm: mm(width), heightMm: mm(height) }
      : { widthMm: mm(height), heightMm: mm(width) },
  );
}

/**
 * @param {PageSize} a 用紙の大きさ
 * @param {PageSize} b 用紙の大きさ
 * @param {number} toleranceMm 幅と高さそれぞれの、許す差
 * @returns {boolean} 同じ大きさとみなすか
 * @example isSamePageSize({ widthMm: 210, heightMm: 297 }, { widthMm: 210, heightMm: 297.1 }, 0.5) // true
 */
export function isSamePageSize(a, b, toleranceMm) {
  return (
    Math.abs(a.widthMm - b.widthMm) <= toleranceMm &&
    Math.abs(a.heightMm - b.heightMm) <= toleranceMm
  );
}

/**
 * ブラウザの PDF と Java の PDF の比べ方。描き方の小さな違い（文字の輪郭・バーコードの細い線）を数えないよう、
 * 低い解像度の灰色の画像をぼかして比べる。用紙の大きさは、Chrome が px の整数に丸める分（最大 0.2mm ほど）を許す。
 */
export const RENDERER_COMPARISON = { dpi: 50, color: 'gray', pageSizeToleranceMm: 0.5 };

/**
 * @typedef {object} ComparedPage 1ページを比べた結果
 * @property {number} percent 違う画素の割合（%）。画像の大きさが違えば 100
 * @property {boolean} isSameSize 用紙の大きさが同じか
 * @property {import('./diff-areas.mjs').AreaMm[]} areas 違うところ。画像の大きさが違えば空
 */

/**
 * ブラウザの PDF と Java の PDF をページごとに比べる。画像は1ページずつ読む。
 * ページ数が違うときは、少ないほうのページ数まで比べる。
 *
 * @param {string} pdfA PDF のファイル
 * @param {string} pdfB PDF のファイル
 * @returns {ComparedPage[]} ページごとの結果
 * @example comparePdfPages('browser.pdf', 'java.pdf')[0]?.percent // 0.31
 */
export function comparePdfPages(pdfA, pdfB) {
  const { dpi, pageSizeToleranceMm } = RENDERER_COMPARISON;
  const sizesB = pdfPageSizes(pdfB);
  return pdfPageSizes(pdfA)
    .slice(0, sizesB.length)
    .map((size, index) => {
      const a = blur(parsePgm(rasterizePage(pdfA, index + 1, dpi, ['-gray'])));
      const b = blur(parsePgm(rasterizePage(pdfB, index + 1, dpi, ['-gray'])));
      const isSameImageSize = a.width === b.width && a.height === b.height;
      const areas = isSameImageSize ? findAreas(a, (at) => isDifferentAt(a, b, at), dpi) : [];
      return {
        percent: differencePercent(a, b),
        isSameSize: isSamePageSize(size, sizesB[index] ?? size, pageSizeToleranceMm),
        areas: areas.map((area) => toAreaMm(area, dpi)),
      };
    });
}
