import { findFittingSize } from '@paperloom/core';
import { inject, onMounted, ref, watch, type Ref } from 'vue';
import { isOverflowing } from '../diagnostics/measure-overflow.js';
import { inputsVersionKey } from '../injection.js';
import { pt } from '../layout/css-units.js';

/** 縮小するときの刻み（pt）。0.25pt の違いは印刷で見分けにくく、計測の回数も抑えられる。 */
const STEP_PT = 0.25;

export interface ShrinkOptions {
  readonly container: Ref<HTMLElement | undefined>;
  readonly content: Ref<HTMLElement | undefined>;
  /** 縮小するかどうか。false なら maxPt のまま。 */
  readonly isEnabled: () => boolean;
  readonly maxPt: () => number;
  readonly minPt: () => number;
  /** 表示する文字。変わったら計算し直す。 */
  readonly text: () => string;
}

/**
 * 文字が枠に収まる最大の大きさを計算する。
 * 計測のために要素の文字の大きさを一時的に書き換え、結果を返り値の ref に入れる。
 *
 * 次のときに計り直す。どれも、計った後にフォントの読み込みを待ってもう一度計る
 * （文字の範囲ごとに分かれたWebフォントは、新しい文字を並べたときに読み込みが始まり、読み込むと文字幅が変わる）。
 * - 表示したとき
 * - 文字・大きさの上限と下限・縮小するかが変わったとき
 * - 描画の入力（帳票定義・印字データ・書体など。PaperloomDocument が変わった回数を渡す）が変わったとき。
 *   印字データの中身をその場で書き換えたときも含む。
 *   部品は使い回されるので、枠の幅・書体・太さが変わっても、文字が同じなら上の条件では気づけない
 */
export function useShrinkToFit(options: ShrinkOptions): Ref<number> {
  const fontPt = ref(options.maxPt());
  const inputsVersion = inject(inputsVersionKey, () => 0);

  function fit(): void {
    if (!options.isEnabled()) {
      fontPt.value = options.maxPt();
      return;
    }
    const box = options.container.value;
    const element = options.content.value;
    // 外した後は要素の参照が null（undefined ではない）になる。フォントの読み込みを待つあいだに外されることがある。
    if (box == null || element == null) {
      return;
    }
    // 下限が上限より大きいとき（fontPt 4.5 で minFontPt を省いた 5 など）は、findFittingSize が上限で止める。
    const result = findFittingSize({
      maxPt: options.maxPt(),
      minPt: options.minPt(),
      stepPt: STEP_PT,
      fits: (sizePt) => {
        element.style.fontSize = pt(sizePt);
        return !isOverflowing(box, element);
      },
    });
    element.style.fontSize = pt(result.sizePt);
    fontPt.value = result.sizePt;
  }

  function fitAfterFonts(): void {
    fit();
    void document.fonts?.ready.then(fit);
  }

  onMounted(fitAfterFonts);
  watch(
    [options.text, options.maxPt, options.minPt, options.isEnabled, inputsVersion],
    fitAfterFonts,
    { flush: 'post' },
  );
  return fontPt;
}
