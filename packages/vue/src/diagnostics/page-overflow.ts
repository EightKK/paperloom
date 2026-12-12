import type { Issue } from '@paperloom/core';

/**
 * 大きさの決まった帳票（single・fixedRows・labelSheet）で、描ける領域（ラベル用紙では1面）からはみ出した部品を
 * render.page_overflow（エラー）にする。はみ出した部分は印刷されず、1件1枚の発行でデータが欠けるため、
 * 印刷できない誤りとして知らせる。Java の描画（PageBounds）も同じ部品を同じ文で知らせる。
 *
 * - 部品は、data-pl-path が部品の場所（/body と /children/番号）の要素。表の列（/columns/番号）は表と一緒に確かめる
 * - はみ出した部品の中に、はみ出した部品があれば、いちばん内側の部品だけを返す（直す部品を指すため）
 * - line は確かめない。SVG を線の太さの半分だけ外に広げてあり、端の線を誤ってはみ出しにするため。線の座標は
 *   検証（bounds-rule.ts）で box と比べてあり、box と一緒に確かめる（Java も line は確かめない）
 */

/** はみ出しを確かめる帳票の用紙。flow の帳票は、ページの境で次のページへ続けるので確かめない。 */
const PAGED_CONTENT_SELECTOR = '.pl-sheet--paged > .pl-sheet__content';
/** ラベル用紙の1面。ラベル用紙では、面ごとに確かめる。 */
const LABEL_SELECTOR = '.pl-label';
/** 部品の場所（/body・/body/children/0/children/2 など）。表の列の場所（…/columns/1）は含まない。 */
const COMPONENT_PATH = /^\/body(?:\/children\/\d+)*$/;
/** line の SVG（LineShape.vue）。 */
const LINE_SHAPE_CLASS = 'pl-shape';

/**
 * 計測の丸めとして許すはみ出し（mm）。ブラウザは位置と大きさを 1/64px（約 0.004mm）単位に丸めるので、
 * 入れ子の部品の丸めが重なっても誤って知らせない幅にする。Java の描画（PageBounds.TOLERANCE_MM）と同じ値。
 */
const TOLERANCE_MM = 0.1;

/** 1px あたりの mm（CSS の 96dpi）。 */
const MM_PER_PX = 25.4 / 96;

export function collectPageOverflows(root: HTMLElement): Issue[] {
  return Array.from(root.querySelectorAll<HTMLElement>(PAGED_CONTENT_SELECTOR)).flatMap(
    (content) => {
      const labels = Array.from(content.querySelectorAll<HTMLElement>(LABEL_SELECTOR));
      const areas = labels.length > 0 ? labels : [content];
      const sheet = content.parentElement;
      const owner = content.closest<HTMLElement>('.pl-document') ?? root;
      const x = parseFloat(owner.style.getPropertyValue('--pl-print-offset-x')) || 0;
      const y = parseFloat(owner.style.getPropertyValue('--pl-print-offset-y')) || 0;
      // 補正でクリップ領域も一緒に動く。動かない用紙の四辺も別に確かめる。
      const paper = sheet && (x || y) ? sheet.getBoundingClientRect() : undefined;
      return areas.flatMap((area) => overflowsIn(area, labels.length > 0, paper, x, y));
    },
  );
}

interface Overflow {
  readonly element: HTMLElement;
  readonly excessMm: Excess;
  readonly offset: boolean;
}

/** 描ける領域の四辺から外に出た長さ（mm）。出ていなければ 0 以下。 */
interface Excess {
  readonly top: number;
  readonly bottom: number;
  readonly left: number;
  readonly right: number;
}

function overflowsIn(
  area: HTMLElement,
  isLabel: boolean,
  paper: DOMRect | undefined,
  x: number,
  y: number,
): Issue[] {
  const areaRect = area.getBoundingClientRect();
  const mmPerPx = MM_PER_PX / scaleOf(area, areaRect);
  const visible =
    paper === undefined
      ? areaRect
      : {
          top: Math.max(areaRect.top, paper.top - y / mmPerPx),
          bottom: Math.min(areaRect.bottom, paper.bottom - y / mmPerPx),
          left: Math.max(areaRect.left, paper.left - x / mmPerPx),
          right: Math.min(areaRect.right, paper.right - x / mmPerPx),
        };
  const overflows = Array.from(area.querySelectorAll<HTMLElement>('[data-pl-path]'))
    .filter(isComponent)
    .map((element) => {
      const rect = element.getBoundingClientRect();
      const original = excessOf(rect, areaRect, mmPerPx);
      // 透明な本体の枠自体には印字内容がない。元からの配置違反は補正と区別する。
      const offset = visible !== areaRect && !outside(original) && !transparentBody(element);
      return { element, offset, excessMm: offset ? excessOf(rect, visible, mmPerPx) : original };
    })
    .filter(({ excessMm }) => outside(excessMm));
  return innermost(overflows).map(({ element, excessMm, offset }) => ({
    severity: 'error',
    code: 'render.page_overflow',
    path: element.getAttribute('data-pl-path') ?? '',
    message: messageOf(excessMm, isLabel, offset),
  }));
}

function outside(excess: Excess): boolean {
  return Object.values(excess).some((value) => value > TOLERANCE_MM);
}

function transparentBody(element: HTMLElement): boolean {
  return (
    element.getAttribute('data-pl-path') === '/body' &&
    !element.style.backgroundColor &&
    !element.querySelector(':scope > .pl-box__stroke')
  );
}

function isComponent(element: HTMLElement): boolean {
  const path = element.getAttribute('data-pl-path') ?? '';
  return COMPONENT_PATH.test(path) && !element.classList.contains(LINE_SHAPE_CLASS);
}

/**
 * 画面で拡大・縮小して見せている帳票では、getBoundingClientRect の長さも拡大・縮小される。作例の画面は CSS の
 * zoom、帳票プレビュー（tools/form-preview）は transform の scale で拡大するので、どちらにも効くように、
 * 拡大する前の長さ（offsetWidth。zoom も transform も含まない）との比で割って、用紙の上の mm に戻す。
 * 大きさを持たない環境（テストの happy-dom など）では、拡大しないとみなす。
 */
function scaleOf(area: HTMLElement, areaRect: DOMRect): number {
  return area.offsetWidth > 0 && areaRect.width > 0 ? areaRect.width / area.offsetWidth : 1;
}

function excessOf(rect: DOMRect, area: Pick<DOMRect, keyof Excess>, mmPerPx: number): Excess {
  return {
    top: (area.top - rect.top) * mmPerPx,
    bottom: (rect.bottom - area.bottom) * mmPerPx,
    left: (area.left - rect.left) * mmPerPx,
    right: (rect.right - area.right) * mmPerPx,
  };
}

/** はみ出した部品のうち、中にはみ出した部品を持たないもの。 */
function innermost(overflows: readonly Overflow[]): Overflow[] {
  return overflows.filter(
    ({ element }) =>
      !overflows.some((other) => other.element !== element && element.contains(other.element)),
  );
}

const SIDE_NAMES: Readonly<Record<keyof Excess, string>> = {
  top: '上',
  bottom: '下',
  left: '左',
  right: '右',
};

/** Java の描画（PageBounds）と同じ文。長さは 0.1mm 単位に丸める。 */
function messageOf(excessMm: Excess, isLabel: boolean, offset: boolean): string {
  const sides = (Object.keys(SIDE_NAMES) as (keyof Excess)[])
    .filter((side) => excessMm[side] > TOLERANCE_MM)
    .map((side) => `${SIDE_NAMES[side]}に約 ${Math.round(excessMm[side] * 10) / 10}mm`);
  if (offset)
    return `印字位置補正により用紙の${sides.join('・')} はみ出しています。補正値を確認してください`;
  const area = isLabel ? 'ラベル1面' : '用紙の描ける領域';
  return `${area}から、${sides.join('・')} はみ出しています。はみ出した部分は印刷されません`;
}
