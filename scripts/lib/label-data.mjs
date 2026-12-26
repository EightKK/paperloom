// ラベルプリンタの言語（SBPL・ZPL）のデータを、プリンタが印字する白黒の画像に戻す。バーコードの読取試験で、
// Java が書き出したデータそのものを読むのに使う。書き出す処理（LabelPrinterData）とは別に、メーカーの説明書の決まりから書く。

/**
 * @typedef {object} Bitmap 灰色の画像（0 が黒、255 が白）
 * @property {number} width 幅（ドット）
 * @property {number} height 高さ（ドット）
 * @property {Uint8Array} pixels 左上から右へ、1画素1バイト
 */

const ESCAPE = '\x1b';
const BITS = 8;
/** ZPL の図形のデータの、繰り返しの数の文字。G〜Y が 1〜19、g〜z が 20〜400（20 刻み）。 */
const SMALL_COUNTS = 'GHIJKLMNOPQRSTUVWXY';
const LARGE_COUNTS = 'ghijklmnopqrstuvwxyz';
const LARGE_STEP = 20;

/**
 * SBPL のデータを、1枚ごとの画像にする。読むのは、ラベルの大きさ（A1）と2進の図形（GB）だけ。
 *
 * @param {Buffer} data SBPL のデータ
 * @returns {Bitmap[]} ラベルごとの画像
 * @throws {Error} 大きさか図形の命令がない・途中で切れているとき
 * @example readSbpl(await readFile('label.sbpl'))
 */
export function readSbpl(data) {
  /** @type {Bitmap[]} */
  const labels = [];
  let position = 0;
  for (;;) {
    const size = data.indexOf(`${ESCAPE}A1`, position, 'latin1');
    if (size < 0) break;
    const [height, width] = [numberAt(data, size + 3, 4), numberAt(data, size + 7, 4)];
    const graphic = data.indexOf(`${ESCAPE}GB`, size, 'latin1');
    if (graphic < 0) throw new Error('SBPL に図形の命令（GB）がありません');
    const [bytesPerRow, blocks] = [numberAt(data, graphic + 3, 3), numberAt(data, graphic + 6, 3)];
    const start = graphic + 9;
    const end = start + bytesPerRow * blocks * BITS;
    if (end > data.length) throw new Error('SBPL の図形のデータが途中で切れています');
    labels.push(bitmapOf(data.subarray(start, end), { width, height, bytesPerRow }));
    // 図形のデータの中に命令と同じ並びがあっても誤って読まないよう、データの後ろから続ける。
    position = end;
  }
  if (labels.length === 0) throw new Error('SBPL にラベルがありません');
  return labels;
}

/**
 * ZPL のデータを、1枚ごとの画像にする。読むのは、大きさ（^PW・^LL）と、左端に置いた図形（^FO0,縦^GFA）だけ。
 *
 * @param {Buffer} data ZPL のデータ
 * @returns {Bitmap[]} ラベルごとの画像
 * @throws {Error} 大きさか図形の命令がない・データの長さが合わないとき
 * @example readZpl(await readFile('label.zpl'))
 */
export function readZpl(data) {
  const labels = data.toString('latin1').match(/\^XA[\s\S]*?\^XZ/g) ?? [];
  if (labels.length === 0) throw new Error('ZPL にラベルがありません');
  return labels.map(zplLabel);
}

/**
 * @param {string} label ^XA から ^XZ まで
 * @returns {Bitmap}
 */
function zplLabel(label) {
  const width = Number(/\^PW(\d+)/.exec(label)?.[1]);
  const height = Number(/\^LL(\d+)/.exec(label)?.[1]);
  const fields = [...label.matchAll(/\^FO0,(\d+)\^GFA,\d+,(\d+),(\d+),([^^]*)\^FS/g)];
  if (!(width > 0 && height > 0) || fields.length === 0) {
    throw new Error('ZPL にラベルの大きさか図形の命令がありません');
  }
  const bytesPerRow = Number(fields[0]?.[3]);
  const rows = new Uint8Array(bytesPerRow * height);
  for (const [, top, total, rowBytes, text = ''] of fields) {
    const bytes = expandZpl(text, Number(rowBytes));
    if (Number(rowBytes) !== bytesPerRow || bytes.length !== Number(total)) {
      throw new Error('ZPL の図形のデータの長さが、命令の数と合いません');
    }
    rows.set(bytes, Number(top) * bytesPerRow);
  }
  return bitmapOf(rows, { width, height, bytesPerRow });
}

/**
 * ZPL の図形のデータの圧縮を戻す。
 *
 * @param {string} text ^GFA のデータ
 * @param {number} bytesPerRow 1行のバイト数
 * @returns {Uint8Array}
 */
function expandZpl(text, bytesPerRow) {
  const digits = bytesPerRow * 2;
  /** @type {string[]} */
  const rows = [];
  let row = '';
  let count = 0;
  const finish = (/** @type {string} */ line) => {
    rows.push(line);
    row = '';
  };
  for (const character of text.replace(/\s/g, '')) {
    if (SMALL_COUNTS.includes(character)) count += SMALL_COUNTS.indexOf(character) + 1;
    else if (LARGE_COUNTS.includes(character)) {
      count += (LARGE_COUNTS.indexOf(character) + 1) * LARGE_STEP;
    } else if (character === ',') finish(row.padEnd(digits, '0'));
    else if (character === '!') finish(row.padEnd(digits, 'F'));
    else if (character === ':') finish(rows.at(-1) ?? '0'.repeat(digits));
    else {
      row += character.repeat(Math.max(count, 1));
      count = 0;
      if (row.length === digits) finish(row);
    }
  }
  if (row !== '') throw new Error('ZPL の図形のデータが途中で切れています');
  return Buffer.from(rows.join(''), 'hex');
}

/**
 * @param {Buffer} data データ
 * @param {number} position 数字の始まり
 * @param {number} length 桁数
 * @returns {number}
 */
function numberAt(data, position, length) {
  const text = data.toString('latin1', position, position + length);
  if (!/^\d+$/.test(text)) throw new Error(`SBPL の命令の数字が正しくありません：${text}`);
  return Number(text);
}

/**
 * @param {Uint8Array} rows 1ドット1ビット（1 が黒）の画像
 * @param {{ width: number, height: number, bytesPerRow: number }} size 大きさ
 * @returns {Bitmap}
 */
function bitmapOf(rows, { width, height, bytesPerRow }) {
  const pixels = new Uint8Array(width * height);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      const byte = rows[y * bytesPerRow + Math.floor(x / BITS)] ?? 0;
      const isBlack = (byte >> (BITS - 1 - (x % BITS))) & 1;
      pixels[y * width + x] = isBlack ? 0 : 255;
    }
  }
  return { width, height, pixels };
}
