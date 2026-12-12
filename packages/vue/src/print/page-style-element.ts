/**
 * @page の CSS を文書の head に1つだけ置く。
 * @page は文書全体に効くため、同時に印刷できる帳票は1種類だけになる。
 *
 * 帳票を複数表示しているとき（一覧と印刷の確認の画面を重ねるなど）は、最後に表示した帳票の @page を使う。
 * その帳票を外したら、残っている帳票のうち最後に表示したものの @page に戻す。
 * 外した帳票と一緒に要素を消すと、残った帳票が用紙の大きさを失うため。
 */

const STYLE_ATTRIBUTE = 'data-paperloom-page';

interface PageStyleEntry {
  css: string;
  printing: boolean;
}

/** 文書ごとの、表示中の帳票の @page。後ろほど新しい。 */
const entriesByDocument = new WeakMap<Document, PageStyleEntry[]>();

/** 1つの帳票の @page。PaperloomDocument が表示しているあいだ持つ。 */
export interface PageStyle {
  /** この帳票の @page の CSS を変える。 */
  update(css: string): void;
  /** この帳票の @page を外す。ほかの帳票が残っていれば、その @page に戻す。 */
  release(): void;
}

/**
 * 帳票の @page を登録する。登録した帳票の @page が、文書の @page になる。
 *
 * @example
 * const pageStyle = claimPageStyle();
 * pageStyle.update('@page { size: 70mm 40mm; margin: 0mm; }');
 * pageStyle.release();
 */
export function claimPageStyle(target: Document = document, printing = false): PageStyle {
  const entry: PageStyleEntry = { css: '', printing };
  const entries = entriesByDocument.get(target) ?? [];
  entriesByDocument.set(target, [...entries, entry]);
  return {
    update(css) {
      entry.css = css;
      renderPageStyle(target);
    },
    release() {
      const remaining = (entriesByDocument.get(target) ?? []).filter((item) => item !== entry);
      entriesByDocument.set(target, remaining);
      renderPageStyle(target);
    },
  };
}

/** 最後に登録した帳票の @page を style 要素に書く。登録がなければ要素を取り除く。 */
function renderPageStyle(target: Document): void {
  // 印刷画面が非同期で開く間に別の帳票が追加されても用紙を変えない。
  const entries = entriesByDocument.get(target);
  const current = entries?.find((entry) => entry.printing) ?? entries?.at(-1);
  let element = target.head.querySelector<HTMLStyleElement>(`style[${STYLE_ATTRIBUTE}]`);
  if (current === undefined) {
    element?.remove();
    return;
  }
  if (element === null) {
    element = target.createElement('style');
    element.setAttribute(STYLE_ATTRIBUTE, '');
    target.head.append(element);
  }
  element.textContent = current.css;
}
