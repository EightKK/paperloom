// 画像のバーコードを読み取り、元の値と比べる（ADR 0012）。読み取りには、描くのに使っていないライブラリ（ZXing の C++ 版）を
// 使う。符号化した側の処理で読み戻すと、符号化の誤りが見つからないため。
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { prepareZXingModule, readBarcodes } from 'zxing-wasm/reader';

/** @typedef {import('./label-data.mjs').Bitmap} Bitmap */
/** @typedef {import('@paperloom/core').BarcodeSymbology} BarcodeSymbology */
/** @typedef {import('@paperloom/core').TraceBounds} TraceBounds */
/** @typedef {import('zxing-wasm/reader').ReadInputBarcodeFormat} ReaderFormat */

/**
 * @typedef {object} ScanResult 読み取った結果
 * @property {'ok' | 'unreadable' | 'mismatch' | 'unsupported'} status 合格・読み取れない・値が違う・読み取りに対応しない種類
 * @property {string} expected あるべき値。GS1 の区切りの文字（GS）を含む
 * @property {string} [actual] 読み取った値（mismatch のとき）
 */

/**
 * 種類ごとの、読み取りの指定と、GS1 のバーコードであることを示す記号（AIM の識別子）。
 *
 * @type {Partial<Record<BarcodeSymbology, { format: ReaderFormat, identifier?: string }>>}
 */
const FORMATS = {
  qrcode: { format: 'QRCode' },
  datamatrix: { format: 'DataMatrix' },
  'gs1-datamatrix': { format: 'DataMatrix', identifier: ']d2' },
  pdf417: { format: 'PDF417' },
  code128: { format: 'Code128', identifier: ']C0' },
  'gs1-128': { format: 'Code128', identifier: ']C1' },
  code39: { format: 'Code39' },
  codabar: { format: 'Codabar' },
  ean13: { format: 'EAN13' },
  ean8: { format: 'EAN8' },
  upca: { format: 'UPCA' },
  itf14: { format: 'ITF' },
};
const MM_PER_INCH = 25.4;
/** 枠の外に足す幅。左右の余白が足りず、隣の文字と近いために読めないことも見つける。 */
const SURROUNDING_MM = 3;
/** 1か所で読み取るバーコードの上限。足した幅に隣のバーコードが入ることがある。 */
const MAX_SYMBOLS = 8;
const GROUP_SEPARATOR = '\x1d';
/** 長さの決まった項目（AI の先頭2桁）。後ろに区切りの文字を入れない（GS1 総合仕様書の「長さがあらかじめ決まっている AI」）。 */
const FIXED_LENGTH_AI = /^(?:0[0-4]|1[1-9]|20|3[1-6]|41)/;

const wasmFile = fileURLToPath(import.meta.resolve('zxing-wasm/reader/zxing_reader.wasm'));
/** 読み取りの処理を、ネットワークからではなく、インストールしたファイルから読む。 */
const ready = readFile(wasmFile).then((bytes) =>
  prepareZXingModule({
    overrides: { wasmBinary: Uint8Array.from(bytes).buffer },
    fireImmediately: true,
  }),
);

/**
 * バーコードに入れた文字から、読み取り機が返すはずの値を作る。
 *
 * @param {BarcodeSymbology} symbology バーコードの種類
 * @param {string} text 帳票定義か印字データの値。GS1 は括弧付き
 * @returns {string}
 * @example expectedText('gs1-128', '(10)A1(17)271231') // '10A1\x1d17271231'
 */
export function expectedText(symbology, text) {
  // UPC-A は、先頭が 0 の EAN-13 と同じバーコードなので、13桁で返る。
  if (symbology === 'upca') return text.padStart(13, '0');
  if (!symbology.startsWith('gs1-')) return text;
  const items = [...text.matchAll(/\((\d+)\)([^(]*)/g)];
  return items
    .map(([, ai = '', value = ''], index) => {
      const needsSeparator = index < items.length - 1 && !FIXED_LENGTH_AI.test(ai);
      return `${ai}${value}${needsSeparator ? GROUP_SEPARATOR : ''}`;
    })
    .join('');
}

/**
 * ページの画像から、1つのバーコードを読み取って比べる。
 *
 * @param {Bitmap} page ページの画像
 * @param {number} dpi 画像の解像度
 * @param {{ symbology: BarcodeSymbology, text: string, boundsMm: TraceBounds }} barcode 描いた記録
 * @returns {Promise<ScanResult>}
 * @example await scanBarcode(page, 203.2, { symbology: 'qrcode', text: 'A-1', boundsMm })
 */
export async function scanBarcode(page, dpi, { symbology, text, boundsMm }) {
  const expected = expectedText(symbology, text);
  const reader = FORMATS[symbology];
  if (reader === undefined) return { status: 'unsupported', expected };
  await ready;
  const area = areaOf(page, dpi, boundsMm);
  const found = await readBarcodes(imageOf(page, area), {
    formats: [reader.format],
    maxNumberOfSymbols: MAX_SYMBOLS,
    textMode: 'Plain',
  });
  // 足した幅に入った隣のバーコードで、合格にしない。
  const inside = found.filter(({ position }) => isInside(position, area, dpi, boundsMm));
  if (inside.length === 0) return { status: 'unreadable', expected };
  const wrong = inside.find(
    (item) =>
      item.text !== expected ||
      (reader.identifier !== undefined && item.symbologyIdentifier !== reader.identifier),
  );
  if (wrong === undefined) return { status: 'ok', expected };
  return { status: 'mismatch', expected, actual: `${wrong.symbologyIdentifier}${wrong.text}` };
}

/**
 * @typedef {{ left: number, top: number, width: number, height: number }} Area 画素の範囲
 */

/**
 * @param {Bitmap} page ページの画像
 * @param {number} dpi 解像度
 * @param {TraceBounds} bounds バーコードの枠（mm）
 * @returns {Area} 枠に周りを足した範囲。ページの外は除く
 */
function areaOf(page, dpi, { x, y, width, height }) {
  const pixels = (/** @type {number} */ mm) => (mm * dpi) / MM_PER_INCH;
  const left = Math.max(0, Math.floor(pixels(x - SURROUNDING_MM)));
  const top = Math.max(0, Math.floor(pixels(y - SURROUNDING_MM)));
  const right = Math.min(page.width, Math.ceil(pixels(x + width + SURROUNDING_MM)));
  const bottom = Math.min(page.height, Math.ceil(pixels(y + height + SURROUNDING_MM)));
  if (right <= left || bottom <= top) throw new Error('バーコードがページの外にあります');
  return { left, top, width: right - left, height: bottom - top };
}

/**
 * @param {Bitmap} page ページの画像
 * @param {Area} area 切り出す範囲
 * @returns {ImageData} 読み取りに渡す画像
 */
function imageOf(page, { left, top, width, height }) {
  const data = new Uint8ClampedArray(width * height * 4).fill(255);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      const value = page.pixels[(y + top) * page.width + x + left] ?? 255;
      data.fill(value, (y * width + x) * 4, (y * width + x) * 4 + 3);
    }
  }
  return { data, width, height, colorSpace: 'srgb' };
}

/**
 * @param {import('zxing-wasm/reader').Position} position 読み取ったバーコードの四隅
 * @param {Area} area 切り出した範囲
 * @param {number} dpi 解像度
 * @param {TraceBounds} bounds バーコードの枠（mm）
 * @returns {boolean} 中心が枠の中にあるか
 */
function isInside({ topLeft, topRight, bottomLeft, bottomRight }, area, dpi, bounds) {
  const corners = [topLeft, topRight, bottomLeft, bottomRight];
  const centre = (/** @type {'x' | 'y'} */ axis) =>
    corners.reduce((sum, corner) => sum + corner[axis], 0) / corners.length;
  const x = ((centre('x') + area.left) * MM_PER_INCH) / dpi;
  const y = ((centre('y') + area.top) * MM_PER_INCH) / dpi;
  return (
    x >= bounds.x && x <= bounds.x + bounds.width && y >= bounds.y && y <= bounds.y + bounds.height
  );
}
