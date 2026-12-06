import { parseFieldReference } from './field-reference.js';
import { ownValue } from './own-value.js';

/**
 * 表の列の見出しのような、固定の文言として書く項目の扱い。
 * 「$text.名前」と書くと、帳票定義の texts の文言に置き換える。派生定義で言語を変えるときに使う。
 */

/**
 * 「$text.名前」と書かれていれば名前を返す。それ以外の文言なら undefined。
 * 部品の field に書く $text.名前 と同じ文法で読む（field-reference.ts）。
 *
 * @example textNameOf('$text.colQuantity') // 'colQuantity'
 * @example textNameOf('数量') // undefined
 */
export function textNameOf(label: string): string | undefined {
  const reference = parseFieldReference(label);
  return reference?.kind === 'text' ? reference.name : undefined;
}

/**
 * 固定の文言を表示する文字列にする。「$text.名前」なら texts の文言、なければ空にする。
 *
 * @example resolveLabel('$text.colQuantity', { colQuantity: '数量' }) // '数量'
 */
export function resolveLabel(label: string, texts: Readonly<Record<string, string>>): string {
  const name = textNameOf(label);
  return name === undefined ? label : (ownValue(texts, name) ?? '');
}
