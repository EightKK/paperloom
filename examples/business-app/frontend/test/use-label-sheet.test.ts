import type { FormData, FormDefinition, Issue } from '@paperloom/core';
import { printDocument } from '@paperloom/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, ref, shallowRef, type EffectScope } from 'vue';
import type { ShipmentLabels } from '../src/api/types.js';
import { useLabelSheet } from '../src/labels/use-label-sheet.js';

/**
 * 得意先ラベルの1つの帳票の表示と印刷。印刷できるのは、今の出荷の読み込みが終わり、表示している帳票の
 * 描画が終わり、検証と描画にエラーがないときだけ。印刷画面を開けなくても、例外を残さない。
 */

// @paperloom/vue と forms-source は画面（document・.vue）を使うので、node で動かすこのテストでは置き換える。
vi.mock(import('@paperloom/vue'), () => ({ printDocument: vi.fn() }));
vi.mock(import('../src/forms-source.js'), () => ({
  checkDefinitionJson: (json: unknown) => {
    if (json === 'broken') throw new Error('帳票定義に誤りがあります：用紙がありません');
    return json as FormDefinition;
  },
  checkRecords: (_definition: FormDefinition, records: readonly FormData[]) => ({
    records,
    issues: records.some((record) => record.values?.['broken'] === true) ? [DATA_ERROR] : [],
  }),
}));

const WARNING: Issue = {
  severity: 'warning',
  code: 'render.text_overflow',
  path: '/layout/0',
  message: '文字が枠からはみ出しています',
};
const RENDER_ERROR: Issue = { ...WARNING, severity: 'error' };
const DATA_ERROR: Issue = {
  severity: 'error',
  code: 'data.missing_required',
  path: '/0/values/itemCode',
  message: '必須の項目がありません',
};

interface GroupSpec {
  readonly definition: unknown;
  readonly records?: FormData[];
}

function labelsWith(...groups: GroupSpec[]): ShipmentLabels {
  return {
    shipmentNo: 'S-A',
    labels: [],
    reads: {},
    groups: groups.map((group, index) => ({
      formId: `form${index}`,
      version: 1,
      title: `帳票${index}`,
      definition: group.definition,
      records: group.records ?? [{ values: {} }],
    })),
  };
}

let scope: EffectScope;

beforeEach(() => {
  scope = effectScope();
  vi.mocked(printDocument).mockReset();
});

afterEach(() => scope.stop());

function sheetOf(labels: ShipmentLabels) {
  const current = shallowRef(labels);
  const isLatest = ref(true);
  const sheet = scope.run(() => useLabelSheet(current, isLatest));
  if (sheet === undefined) throw new Error('useLabelSheet を作れません');
  return { sheet, current, isLatest };
}

describe('印刷できるとき', () => {
  it('描画が終わるまでは印刷できない', () => {
    const { sheet } = sheetOf(labelsWith({ definition: { id: 'a' } }));
    expect(sheet.canPrint.value).toBe(false);
    sheet.onRendered.value([WARNING]);
    expect(sheet.canPrint.value).toBe(true);
    expect(sheet.issues.value).toEqual([WARNING]);
  });

  it('印字データか描画にエラーがあれば印刷できない', () => {
    const data = sheetOf(
      labelsWith({ definition: { id: 'a' }, records: [{ values: { broken: true } }] }),
    );
    data.sheet.onRendered.value([]);
    expect(data.sheet.canPrint.value).toBe(false);
    const rendered = sheetOf(labelsWith({ definition: { id: 'a' } }));
    rendered.sheet.onRendered.value([RENDER_ERROR]);
    expect(rendered.sheet.canPrint.value).toBe(false);
  });

  it('帳票定義に誤りがあれば、理由を出して印刷できない', () => {
    const { sheet } = sheetOf(labelsWith({ definition: 'broken' }));
    expect(sheet.prepared.value?.error).toBe('帳票定義に誤りがあります：用紙がありません');
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(false);
  });

  it('出荷のラベルを読み込んでいるあいだは印刷できない', () => {
    const { sheet, isLatest } = sheetOf(labelsWith({ definition: { id: 'a' } }));
    sheet.onRendered.value([]);
    isLatest.value = false;
    expect(sheet.canPrint.value).toBe(false);
  });

  it('帳票を切り替えたら、切り替えた帳票の描画が終わるまで印刷できない', () => {
    const { sheet } = sheetOf(labelsWith({ definition: { id: 'a' } }, { definition: { id: 'b' } }));
    const renderedA = sheet.onRendered.value;
    sheet.groupIndex.value = 1;
    // 前の帳票の描画の完了があとから届いても、切り替えた帳票の完了として扱わない。
    renderedA([]);
    expect(sheet.canPrint.value).toBe(false);
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(true);
  });

  it('ラベルを読み直したら、新しいラベルの描画が終わるまで印刷できない', async () => {
    const { sheet, current } = sheetOf(
      labelsWith({ definition: { id: 'a' } }, { definition: { id: 'b' } }),
    );
    sheet.groupIndex.value = 1;
    sheet.onRendered.value([]);
    current.value = labelsWith({ definition: { id: 'a' } });
    await nextTick();
    // 帳票が減ったら、最初の帳票に戻す。
    expect(sheet.groupIndex.value).toBe(0);
    expect(sheet.canPrint.value).toBe(false);
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(true);
  });
});

describe('印刷', () => {
  it('印刷できないときは、印刷画面を開かない', async () => {
    const { sheet } = sheetOf(labelsWith({ definition: { id: 'a' } }));
    await sheet.print();
    expect(printDocument).not.toHaveBeenCalled();
  });

  it('印刷画面を開けなくても、例外を残さずに理由を出す', async () => {
    vi.mocked(printDocument).mockRejectedValue(new Error('印刷する帳票が見つかりません'));
    const { sheet } = sheetOf(labelsWith({ definition: { id: 'a' } }));
    sheet.onRendered.value([]);
    await expect(sheet.print()).resolves.toBeUndefined();
    expect(sheet.printError.value).toBe('印刷する帳票が見つかりません');
    vi.mocked(printDocument).mockResolvedValue();
    await sheet.print();
    expect(sheet.printError.value).toBe('');
  });
});
