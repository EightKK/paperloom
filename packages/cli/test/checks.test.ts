import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { checkTests, type RenderResult } from '../src/checks.mjs';
import { loadFormTests } from '../src/lib/form-tests.mjs';
import { readBaseline } from '../src/lib/baselines.mjs';
import { checkStep, emptyStep } from '../src/report.mjs';

const SAMPLES = fileURLToPath(new URL('../../../samples/', import.meta.url));

/**
 * 承認済みの描画結果を、今描いた結果として使う。ブラウザの記録は、内容が流れる帳票と同じように、ページ数を
 * 測れなかったものにする。
 */
async function renderedFlowForm(renderers: readonly string[]): Promise<RenderResult[]> {
  const tests = await salesLedgerTests();
  const { form, version, dataset } = tests[0]!.test;
  const name = `${form}-v${version}-${dataset}`;
  const baseline = await readBaseline(`${SAMPLES}baselines/${name}`);
  if (baseline === undefined) throw new Error(`${name} の基準がありません`);
  const traces = baseline.traces
    .filter(({ renderer }) => renderers.includes(renderer))
    .map((trace) => (trace.renderer === 'browser' ? { ...trace, pageCount: null } : trace));
  return [{ name, status: 'passed', baseline: { ...baseline, traces } }];
}

function salesLedgerTests() {
  return loadFormTests(`${SAMPLES}tests`, `${SAMPLES}catalog.json`, ['salesLedger']);
}

describe('checkTests', () => {
  it('ブラウザで測れない検査を、Java の記録で確かめていれば合格にする', async () => {
    const [result] = checkTests(
      await salesLedgerTests(),
      await renderedFlowForm(['browser', 'java']),
      false,
    );
    expect(result?.status).toBe('passed');
    expect(result?.notes?.[0]).toContain('Java だけで確かめた検査');
  });

  it('ブラウザだけで描いて、確かめていない検査が残れば、合格にしない', async () => {
    const [result] = checkTests(
      await salesLedgerTests(),
      await renderedFlowForm(['browser']),
      false,
    );
    expect(result?.status).toBe('failed');
    expect(result?.reason).toContain('renderers に java を加えてください');
  });

  it('描けなかった帳票は、実行していないものとして理由を付ける', async () => {
    const [result] = checkTests(await salesLedgerTests(), [], false);
    expect(result).toMatchObject({ status: 'notRun' });
    expect(result?.reason).toContain('描けませんでした');
  });

  it('値の表示を指定しなければ、印字データの値を結果に出さない', async () => {
    const tests = await salesLedgerTests();
    const rendered = await renderedFlowForm(['java']);
    const withValue = tests.map((testCase) => ({
      ...testCase,
      test: {
        ...testCase.test,
        assertions: testCase.test.assertions.map((assertion) =>
          assertion.text === undefined ? assertion : { ...assertion, text: 'SECRET' },
        ),
      },
    }));
    const text = JSON.stringify(checkTests(withValue, rendered, false));
    expect(JSON.stringify(checkTests(withValue, rendered, true))).toContain('SECRET');
    expect(text).not.toContain('SECRET');
  });
});

describe('検査の集計', () => {
  it('実行していないものを、合格に数えない', () => {
    const step = checkStep('render', [
      { name: 'a', status: 'passed' },
      { name: 'b', status: 'notRun', reason: '帳票定義にエラーがあります' },
    ]);
    expect(step.status).toBe('notRun');
    expect(step.counts).toEqual({ total: 2, passed: 1, failed: 0, notRun: 1 });
  });

  it('設定にない検査は、件数を 0 にして区別する', () => {
    expect(emptyStep('diff', 'notConfigured', '設定に baselines がありません')).toMatchObject({
      status: 'notConfigured',
      counts: { total: 0, passed: 0 },
    });
  });
});

it('JSON Schema の写しが、設定の定義と同じ', async () => {
  const { buildConfigJsonSchema } = await import('../src/config.mjs');
  const file = new URL('../../../schema/cli-config.schema.json', import.meta.url);
  expect(JSON.parse(readFileSync(file, 'utf8'))).toEqual(
    JSON.parse(JSON.stringify(buildConfigJsonSchema())),
  );
});
