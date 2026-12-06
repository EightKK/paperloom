import { describe, expect, it } from 'vitest';
import { formatIssueReport } from '../src/cli/format-issue-report.js';

describe('formatIssueReport', () => {
  it('件数と、1件1行の内容を出す', () => {
    const text = formatIssueReport([
      {
        file: 'label.json',
        issues: [
          {
            severity: 'error',
            code: 'layout.out_of_bounds',
            path: '/body/children/0',
            message: 'はみ出しています',
          },
          {
            severity: 'warning',
            code: 'data.unknown_field',
            path: '/values/x',
            message: '不明な項目',
          },
        ],
      },
      { file: 'ok.json', issues: [] },
    ]);
    expect(text).toBe(
      [
        'label.json：エラー 1 件、警告 1 件',
        '  エラー layout.out_of_bounds  /body/children/0  はみ出しています',
        '  警告   data.unknown_field  /values/x  不明な項目',
        '',
        'ok.json：問題はありません',
        '',
        '合計：2 ファイルを検証、エラー 1 件、警告 1 件',
      ].join('\n'),
    );
  });
});
