import {
  validateDefinition,
  type RenderTrace,
  type TraceEntry,
  type ValidSampleCase,
} from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { flowDefinition } from '../../core/test/fixtures.js';
import { judgeTrace } from '../src/lib/sample-judge.mjs';
import { createPool } from '../src/lib/sample-renderer.mjs';

const TABLE = '/body/children/1';

function definitionOf() {
  const input = structuredClone(flowDefinition) as Record<string, any>;
  input.inputs.values.name = { type: 'string', maxLength: 5 };
  input.body.children.push({ type: 'text', field: 'name', heightMm: 5 });
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const sample: ValidSampleCase = {
  id: 'rows-2',
  rule: 'rows',
  description: '',
  records: [{ lists: { lines: [{ name: 'a' }, { name: 'b' }] } }],
  labelSkip: 0,
  expectedPages: undefined,
};

function entry(part: Partial<TraceEntry>): TraceEntry {
  return { path: '/body', type: 'text', page: 1, recordIndex: 0, visible: true, ...part };
}
const table = entry({ path: TABLE, type: 'table' });
const cell = (rowIndex: number, part: Partial<TraceEntry> = {}) =>
  entry({ path: `${TABLE}/columns/0`, type: 'cell', rowIndex, sourceField: 'name', ...part });

function traceOf(entries: TraceEntry[], part: Partial<RenderTrace> = {}): RenderTrace {
  return {
    ...{ traceVersion: 1, renderer: 'java', formId: 'testFlow', formVersion: 1, jobIndex: 0 },
    ...{ includesValues: true, pageCount: 1, pageBreaks: [], entries, ...part },
  };
}

const judge = (trace: RenderTrace, item = sample) =>
  judgeTrace(definitionOf(), item, trace).map(({ isFailure, message }) => [isFailure, message]);

describe('描いた試験データの判定', () => {
  it('すべての行を1回ずつ描いていれば合格にする（続きのページの分は数えない）', () => {
    expect(
      judge(traceOf([table, cell(0), cell(1), cell(1, { page: 2, continued: true })])),
    ).toEqual([]);
  });

  it.each([
    ['欠けた行', [cell(0)]],
    ['2回描いた行', [cell(0), cell(1), cell(1)]],
    ['別の行で数だけ合うもの', [cell(0), cell(0)]],
  ])('%s を不合格にする', (_, cells) => {
    expect(judge(traceOf([table, ...cells]))).toEqual([
      [true, expect.stringContaining('行を1回ずつ描いていません')],
    ]);
  });

  it('想定とページ数が違えば不合格にする', () => {
    const trace = traceOf([table, cell(0), cell(1)]);
    expect(judge(trace, { ...sample, expectedPages: 2 })).toEqual([
      [true, 'ページ数が違います（想定 2、実際 1）'],
    ]);
  });

  it('はみ出しは、上限を決めた項目と固定の文言だけを不合格にする', () => {
    const overflowMm = { width: 3, height: 0 };
    const rows = [table, cell(0), cell(1)];
    const results = [
      entry({ path: '/body/children/3', sourceField: 'name', overflowMm }),
      entry({ path: '/body/children/0', sourceField: 'title', overflowMm }),
      entry({ path: '/body/children/2', sourceField: '$list.lines.sum.amount', overflowMm }),
      entry({ path: '/body/children/9', overflowMm }),
      entry({ path: '/body/children/9', overflowMm: { width: 0.2, height: 0 } }),
      entry({ path: '/body/children/9', overflowMm: null }),
    ].map((item) => judge(traceOf([...rows, item])).map(([isFailure]) => isFailure));
    expect(results).toEqual([[true], [false], [false], [true], [], [true]]);
  });

  it('1ページに収まらない部品は、知らせるだけにする。表の行の続きは知らせない', () => {
    const breakOf = (path: string) =>
      traceOf([table, cell(0), cell(1)], {
        pageBreaks: [{ page: 2, recordIndex: 0, reason: 'tallContent', path }],
      });
    expect(judge(breakOf('/body/children/0'))).toEqual([
      [false, expect.stringContaining('収まらず')],
    ]);
    expect(judge(breakOf(TABLE))).toEqual([]);
  });

  it('同じページに置く指定を守れなかった改ページは、知らせるだけにする', () => {
    const relaxedRules: ('keepTogether' | 'keepWithPrevious')[] = [
      'keepTogether',
      'keepWithPrevious',
    ];
    const trace = traceOf([table, cell(0), cell(1)], {
      pageBreaks: [
        { page: 2, recordIndex: 0, reason: 'noSpace', path: TABLE, rowIndex: 1, relaxedRules },
      ],
    });
    expect(judge(trace)).toEqual([
      [false, expect.stringMatching(/2 行目の前.*keepTogether・keepWithPrevious/)],
    ]);
  });
});

it('同時に動かす数を抑え、途中で失敗しても残りを動かす', async () => {
  const run = createPool([1, 2]);
  let active = 0;
  let most = 0;
  const results = await Promise.allSettled(
    Array.from({ length: 6 }, (_, index) =>
      run(async () => {
        active += 1;
        most = Math.max(most, active);
        await new Promise((resolve) => setTimeout(resolve, 1));
        active -= 1;
        if (index === 0) throw new Error('失敗');
        return index;
      }),
    ),
  );
  expect(most).toBe(2);
  expect(results.filter(({ status }) => status === 'fulfilled')).toHaveLength(5);
});
