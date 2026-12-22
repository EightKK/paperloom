// 書体ごとに、同梱の書体ファイル（TTF）に字形のある文字（コードポイント）の表を作る。
// 印字データの検証（data.unsupported_character）が使う。表は core の TypeScript と Java の JSON に同じものを書き出す。
//
// 字形のある文字 = Java が使う TTF（fonts/ の Regular と Bold）の cmap に、どちらもある文字。
// 書体にない文字は、ブラウザでは端末の書体で描かれ、Java では読み込んだ他の書体にあればその字形で描き、なければ描かない
// （幅だけ空ける）。どちらも見た目が変わるか文字が欠ける。
//
// なお、ブラウザが読み込む @fontsource の Web フォントは、TTF の文字の一部（ギリシャ文字・ローマ数字 Ⅰ〜Ⅻ・⅓・≒ など）を
// 含まない。これらは書体にはあるので、ここでは「ある」とし、docs/definition-format.md（4.6節）に違いとして書く。
// Ω や μ のように業務のデータでよく使う文字で警告が増え、本当に字形のない文字（𠮷 など）の警告が埋もれるのを防ぐため。
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));

/**
 * core の書体のキーと、TTF のファイル名（Java の FontLibrary と同じ。test/consistency/font-files.test.ts で一致を確かめる）、
 * 書体の名前（core の FONTS と同じ。test/consistency/font-coverage.test.ts で一致を確かめる）。
 */
export const FONT_SOURCES = {
  gothic: { stem: 'BIZUDGothic', family: 'BIZ UDGothic' },
  mincho: { stem: 'BIZUDMincho', family: 'BIZ UDMincho' },
  pgothic: { stem: 'BIZUDPGothic', family: 'BIZ UDPGothic' },
  pmincho: { stem: 'BIZUDPMincho', family: 'BIZ UDPMincho' },
  oldmincho: { stem: 'ZenOldMincho', family: 'Zen Old Mincho' },
  rounded: { stem: 'ZenMaruGothic', family: 'Zen Maru Gothic' },
};

export const TS_OUTPUT = join(ROOT, 'packages/core/src/validation/font-coverage-data.ts');
export const JAVA_OUTPUT = join(
  ROOT,
  'packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/font-coverage.json',
);

/**
 * @typedef {object} FontCoverage 書体ごとの描ける文字の表
 * @property {Record<string, string>} sets 文字の集まりの名前ごとの、描ける文字の範囲（encodeCodePoints の形）
 * @property {Record<string, string>} fonts 書体のキーごとの、文字の集まりの名前
 */

/**
 * TrueType の cmap から、字形のあるコードポイントを返す（format 12 を優先し、なければ format 4）。
 *
 * @param {Buffer} buffer TTF のファイルの中身
 * @returns {Set<number>} 字形のあるコードポイント
 * @throws {Error} Unicode の cmap がないとき
 */
export function readCmapCodePoints(buffer) {
  const view = new DataView(buffer.buffer, buffer.byteOffset, buffer.byteLength);
  const cmap = tableOffset(buffer, view, 'cmap');
  const subtables = [];
  for (let index = 0; index < view.getUint16(cmap + 2); index += 1) {
    const record = cmap + 4 + index * 8;
    const offset = cmap + view.getUint32(record + 4);
    subtables.push({
      platform: view.getUint16(record),
      encoding: view.getUint16(record + 2),
      format: view.getUint16(offset),
      offset,
    });
  }
  const full = subtables.find((table) => table.platform === 3 && table.format === 12);
  if (full !== undefined) return format12CodePoints(view, full.offset);
  const basic = subtables.find(
    (table) => table.platform === 3 && table.encoding === 1 && table.format === 4,
  );
  if (basic === undefined) throw new Error('Unicode の cmap（format 12 か 4）がありません');
  return format4CodePoints(view, basic.offset);
}

/**
 * @param {Buffer} buffer TTF のファイルの中身
 * @param {DataView} view 同じ中身を読む DataView
 * @param {string} tag 表の名前（cmap など）
 * @returns {number} 表の位置
 * @throws {Error} 表がないとき
 */
function tableOffset(buffer, view, tag) {
  for (let index = 0; index < view.getUint16(4); index += 1) {
    const record = 12 + index * 16;
    if (buffer.toString('latin1', record, record + 4) === tag) return view.getUint32(record + 8);
  }
  throw new Error(`${tag} の表がありません`);
}

/**
 * @param {DataView} view TTF の中身
 * @param {number} offset format 12 の表の位置
 * @returns {Set<number>} 字形のあるコードポイント
 */
function format12CodePoints(view, offset) {
  /** @type {Set<number>} */
  const codePoints = new Set();
  for (let group = 0; group < view.getUint32(offset + 12); group += 1) {
    const base = offset + 16 + group * 12;
    const [start, end, glyph] = [
      view.getUint32(base),
      view.getUint32(base + 4),
      view.getUint32(base + 8),
    ];
    for (let codePoint = start; codePoint <= end; codePoint += 1) {
      if (glyph + (codePoint - start) !== 0) codePoints.add(codePoint);
    }
  }
  return codePoints;
}

/**
 * @param {DataView} view TTF の中身
 * @param {number} offset format 4 の表の位置
 * @returns {Set<number>} 字形のあるコードポイント
 */
function format4CodePoints(view, offset) {
  /** @type {Set<number>} */
  const codePoints = new Set();
  const segments = view.getUint16(offset + 6) / 2;
  const ends = offset + 14;
  const starts = ends + segments * 2 + 2;
  const deltas = starts + segments * 2;
  const rangeOffsets = deltas + segments * 2;
  for (let segment = 0; segment < segments; segment += 1) {
    const start = view.getUint16(starts + segment * 2);
    const end = view.getUint16(ends + segment * 2);
    const delta = view.getInt16(deltas + segment * 2);
    const rangeOffsetAt = rangeOffsets + segment * 2;
    const rangeOffset = view.getUint16(rangeOffsetAt);
    for (let codePoint = start; codePoint <= end && codePoint !== 0xffff; codePoint += 1) {
      const raw =
        rangeOffset === 0
          ? codePoint
          : view.getUint16(rangeOffsetAt + rangeOffset + (codePoint - start) * 2);
      const glyph = rangeOffset !== 0 && raw === 0 ? 0 : (raw + delta) & 0xffff;
      if (glyph !== 0) codePoints.add(codePoint);
    }
  }
  return codePoints;
}

/**
 * 並んだコードポイントを「前の範囲からの空き.範囲の長さ−1」の 36 進の並びにする（表を小さくするため）。
 *
 * @param {Iterable<number>} codePoints コードポイント（同じものを含まない）
 * @returns {string} 範囲の並び
 * @example encodeCodePoints(new Set([0x20, 0x21, 0x30])) // 'w.1,e.0'
 */
export function encodeCodePoints(codePoints) {
  /** @type {{ start: number, end: number }[]} */
  const ranges = [];
  for (const codePoint of [...codePoints].sort((a, b) => a - b)) {
    const last = ranges.at(-1);
    if (last !== undefined && codePoint === last.end + 1) last.end = codePoint;
    else ranges.push({ start: codePoint, end: codePoint });
  }
  let previousEnd = -1;
  const tokens = ranges.map(({ start, end }) => {
    const token = `${(start - previousEnd - 1).toString(36)}.${(end - start).toString(36)}`;
    previousEnd = end;
    return token;
  });
  return tokens.join(',');
}

/**
 * encodeCodePoints の逆。テストで使う。
 *
 * @param {string} encoded 範囲の並び
 * @returns {number[]} コードポイント（小さい順）
 * @throws {Error} 範囲の書き方が違うとき
 */
export function decodeCodePoints(encoded) {
  const codePoints = [];
  let previousEnd = -1;
  for (const token of encoded.split(',')) {
    const [gap, length] = token.split('.').map((part) => parseInt(part, 36));
    if (gap === undefined || length === undefined) {
      throw new Error(`範囲の書き方が違います：${token}`);
    }
    const start = previousEnd + 1 + gap;
    for (let codePoint = start; codePoint <= start + length; codePoint += 1)
      codePoints.push(codePoint);
    previousEnd = start + length;
  }
  return codePoints;
}

/**
 * @param {ReadonlySet<number>} first コードポイント
 * @param {...ReadonlySet<number>} rest コードポイント
 * @returns {Set<number>} どれにもあるコードポイント
 */
function intersect(first, ...rest) {
  return new Set([...first].filter((item) => rest.every((set) => set.has(item))));
}

/**
 * 書体ごとの描ける文字の表を作る。同じ文字の集まりの書体は1つの集まりを共有する。
 *
 * @param {string} fontsDirectory Java が使う TTF のフォルダ（packages/pdfbox/scripts/download-fonts.sh で取得）
 * @returns {Promise<FontCoverage>} 書体ごとの描ける文字の表
 */
export async function buildFontCoverage(fontsDirectory) {
  /** @type {Record<string, string>} */
  const sets = {};
  /** @type {Record<string, string>} */
  const fonts = {};
  for (const [key, source] of Object.entries(FONT_SOURCES)) {
    const [regular, bold] = await Promise.all([
      readFile(join(fontsDirectory, `${source.stem}-Regular.ttf`)),
      readFile(join(fontsDirectory, `${source.stem}-Bold.ttf`)),
    ]);
    const encoded = encodeCodePoints(
      intersect(readCmapCodePoints(regular), readCmapCodePoints(bold)),
    );
    const shared = Object.entries(sets).find(([, value]) => value === encoded)?.[0];
    if (shared === undefined) sets[key] = encoded;
    fonts[key] = shared ?? key;
  }
  return { sets, fonts };
}

/**
 * core に置く TypeScript のモジュールの中身。
 *
 * @param {FontCoverage} coverage 書体ごとの描ける文字の表
 * @returns {string} font-coverage-data.ts の中身
 */
export function formatTypeScriptModule(coverage) {
  return [
    '// npm run font-coverage（scripts/generate/font-coverage.mjs）が作るファイル。手で直さない。',
    '// 書体ごとに、同梱の書体ファイル（TTF）に字形のある文字の範囲。',
    '// 範囲は「前の範囲からの空き.範囲の長さ−1」を 36 進で書き、カンマで区切る。',
    `export const FONT_COVERAGE = ${JSON.stringify(coverage, null, 2)} as const;`,
    '',
  ].join('\n');
}

/**
 * Java のライブラリに置く JSON の中身。Java には core の FONTS に当たる表がないので、問題の文に書く書体の名前
 * （families）も入れる。
 *
 * @param {FontCoverage} coverage 書体ごとの描ける文字の表
 * @returns {string} font-coverage.json の中身
 */
export function formatJson(coverage) {
  const families = Object.fromEntries(
    Object.entries(FONT_SOURCES).map(([key, { family }]) => [key, family]),
  );
  return `${JSON.stringify({ ...coverage, families }, null, 2)}\n`;
}
