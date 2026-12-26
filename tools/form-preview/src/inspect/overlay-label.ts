import type { ComponentSummary, ContentSummary } from './describe-component.js';
import { formatCapacityShort, type TextCapacity } from './text-capacity.js';

/**
 * 帳票に重ねる枠の、色分けと札（ラベル）の文言を決める。
 */

/** 枠の色分け。差し込む値・固定の文言・その他の中身・入れ物・図形に分ける。 */
export type OverlayKind =
  'field' | 'fixed' | 'barcode' | 'image' | 'table' | 'cell' | 'container' | 'shape';

export function overlayKindOf(summary: ComponentSummary): OverlayKind {
  switch (summary.type) {
    case 'text':
      return summary.content.kind === 'field' ? 'field' : 'fixed';
    case 'barcode':
      return 'barcode';
    case 'image':
      return 'image';
    case 'table':
    case 'fixedTable':
      return 'table';
    case 'cell':
    case 'headerCell':
    case 'groupHeader':
      return 'cell';
    case 'box':
    case 'stack':
    case 'row':
      return 'container';
    default:
      return 'shape';
  }
}

/** 入れ物と図形は、中身の枠と重なって見づらいので、指定したときだけ枠を出す。 */
export function isStructural(kind: OverlayKind): boolean {
  return kind === 'container' || kind === 'shape';
}

/**
 * 札をいつも出す部品か。差し込む値（文字・バーコード）だけにする。
 * 固定の見出しや画像にも札を付けると、縮小したときに隣の札と重なって読めなくなるため、
 * それ以外の札はマウスを載せたときと選んだときだけ出す。
 */
export function isLabelAlwaysShown(kind: OverlayKind): boolean {
  return kind === 'field' || kind === 'barcode';
}

/** 長い固定の文言を札に出すときの最大の長さ。 */
const FIXED_TEXT_PREVIEW = 8;

/** 部品が何を表示するかの短い名前（項目名、固定の文言、部品の種類）。 */
export function contentNameOf(summary: ComponentSummary): string {
  return contentName(summary.content, summary.typeLabel);
}

function contentName(content: ContentSummary, typeLabel: string): string {
  switch (content.kind) {
    case 'field':
      return content.label;
    case 'text': {
      const text = content.text.replace(/\s+/g, ' ');
      return text.length > FIXED_TEXT_PREVIEW
        ? `「${text.slice(0, FIXED_TEXT_PREVIEW)}…」`
        : `「${text}」`;
    }
    case 'image':
      return `画像 ${content.src}`;
    case 'none':
      return typeLabel;
  }
}

/** 枠の札の文言。項目名と、指定があれば入る文字数の目安。 */
export function overlayLabelOf(
  summary: ComponentSummary,
  capacity: TextCapacity | undefined,
  showsCapacity: boolean,
): string {
  const name = contentNameOf(summary);
  return showsCapacity && capacity !== undefined
    ? `${name} ${formatCapacityShort(capacity)}`
    : name;
}
