// 色の付いた画像を、1画素も違わないかで比べ、違うところを見せる画像を作る。
import { crc32, deflateSync } from 'node:zlib';
import { findAreas } from './diff-areas.mjs';

/**
 * @typedef {object} ColorImage 赤・緑・青（0〜255）の画像
 * @property {number} width 幅（画素）
 * @property {number} height 高さ（画素）
 * @property {Uint8Array} pixels 左上から行ごとに並べた赤・緑・青。width × height × 3 個
 */

const CHANNELS = 3;
/** 違う画素を示す色（赤）。 */
const MARK = [220, 0, 0];
/** 違わない画素を白に近づける割合。違う画素の色を目立たせ、場所の見当がつく濃さは残す。 */
const FADE = 0.75;

/**
 * 左上から数えた番号の画素の色が違うか。
 *
 * @param {ColorImage} a 画像
 * @param {ColorImage} b 同じ大きさの画像
 * @param {number} index 画素の番号
 * @returns {boolean} 赤・緑・青のどれかが違えば true
 */
function isDifferentAt(a, b, index) {
  const start = index * CHANNELS;
  return (
    a.pixels[start] !== b.pixels[start] ||
    a.pixels[start + 1] !== b.pixels[start + 1] ||
    a.pixels[start + 2] !== b.pixels[start + 2]
  );
}

/**
 * 同じ大きさの2つの画像の、違うところ。同じ環境・同じ描き方の画像を比べるためのもので、許容値を持たない。
 *
 * @param {ColorImage} a 画像
 * @param {ColorImage} b 画像
 * @param {number} dpi 画像の解像度
 * @returns {import('./diff-areas.mjs').PixelArea[]} 違う画素を囲む矩形。1画素も違わなければ空
 * @throws {Error} 大きさが違うとき（呼び出し側で先に確かめる）
 * @example findColorDifferences(before, after, 150) // []
 */
export function findColorDifferences(a, b, dpi) {
  if (a.width !== b.width || a.height !== b.height) throw new Error('画像の大きさが違います');
  // ほとんどのページは同じなので、まとめて比べて早く終える。
  if (Buffer.compare(a.pixels, b.pixels) === 0) return [];
  return findAreas(a, (index) => isDifferentAt(a, b, index), dpi);
}

/**
 * 違う画素を赤、ほかを薄くした画像。
 *
 * @param {ColorImage} before 変更前
 * @param {ColorImage} after 変更後（同じ大きさ）
 * @returns {ColorImage} 変更後の画像に印を付けたもの
 * @example markDifferences(before, after)
 */
export function markDifferences(before, after) {
  const pixels = new Uint8Array(after.pixels.length);
  for (let index = 0; index < after.width * after.height; index += 1) {
    const isDifferent = isDifferentAt(before, after, index);
    for (let channel = 0; channel < CHANNELS; channel += 1) {
      const position = index * CHANNELS + channel;
      const value = after.pixels[position] ?? 0;
      pixels[position] = isDifferent ? (MARK[channel] ?? 0) : value + (255 - value) * FADE;
    }
  }
  return { width: after.width, height: after.height, pixels };
}

/**
 * 矩形の周りを余白付きで切り抜く。画像の外に出る分は切り詰める。
 *
 * @param {ColorImage} image 画像
 * @param {{ x: number, y: number, width: number, height: number }} area 切り抜く矩形
 * @param {number} margin 周りに残す余白（画素）
 * @returns {ColorImage} 切り抜いた画像
 * @example cropImage(image, { x: 10, y: 10, width: 5, height: 5 }, 2) // 9×9 の画像
 */
export function cropImage(image, area, margin) {
  const left = Math.max(0, area.x - margin);
  const top = Math.max(0, area.y - margin);
  const width = Math.min(image.width, area.x + area.width + margin) - left;
  const height = Math.min(image.height, area.y + area.height + margin) - top;
  const pixels = new Uint8Array(width * height * CHANNELS);
  for (let row = 0; row < height; row += 1) {
    const start = ((top + row) * image.width + left) * CHANNELS;
    pixels.set(image.pixels.subarray(start, start + width * CHANNELS), row * width * CHANNELS);
  }
  return { width, height, pixels };
}

const PNG_SIGNATURE = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
/** IHDR の、1色8ビット・赤緑青・標準の圧縮とフィルター・インターレースなし。 */
const PNG_RGB_FORMAT = [8, 2, 0, 0, 0];

/**
 * PNG にする。画像を扱うライブラリは、ここでしか使わないので足さない。
 *
 * @param {ColorImage} image 画像
 * @returns {Buffer} PNG のファイルの中身
 * @example await writeFile('page.png', encodePng(image))
 */
export function encodePng({ width, height, pixels }) {
  const rowBytes = width * CHANNELS;
  const raw = Buffer.alloc((rowBytes + 1) * height);
  for (let row = 0; row < height; row += 1) {
    // 行の先頭の1バイトはフィルターの種類。0（なし）のままにする。
    raw.set(pixels.subarray(row * rowBytes, (row + 1) * rowBytes), row * (rowBytes + 1) + 1);
  }
  const header = Buffer.alloc(8);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  return Buffer.concat([
    PNG_SIGNATURE,
    pngChunk('IHDR', Buffer.concat([header, Buffer.from(PNG_RGB_FORMAT)])),
    pngChunk('IDAT', deflateSync(raw)),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

/**
 * @param {string} type 種類（4文字）
 * @param {Buffer} data 中身
 * @returns {Buffer} 長さ・種類・中身・検査の値
 */
function pngChunk(type, data) {
  const body = Buffer.concat([Buffer.from(type, 'latin1'), data]);
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length);
  const check = Buffer.alloc(4);
  check.writeUInt32BE(crc32(body));
  return Buffer.concat([length, body, check]);
}
