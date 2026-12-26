import type { PAGE_BREAK_REASONS, RenderPage, RenderScope, TracePageBreak } from '@paperloom/core';
import { VUE_DOM } from './vue-dom.js';

/**
 * 描いた部品が、何ページ目・何件目・どの部・どの面・何行目のものか。同じ部品は何度も描かれるので、場所
 * （path）だけでは、どれを選んだのかを区別できない。
 */
export interface ItemPosition {
  /** 画面に描いた用紙の何枚目か（1 から）。 */
  readonly sheetNumber: number;
  /** 印刷したときの何ページ目か。flow の帳票は印刷のときに決まるので null。 */
  readonly page: number | null;
  /** 印字データの何件目か（1 から）。 */
  readonly recordNumber: number;
  readonly recordCount: number;
  /** 複写式の帳票の部。 */
  readonly copy: { readonly id: string; readonly label: string } | undefined;
  /** ラベル用紙の何番目の面か（0 から。使用済みの面も数える）。 */
  readonly slotIndex: number | undefined;
  /** 表の行のセルで、一覧の何行目か（0 から）。 */
  readonly rowIndex: number | undefined;
}

/** 描いた範囲（用紙か、ラベル用紙の1面）の位置と、その範囲で最初の行の番号。 */
export interface AreaPosition {
  readonly position: ItemPosition;
  readonly firstRowIndex: number;
}

/**
 * 描いた用紙とラベルの要素ごとに、位置を求める。
 *
 * @param pages 描いたのと同じ帳票定義・印字データから作ったページ（sheets と同じ数・同じ順）
 * @param isPaged ページの大きさが決まる帳票か
 */
export function areaPositionsOf(
  sheets: readonly Element[],
  pages: readonly RenderPage[],
  isPaged: boolean,
): Map<Element, AreaPosition> {
  return new Map(
    sheets.flatMap((sheet, index): [Element, AreaPosition][] => {
      const page = pages[index];
      if (page === undefined) return [];
      const areaOf = (scope: RenderScope, slotIndex?: number): AreaPosition => ({
        position: {
          sheetNumber: index + 1,
          page: isPaged ? index + 1 : null,
          recordNumber: scope.record.number,
          recordCount: scope.record.count,
          copy:
            scope.copy === undefined ? undefined : { id: scope.copy.id, label: scope.copy.label },
          slotIndex,
          rowIndex: undefined,
        },
        firstRowIndex: scope.page?.firstRowIndex ?? 0,
      });
      const labels = Array.from(sheet.querySelectorAll(VUE_DOM.label));
      return [
        // ラベル用紙の1枚には複数の件が載るので、用紙の位置には件と部を含めない。
        [sheet, page.labels === undefined ? areaOf(page.scope) : sheetOfLabels(index)],
        ...(page.labels ?? []).flatMap((label, labelIndex): [Element, AreaPosition][] => {
          const element = labels[labelIndex];
          return element === undefined ? [] : [[element, areaOf(label.scope, label.slotIndex)]];
        }),
      ];
    }),
  );
}

function sheetOfLabels(index: number): AreaPosition {
  const position = {
    sheetNumber: index + 1,
    page: index + 1,
    recordNumber: 1,
    recordCount: 1,
    copy: undefined,
    slotIndex: undefined,
    rowIndex: undefined,
  };
  return { position, firstRowIndex: 0 };
}

/**
 * 描いた部品1つを表す名前。描き直しても、同じ場所・同じ行のものは同じ名前になる。
 *
 * @example positionKeyOf('/body/children/0', position) // '1|0||||/body/children/0'
 */
export function positionKeyOf(
  path: string,
  position: Pick<ItemPosition, 'page' | 'recordNumber' | 'copy' | 'slotIndex' | 'rowIndex'>,
): string {
  const { page, recordNumber, copy, slotIndex, rowIndex } = position;
  return [page ?? '', recordNumber, copy?.id ?? '', slotIndex ?? '', rowIndex ?? '', path].join(
    '|',
  );
}

/** ページを除いて、同じ件・部・面・行のものか。行が増えて後のページへずれたものを、同じものとみなす。 */
export function isSamePrintedPlace(left: ItemPosition, right: ItemPosition): boolean {
  return (
    left.recordNumber === right.recordNumber &&
    left.copy?.id === right.copy?.id &&
    left.slotIndex === right.slotIndex &&
    left.rowIndex === right.rowIndex
  );
}

/**
 * 位置を画面に出す文。1つしかないもの（1件だけの印字データなど）は書かない。
 *
 * @returns 位置を区別するものが何もなければ空の文字
 * @example positionLabelOf(position) // '2ページ目・受領書・12行目'
 */
export function positionLabelOf(position: ItemPosition): string {
  const { page, recordNumber, recordCount, copy, slotIndex, rowIndex } = position;
  return [
    ...(page === null ? [] : [`${page}ページ目`]),
    ...(recordCount > 1 ? [`${recordNumber}件目`] : []),
    ...(copy === undefined ? [] : [copy.label]),
    ...(slotIndex === undefined ? [] : [`${slotIndex + 1}番目の面`]),
    ...(rowIndex === undefined ? [] : [`${rowIndex + 1}行目`]),
  ].join('・');
}

const BREAK_REASON_LABELS: Readonly<Record<(typeof PAGE_BREAK_REASONS)[number], string>> = {
  record: '次の件の印字データ',
  copy: '次の部',
  rowsPerPage: '1ページの行数を超えた',
  sheetFull: 'ラベル用紙の面を使い切った',
  noSpace: '残りの高さに入らない',
  tallContent: '1ページより高い部品の続き',
  spacer: '空白がページの境を越えた',
  forced: '表の改ページの指定',
};

/** 改ページの理由を画面に出す文。 */
export function breakReasonLabelOf(reason: TracePageBreak['reason']): string {
  return BREAK_REASON_LABELS[reason];
}
