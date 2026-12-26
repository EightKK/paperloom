// pdftoppm が書いた PNG（1色8ビットの赤・緑・青、インターレースなし）を読む。承認済みのページ画像（samples/baselines）を
// 今の画像と比べるのに使う。画像を扱うライブラリは、ここでしか使わないので足さない。
import { inflateSync } from 'node:zlib';

/** @typedef {import('./color-image.mjs').ColorImage} ColorImage */

const SIGNATURE = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const CHANNELS = 3;
/** 1色8ビット・赤緑青・標準の圧縮とフィルター・インターレースなし（IHDR の幅と高さの後ろ）。 */
const RGB_FORMAT = Buffer.from([8, 2, 0, 0, 0]);
/** 長さ・種類・検査の値のバイト数。 */
const CHUNK_OVERHEAD = 12;

/**
 * PNG を画像にする。
 *
 * @param {Buffer} png PNG のファイルの中身
 * @returns {ColorImage} 画像
 * @throws {Error} PNG でない・読めない形の PNG・途中で切れているとき
 * @example decodePng(await readFile('page-1.png'))
 */
export function decodePng(png) {
  if (!png.subarray(0, SIGNATURE.length).equals(SIGNATURE)) throw new Error('PNG ではありません');
  const chunks = chunksOf(png);
  const header = chunks.find(({ type }) => type === 'IHDR')?.data;
  if (header === undefined || !header.subarray(8).equals(RGB_FORMAT)) {
    throw new Error('1色8ビットの赤・緑・青でない PNG は読めません');
  }
  const width = header.readUInt32BE(0);
  const height = header.readUInt32BE(4);
  const data = chunks.filter(({ type }) => type === 'IDAT').map((chunk) => chunk.data);
  const raw = inflateSync(Buffer.concat(data));
  const rowBytes = width * CHANNELS;
  if (raw.length !== (rowBytes + 1) * height) throw new Error('PNG の画素が足りません');
  return { width, height, pixels: unfilter(raw, rowBytes, height) };
}

/**
 * @param {Buffer} png PNG のファイルの中身
 * @returns {{ type: string, data: Buffer }[]} 並んでいる順の中身
 */
function chunksOf(png) {
  const chunks = [];
  let position = SIGNATURE.length;
  while (position + CHUNK_OVERHEAD <= png.length) {
    const length = png.readUInt32BE(position);
    const type = png.toString('latin1', position + 4, position + 8);
    chunks.push({ type, data: png.subarray(position + 8, position + 8 + length) });
    position += CHUNK_OVERHEAD + length;
  }
  return chunks;
}

/**
 * 行ごとのフィルター（左・上の画素との差で書く、PNG の圧縮の前処理）を元に戻す。
 *
 * @param {Buffer} raw 行の先頭にフィルターの種類の付いた画素
 * @param {number} rowBytes 1行のバイト数
 * @param {number} height 行数
 * @returns {Uint8Array} 画素
 */
function unfilter(raw, rowBytes, height) {
  const pixels = new Uint8Array(rowBytes * height);
  for (let row = 0; row < height; row += 1) {
    const filter = raw[row * (rowBytes + 1)] ?? 0;
    const start = row * rowBytes;
    for (let index = 0; index < rowBytes; index += 1) {
      const left = index < CHANNELS ? 0 : (pixels[start + index - CHANNELS] ?? 0);
      const up = row === 0 ? 0 : (pixels[start + index - rowBytes] ?? 0);
      const upLeft =
        row === 0 || index < CHANNELS ? 0 : (pixels[start + index - rowBytes - CHANNELS] ?? 0);
      const value = raw[row * (rowBytes + 1) + 1 + index] ?? 0;
      // 256 を超えた分は、Uint8Array が切り捨てる（PNG の決まりと同じ）。
      pixels[start + index] = value + predict(filter, left, up, upLeft);
    }
  }
  return pixels;
}

/**
 * @param {number} filter フィルターの種類
 * @param {number} left 左の画素の値
 * @param {number} up 上の画素の値
 * @param {number} upLeft 左上の画素の値
 * @returns {number} 差を足す元の値
 */
function predict(filter, left, up, upLeft) {
  switch (filter) {
    case 0:
      return 0;
    case 1:
      return left;
    case 2:
      return up;
    case 3:
      return Math.floor((left + up) / 2);
    case 4:
      return paeth(left, up, upLeft);
    default:
      throw new Error(`PNG のフィルターの種類が正しくありません：${filter}`);
  }
}

/**
 * 左・上・左上から見込んだ値にいちばん近いもの（PNG の Paeth）。
 *
 * @param {number} left 左の画素の値
 * @param {number} up 上の画素の値
 * @param {number} upLeft 左上の画素の値
 * @returns {number} 選んだ値
 */
function paeth(left, up, upLeft) {
  const estimate = left + up - upLeft;
  const [toLeft, toUp, toUpLeft] = [left, up, upLeft].map((value) => Math.abs(estimate - value));
  if ((toLeft ?? 0) <= (toUp ?? 0) && (toLeft ?? 0) <= (toUpLeft ?? 0)) return left;
  return (toUp ?? 0) <= (toUpLeft ?? 0) ? up : upLeft;
}
