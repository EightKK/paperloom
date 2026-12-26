// 2つの画像の画素を比べる。PDF や pdftoppm を使わない計算だけを置き、テストから合成した画像で呼べるようにする。

/**
 * @typedef {object} GrayImage 濃さ（0〜255）の画像
 * @property {number} width 幅（画素）
 * @property {number} height 高さ（画素）
 * @property {Uint8Array} pixels 左上から行ごとに並べた濃さ。width × height 個
 */

/** 違いとみなす濃さの差（0〜255）。文字の輪郭のわずかなずれは数えない。 */
const DIFFERENCE = 64;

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
 * @example blur({ width: 1, height: 1, pixels: new Uint8Array([9]) })
 */
export function blur(image) {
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
 * 左上から数えた番号の画素を、違うとみなすか。
 *
 * @param {GrayImage} a 画像
 * @param {GrayImage} b 同じ大きさの画像
 * @param {number} index 画素の番号
 * @returns {boolean} 濃さの差が許す範囲を超えれば true
 * @example isDifferentAt(blur(a), blur(b), 0)
 */
export function isDifferentAt(a, b, index) {
  return Math.abs((a.pixels[index] ?? 0) - (b.pixels[index] ?? 0)) > DIFFERENCE;
}

/**
 * 2つの画像の、違う画素の割合（%）。
 *
 * @param {GrayImage} a 画像
 * @param {GrayImage} b 画像
 * @returns {number} 違う画素の割合（%）。大きさが違えば 100
 * @example differencePercent(blur(a), blur(b)) // compare-renderers と同じ数え方
 */
export function differencePercent(a, b) {
  if (a.width !== b.width || a.height !== b.height) return 100;
  let differing = 0;
  // 大きさが同じなら、画素の数も同じ（parsePgm が確かめている）。
  for (const index of a.pixels.keys()) {
    if (isDifferentAt(a, b, index)) differing += 1;
  }
  return (differing / a.pixels.length) * 100;
}
