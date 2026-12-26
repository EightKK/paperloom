import { ISSUE_CODES, type Issue, type IssueCode } from '@paperloom/core';
import { MM_PER_PX } from '../layout/css-units.js';
import { isOverflowing, TOLERANCE_PX } from './measure-overflow.js';
import { collectPageOverflows } from './page-overflow.js';
import { collectTallTableRows } from './table-row-height.js';

/**
 * 描画した帳票を調べ、画面で分かる問題を検証結果（Issue）として返す。
 * - render.text_overflow：文字が枠に収まっていない（縮小の下限でも収まらない場合を含む）
 * - render.row_overflow：row の子が row の幅に収まらず、右端が切れる
 * - render.barcode_invalid / render.asset_missing：部品が描けなかった（要素の属性で知らせる）
 * - render.page_overflow：大きさの決まった帳票で、部品が描ける領域（ラベル用紙では1面）からはみ出した（page-overflow.ts）
 * - render.row_too_tall：改ページの指定がある表の行が、1行だけで1ページに収まらない（table-row-height.ts）
 *
 * 同じ部品の同じ問題は、ページやデータが違っても1件にまとめる。
 */

/**
 * 描画した要素に部品が付ける属性。部品の位置（JSON Pointer）は data-pl-path、はみ出しを確かめる要素は
 * data-pl-check="overflow"、描けなかった部品は data-pl-error-code・data-pl-error-message（ErrorPlaceholder.vue）。
 */
const PATH_ATTRIBUTE = 'data-pl-path';
const CHECK_ATTRIBUTE = 'data-pl-check';
const ERROR_CODE_ATTRIBUTE = 'data-pl-error-code';
const ERROR_MESSAGE_ATTRIBUTE = 'data-pl-error-message';

/** 枠からのはみ出しを確かめる要素に付ける値。overflow-width は、高さを決めない shrink の文字（TextNode.vue）。 */
const CHECK_OVERFLOW = ['overflow', 'overflow-width'];

/** はみ出した文字をメッセージに含めるときの最大の長さ。 */
const PREVIEW_LENGTH = 20;

export function collectDiagnostics(root: HTMLElement): Issue[] {
  const issues = [
    ...collectOverflows(root),
    ...collectRowOverflows(root),
    ...collectErrors(root),
    ...collectPageOverflows(root),
    ...collectTallTableRows(root),
  ];
  return uniqueIssues(issues);
}

function collectOverflows(root: HTMLElement): Issue[] {
  const containers = Array.from(
    root.querySelectorAll<HTMLElement>(
      CHECK_OVERFLOW.map((value) => `[${CHECK_ATTRIBUTE}="${value}"]`).join(', '),
    ),
  );
  return containers.flatMap((container) => {
    const content = container.firstElementChild;
    if (!(content instanceof HTMLElement) || !isOverflowing(container, content)) {
      return [];
    }
    const text = (content.textContent ?? '').trim();
    const preview = text.length > PREVIEW_LENGTH ? `${text.slice(0, PREVIEW_LENGTH)}…` : text;
    return [
      {
        severity: 'warning',
        code: 'render.text_overflow',
        path: pathOf(container),
        message: `文字が枠に収まっていません：「${preview}」`,
      } satisfies Issue,
    ];
  });
}

function collectRowOverflows(root: HTMLElement): Issue[] {
  const rows = Array.from(root.querySelectorAll<HTMLElement>('.pl-row'));
  return rows.flatMap((row) => {
    const excessPx = row.scrollWidth - row.clientWidth;
    if (excessPx <= TOLERANCE_PX) {
      return [];
    }
    const excessMm = Math.round(excessPx * MM_PER_PX * 10) / 10;
    return [
      {
        severity: 'warning',
        code: 'render.row_overflow',
        path: pathOf(row),
        message: `row の中の部品が row の幅に収まらず、右端が約 ${excessMm}mm はみ出しています。widthMm の合計と gapMm を見直してください`,
      } satisfies Issue,
    ];
  });
}

function collectErrors(root: HTMLElement): Issue[] {
  const elements = Array.from(root.querySelectorAll<HTMLElement>(`[${ERROR_CODE_ATTRIBUTE}]`));
  return elements.flatMap((element) => {
    const code = element.getAttribute(ERROR_CODE_ATTRIBUTE) ?? '';
    if (!isIssueCode(code)) {
      return [];
    }
    return [
      {
        severity: 'error',
        code,
        path: pathOf(element),
        message: element.getAttribute(ERROR_MESSAGE_ATTRIBUTE) ?? '',
      } satisfies Issue,
    ];
  });
}

function pathOf(element: HTMLElement): string {
  return element.closest(`[${PATH_ATTRIBUTE}]`)?.getAttribute(PATH_ATTRIBUTE) ?? '';
}

function isIssueCode(code: string): code is IssueCode {
  return (ISSUE_CODES as readonly string[]).includes(code);
}

/**
 * 同じ部品（path）の同じ問題（code）は、最初の1件だけを残す。
 * メッセージははみ出した文字や長さを含み、ページや行ごとに違うので、まとめる鍵に含めない
 * （含めると、固定行数の表の列のはみ出しが行の数だけ並ぶ）。
 */
function uniqueIssues(issues: readonly Issue[]): Issue[] {
  const seen = new Set<string>();
  return issues.filter((issue) => {
    const key = `${issue.code}\u0000${issue.path}`;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}
