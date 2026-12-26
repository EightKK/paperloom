import type { FormData } from '../../definition/form-data.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { ownValue } from '../../values/own-value.js';

/**
 * 帳票定義の数字だけから求めたページ数。描画に使うページ分割（paginate）で求めると、その誤りに気づけないので、
 * ここでは別に計算する。
 *
 * @returns ページ数。flow の帳票は、内容の高さで決まるので undefined
 */
export function expectedPagesOf(
  { pagination, copies }: FormDefinition,
  records: readonly FormData[],
  labelSkip: number,
): number | undefined {
  const parts = copies?.length ?? 1;
  switch (pagination.mode) {
    case 'flow':
      return undefined;
    case 'single':
      return records.length * parts;
    case 'labelSheet':
      return Math.ceil(
        (records.length * parts + labelSkip) / (pagination.columns * pagination.rows),
      );
    case 'fixedRows': {
      const pages = records.map(({ lists }) => {
        const rows = ownValue(lists ?? {}, pagination.list)?.length ?? 0;
        return Math.max(1, Math.ceil(rows / pagination.rowsPerPage));
      });
      return pages.reduce((total, count) => total + count, 0) * parts;
    }
  }
}
