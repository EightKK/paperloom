// 2つの画像の違う画素を、近いものどうしの矩形にまとめ、用紙の上の位置（mm）にする。
// 違う画素の割合だけでは、どこを見ればよいか分からないため。

const MM_PER_INCH = 25.4;
/**
 * 近い画素とみなす升目の大きさ（mm）。隣の升目までつなぐので、2mm ほど以上離れた項目は別の場所になる。
 * 大きくすると、ラベルのように項目の詰まった帳票で、頼まれた変更と、隣の項目の意図しない移動が1つにまとまる。
 */
const CELL_MM = 1;

/**
 * @typedef {object} PixelArea 違う画素を囲む矩形（画素）
 * @property {number} x 左端
 * @property {number} y 上端
 * @property {number} width 幅
 * @property {number} height 高さ
 * @property {number} pixels 中の違う画素の数
 */

/**
 * @typedef {object} AreaMm 用紙の左上を原点とする矩形（mm。小数1桁）
 * @property {number} xMm 左端
 * @property {number} yMm 上端
 * @property {number} widthMm 幅
 * @property {number} heightMm 高さ
 */

/**
 * @typedef {object} Cell 違う画素のある升目
 * @property {number} column 左から何番目か
 * @property {number} row 上から何番目か
 * @property {number} left 違う画素の左端
 * @property {number} top 違う画素の上端
 * @property {number} right 違う画素の右端
 * @property {number} bottom 違う画素の下端
 * @property {number} pixels 違う画素の数
 */

/**
 * 違う画素を升目に分け、隣り合う（斜めを含む）升目を1つの矩形にまとめる。
 *
 * @param {{ width: number, height: number }} size 画像の大きさ
 * @param {(index: number) => boolean} isDifferent 左上から数えた番号の画素が違うか
 * @param {number} dpi 画像の解像度
 * @returns {PixelArea[]} 矩形。上から、同じ高さなら左からの順
 * @example findAreas({ width: 2, height: 1 }, (index) => index === 1, 150) // [{ x: 1, y: 0, width: 1, height: 1, pixels: 1 }]
 */
export function findAreas(size, isDifferent, dpi) {
  const cells = collectCells(
    size,
    isDifferent,
    Math.max(1, Math.round((CELL_MM * dpi) / MM_PER_INCH)),
  );
  /** @type {PixelArea[]} */
  const areas = [];
  for (const cell of cells.values()) {
    // まとめた升目は cells から取り除くので、同じ升目を2度数えない。
    cells.delete(keyOf(cell.column, cell.row));
    areas.push(areaOf(takeNeighbors(cell, cells)));
  }
  return areas.sort((a, b) => a.y - b.y || a.x - b.x);
}

/**
 * @param {number} column 左から何番目か
 * @param {number} row 上から何番目か
 * @returns {string} 升目の名前
 */
function keyOf(column, row) {
  return `${column},${row}`;
}

/**
 * @param {{ width: number, height: number }} size 画像の大きさ
 * @param {(index: number) => boolean} isDifferent 画素が違うか
 * @param {number} cellPixels 升目の1辺（画素）
 * @returns {Map<string, Cell>} 違う画素のある升目
 */
function collectCells({ width, height }, isDifferent, cellPixels) {
  /** @type {Map<string, Cell>} */
  const cells = new Map();
  for (let index = 0; index < width * height; index += 1) {
    if (!isDifferent(index)) continue;
    const x = index % width;
    const y = Math.floor(index / width);
    const column = Math.floor(x / cellPixels);
    const row = Math.floor(y / cellPixels);
    const found = cells.get(keyOf(column, row));
    cells.set(keyOf(column, row), {
      column,
      row,
      left: Math.min(found?.left ?? x, x),
      top: Math.min(found?.top ?? y, y),
      right: Math.max(found?.right ?? x, x),
      bottom: Math.max(found?.bottom ?? y, y),
      pixels: (found?.pixels ?? 0) + 1,
    });
  }
  return cells;
}

/**
 * @param {Cell} start 始めの升目
 * @param {Map<string, Cell>} cells 残りの升目。つながっているものを取り除く
 * @returns {Cell[]} つながっている升目
 */
function takeNeighbors(start, cells) {
  const group = [start];
  // group は繰り返しの中で増える。増えた升目の隣も続けて調べる。
  for (const { column, row } of group) {
    for (const [dx, dy] of NEIGHBORS) {
      const key = keyOf(column + dx, row + dy);
      const neighbor = cells.get(key);
      if (neighbor === undefined) continue;
      cells.delete(key);
      group.push(neighbor);
    }
  }
  return group;
}

/** 隣の升目（斜めを含む）。 @type {readonly (readonly [number, number])[]} */
const NEIGHBORS = [
  [-1, -1],
  [0, -1],
  [1, -1],
  [-1, 0],
  [1, 0],
  [-1, 1],
  [0, 1],
  [1, 1],
];

/**
 * @param {readonly Cell[]} group つながっている升目
 * @returns {PixelArea} 違う画素を囲む矩形
 */
function areaOf(group) {
  const x = Math.min(...group.map((cell) => cell.left));
  const y = Math.min(...group.map((cell) => cell.top));
  return {
    x,
    y,
    width: Math.max(...group.map((cell) => cell.right)) - x + 1,
    height: Math.max(...group.map((cell) => cell.bottom)) - y + 1,
    pixels: group.reduce((sum, cell) => sum + cell.pixels, 0),
  };
}

/**
 * @param {PixelArea} area 矩形（画素）
 * @param {number} dpi 画像の解像度
 * @returns {AreaMm} 用紙の上の矩形
 * @example toAreaMm({ x: 150, y: 0, width: 15, height: 15, pixels: 9 }, 150) // { xMm: 25.4, yMm: 0, widthMm: 2.5, heightMm: 2.5 }
 */
export function toAreaMm(area, dpi) {
  const mm = (/** @type {number} */ pixels) => Math.round(((pixels * MM_PER_INCH) / dpi) * 10) / 10;
  return { xMm: mm(area.x), yMm: mm(area.y), widthMm: mm(area.width), heightMm: mm(area.height) };
}
