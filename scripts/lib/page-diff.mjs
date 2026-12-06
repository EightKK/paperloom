// PDF のページを画像にして、2つの PDF の見た目の違いを数える。poppler の pdftoppm を使う。
import { spawnSync } from 'node:child_process';
import { mkdtemp, readdir, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

/** 違いとみなす濃さの差（0〜255）。文字の輪郭のわずかなずれは数えない。 */
const DIFFERENCE = 64;

/** PDF のページ数（pdfinfo で数える。圧縮されたオブジェクトの中のページも数えられる）。 */
export function pdfPageCount(pdfFile) {
  const result = spawnSync('pdfinfo', [pdfFile], { encoding: 'utf8' });
  const match = /^Pages:\s+(\d+)/m.exec(result.stdout ?? '');
  if (match === null) throw new Error(`pdfinfo で ${pdfFile} のページ数を読めません`);
  return Number(match[1]);
}

/** pdftoppm があるか。 */
export function hasPdftoppm() {
  const result = spawnSync('pdftoppm', ['-v']);
  return result.error === undefined;
}

/** PGM（P5）を読む。 */
function parsePgm(buffer) {
  const tokens = [];
  let offset = 0;
  while (tokens.length < 4) {
    while (/\s/.test(String.fromCharCode(buffer[offset]))) offset += 1;
    if (buffer[offset] === 0x23) {
      while (buffer[offset] !== 0x0a) offset += 1;
      continue;
    }
    let token = '';
    while (!/\s/.test(String.fromCharCode(buffer[offset]))) {
      token += String.fromCharCode(buffer[offset]);
      offset += 1;
    }
    tokens.push(token);
  }
  const [, width, height] = tokens.map(Number);
  return { width, height, pixels: buffer.subarray(offset + 1, offset + 1 + width * height) };
}

/** ぼかす半径（画素）。文字の形やバーコードの細い線の、描き方の小さな違いを数えないため。 */
const BLUR_RADIUS = 2;

/** (x, y) の周りの画素の平均。 */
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
      sum += pixels[ny * width + nx];
      count += 1;
    }
  }
  return sum / count;
}

/** 周りの画素の平均でぼかす。 */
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
 * 2つの PDF をページごとに比べ、違う画素の割合（%）を返す。大きさの違うページは 100%。
 * ページ数が違うときは、少ないほうのページ数まで比べる。
 */
export async function comparePdfPages(pdfA, pdfB, dpi = 50) {
  const directory = await mkdtemp(join(tmpdir(), 'paperloom-diff-'));
  try {
    const [pagesA, pagesB] = await Promise.all([
      rasterize(pdfA, directory, 'a', dpi),
      rasterize(pdfB, directory, 'b', dpi),
    ]);
    return pagesA.slice(0, pagesB.length).map((a, index) => {
      const b = pagesB[index];
      if (a.width !== b.width || a.height !== b.height) return 100;
      let differing = 0;
      for (let i = 0; i < a.pixels.length; i += 1) {
        if (Math.abs(a.pixels[i] - b.pixels[i]) > DIFFERENCE) differing += 1;
      }
      return (differing / a.pixels.length) * 100;
    });
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}
