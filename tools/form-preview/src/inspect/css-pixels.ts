/**
 * mm・pt を CSS の px に直す比。
 * CSS では 1in = 96px と決まっている（CSS Values and Units の絶対単位）。1in は 25.4mm・72pt なので、
 * 画面の拡大率や端末の画素密度に関係なく、この比で直せる。getBoundingClientRect・getComputedStyle が返す
 * px も同じ CSS の px で、@paperloom/vue も mm・pt をそのまま CSS に書いて描くので、測った値とこの比で比べられる。
 */

const CSS_PX_PER_INCH = 96;
const MM_PER_INCH = 25.4;
const PT_PER_INCH = 72;

/** 1mm が何 CSS px か（約 3.78）。 */
export const CSS_PX_PER_MM = CSS_PX_PER_INCH / MM_PER_INCH;

/** 1pt が何 CSS px か（4/3）。 */
export const CSS_PX_PER_PT = CSS_PX_PER_INCH / PT_PER_INCH;
