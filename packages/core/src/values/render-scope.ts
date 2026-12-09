import type { Condition } from '../definition/condition.js';
import type { Row, ScalarValue } from '../definition/form-data.js';
import type { RunningTotals } from './running-totals.js';

/**
 * 1ページを描くときに参照できる値の集まり。ページ分割（paginate.ts）が作り、描画側に渡す。
 */
export interface RenderScope {
  readonly values: Readonly<Record<string, ScalarValue>>;
  readonly lists: Readonly<Record<string, readonly Row[]>>;
  /** 帳票定義の texts（名前を付けた文言）。 */
  readonly texts: Readonly<Record<string, string>>;
  /** まとめて印刷するときの、何件目か（1から）と全件数。 */
  readonly record: { readonly number: number; readonly count: number };
  /**
   * ライブラリがページを分ける帳票（single・fixedRows・labelSheet）でだけ設定される。labelSheet では用紙の何枚目か。
   * flow では改ページをブラウザが行うので undefined。
   */
  readonly page: PageScope | undefined;
  /** 複写式（copies）の帳票で、いま描いている部。copies がなければ undefined。 */
  readonly copy?: CopyScope | undefined;
  /**
   * 一覧の名前と、その一覧の明細の行の条件（inputs.lists の detailWhen）。
   * 条件のある一覧は、満たす行だけを合計と件数に数える。
   */
  readonly detailWhen?: Readonly<Record<string, Condition>> | undefined;
  /**
   * 合計（$list.<一覧>.sum）と繰越（$page.carriedSum）に使う累計。paginate が1回の呼び出しに1つ作り、
   * すべてのページで共有する。なければ、参照のたびに行を足し直す（結果は同じ）。
   */
  readonly runningTotals?: RunningTotals | undefined;
}

export interface CopyScope {
  readonly id: string;
  readonly label: string;
  /** 何部目か（1から）。 */
  readonly number: number;
  readonly count: number;
}

export interface PageScope {
  readonly number: number;
  readonly count: number;
  /** fixedRows のとき、ページに分けた一覧の名前。 */
  readonly list: string | undefined;
  /** このページに描く行。 */
  readonly rows: readonly Row[];
  /** このページの最初の行が、一覧全体の何番目か（0から）。繰越の計算に使う。 */
  readonly firstRowIndex: number;
}
