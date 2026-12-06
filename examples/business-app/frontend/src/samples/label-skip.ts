import type { FormDefinition } from '@paperloom/core';

/**
 * ラベル用紙（labelSheet）の使用済みの面の数を、描画とサーバに渡す値にする。0 以上で、1枚の面の数より少ない整数。
 *
 * 入力欄には負の数や小数も入る。ブラウザの描画（core）は丸めて描くが、サーバは負の数や小数を受け付けない
 * （400 になる）。送る前にそろえて、並べて見比べるときに左右（ブラウザとサーバの PDF）が同じ面から並べるようにする。
 * 上限も、両方の描画と同じく「1枚の面の数 - 1」にそろえる（大きすぎる数はサーバの整数に入らない）。
 *
 * @param value 入力欄の値
 * @param definition 表示している帳票定義。ラベル用紙でなければ 0 を返す
 *
 * @example
 * labelSkipOf(-1, labelSheet); // 0
 * labelSkipOf(2.7, labelSheet); // 2
 */
export function labelSkipOf(value: number, definition: FormDefinition | undefined): number {
  const pagination = definition?.pagination;
  if (pagination?.mode !== 'labelSheet' || !Number.isFinite(value)) return 0;
  const lastSlot = pagination.columns * pagination.rows - 1;
  return Math.min(Math.max(Math.trunc(value), 0), lastSlot);
}
