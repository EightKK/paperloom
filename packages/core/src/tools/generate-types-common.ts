import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec, ListSpec } from '../definition/inputs.js';

/**
 * 印字データの型の生成（TypeScript・Java）で共通に使う部品。
 */

/** 型の名前の元。帳票の id の先頭を大文字にする（deliveryNote → DeliveryNote）。 */
export function pascalCaseOf(identifier: string): string {
  return identifier.charAt(0).toUpperCase() + identifier.slice(1);
}

/** コメントの中で改行として扱われる文字（CR・LF は両方の言語、U+2028・U+2029 は JavaScript）。 */
const LINE_BREAKS = /\r\n|[\r\n\u2028\u2029]/gu;

/**
 * 帳票定義の自由な文（title・label・description）を、生成するコードのコメントに入れられる形にする。
 * - 改行は空白にする。// のコメントの中の改行は、その後ろをコードにしてしまう
 * - \ は \\ にする。Java はコメントの中でも \u の並びを文字に置き換えてから読むので、C:\users のような文で
 *   コンパイルできなくなり、\u000a は改行になる（\ が偶数個続いた後の u は置き換えない）
 * - コメントの終わり（* と /）は * と \/ にする（\ を重ねた後に置き換える）。ブロックコメントを途中で閉じない
 *
 * @example commentTextOf('C:\\users\n2行目') // 'C:\\\\users 2行目'（JavaScript の文字列の書き方）
 */
function commentTextOf(text: string): string {
  return text.replace(LINE_BREAKS, ' ').replaceAll('\\', '\\\\').replaceAll('*/', '*\\/');
}

/** 項目の説明（日本語名・必須・上限・下限・説明）。コメントに入れられる形にしてある。 */
export function describeField(spec: FieldSpec, key: string): string {
  const parts = [spec.label ?? key];
  if (spec.required === true) parts.push('必須');
  if (spec.type === 'date') parts.push('YYYY-MM-DD');
  if (spec.type === 'datetime') parts.push('YYYY-MM-DDTHH:mm[:ss]');
  if (spec.type === 'time') parts.push('HH:mm[:ss]');
  if (spec.type === 'string' && spec.maxLength !== undefined)
    parts.push(`${spec.maxLength} 文字まで`);
  if (spec.type === 'number' && (spec.min !== undefined || spec.max !== undefined)) {
    parts.push(`${spec.min ?? ''}〜${spec.max ?? ''}`);
  }
  const head = parts.join('・');
  return commentTextOf(spec.description === undefined ? head : `${head}。${spec.description}`);
}

/** 一覧の名前（label がなければ一覧のキー）。コメントに入れられる形にしてある。 */
export function listLabelOf(spec: ListSpec, list: string): string {
  return commentTextOf(spec.label ?? list);
}

/** 帳票の名前（title）。コメントに入れられる形にしてある。 */
export function titleOf(definition: FormDefinition): string {
  return commentTextOf(definition.title);
}

export function headerOf(definition: FormDefinition, comment: string): string {
  return `${comment} npm run generate-types が、帳票定義「${titleOf(definition)}」（${definition.id} 第${definition.version}版）の inputs から作った型。手で直さない。`;
}

/**
 * 同じ場所（同じファイルの型・同じ record の部品）の中で、ほかと重ならない名前にする。
 * 使えない名前や、すでに使った名前と重なったら、重ならなくなるまで後ろに _ を付ける。
 * 一覧の名前は先頭の大文字・小文字だけが違ってもよい（item と Item）ので、型の名前が重なることがある。
 *
 * @param used この場所で使った名前。決めた名前を足す
 * @param reserved 使えない名前（予約語など）
 */
export function uniqueName(
  name: string,
  used: Set<string>,
  reserved: ReadonlySet<string> = new Set(),
): string {
  let candidate = reserved.has(name) ? `${name}_` : name;
  while (used.has(candidate)) candidate += '_';
  used.add(candidate);
  return candidate;
}

/** 一覧ごとの、1行の型の名前（接頭の名前 + 一覧の名前 + Row）。重なる名前は uniqueName で分ける。 */
export function rowTypeNamesOf(
  prefix: string,
  lists: readonly string[],
): ReadonlyMap<string, string> {
  const used = new Set<string>();
  return new Map(
    lists.map((list) => [list, uniqueName(`${prefix}${pascalCaseOf(list)}Row`, used)]),
  );
}
