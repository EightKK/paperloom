import { describe, expect, it } from 'vitest';
import {
  checkDefinitionMatchesCatalog,
  ISSUE_CODES,
  resolveDefinition,
  validateCatalog,
  validateDefinition,
  validatePart,
  validateRecords,
  lintDefinition,
  type FormDefinition,
  type Issue,
  type IssueCode,
  type LintOptions,
} from '../src/index.js';
import {
  copy,
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
} from './fixtures.js';

/**
 * すべての検証結果のコードについて、そのコードが出る入力を1つずつ用意する（開発標準 8章）。
 * render.* は画面での計測が必要なので @paperloom/vue のテストで確かめる。
 */

type Mutate = (definition: Record<string, any>) => void;

function definitionIssues(base: object, mutate: Mutate): Issue[] {
  const definition = copy(base) as Record<string, any>;
  mutate(definition);
  return [...validateDefinition(definition).issues];
}

function dataIssues(data: unknown): Issue[] {
  const definition = validateDefinition(labelDefinition);
  if (!definition.ok) throw new Error('fixture の帳票定義が不正です');
  return [...validateRecords(definition.value as FormDefinition, data).issues];
}

/** labelDefinition を書き換えて点検（lint）する。 */
function lintIssues(mutate: Mutate, options: LintOptions = {}): Issue[] {
  const definition = copy(labelDefinition) as Record<string, any>;
  mutate(definition);
  const validated = validateDefinition(definition);
  if (!validated.ok) throw new Error('点検の帳票定義が不正です');
  return lintDefinition(validated.value, options);
}

/** labelDefinition に上限・下限（code は5文字、quantity は0以上、lines は1行）を書いた帳票の印字データの検証。 */
function limitIssues(data: unknown): Issue[] {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.inputs.values.code.maxLength = 5;
  definition.inputs.values.quantity.min = 0;
  definition.inputs.lists = { lines: { fields: {}, maxRows: 1 } };
  const validated = validateDefinition(definition);
  if (!validated.ok) throw new Error('上限・下限の帳票定義が不正です');
  return [...validateRecords(validated.value, data).issues];
}

/** labelDefinition を基にする派生定義。 */
const labelVariant = {
  formatVersion: 1,
  id: 'labelEn',
  version: 1,
  title: 'Label',
  extends: './label-v1.json',
};

async function variantIssues(variant: object, base: unknown): Promise<Issue[]> {
  const result = await resolveDefinition(variant, async () => copy(base));
  return [...result.issues];
}

/** labelDefinition に置く共通部品。 */
const partFile = {
  formatVersion: 1,
  kind: 'part',
  id: 'address',
  version: 1,
  title: '住所',
  fields: { name: { type: 'string' } },
  texts: { honorific: '様' },
  body: { type: 'box', widthMm: 10, heightMm: 5, children: [] as object[] },
};
const partUse = {
  ...{ type: 'part', id: 'shipTo', file: 'address.json', version: 1, fields: { name: 'code' } },
  ...{ xMm: 0, yMm: 0 },
};

/** labelDefinition に共通部品を組み込んだ結果。use は使う場所、form は帳票定義の最上位の項目を差し替える。 */
async function partIssues(use: object, part: object = partFile, form: object = {}) {
  const definition = { ...(copy(labelDefinition) as Record<string, any>), ...form };
  definition.body.children.push({ ...partUse, ...use });
  const result = await resolveDefinition(definition, async (reference) => {
    if (reference === 'none.json') throw new Error('ファイルがありません');
    return copy(part);
  });
  return [...result.issues];
}

const validCatalog = {
  forms: [
    {
      id: 'label',
      title: 'ラベル',
      publishedVersion: 1,
      versions: [{ version: 1, file: 'a.json' }],
    },
  ],
};

const CASES: Record<Exclude<IssueCode, `render.${string}`>, () => Issue[] | Promise<Issue[]>> = {
  'schema.invalid': () => definitionIssues(labelDefinition, (d) => (d.body.children[0].fontPt = 2)),
  'schema.exactly_one_of': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].text = '固定')),
  'layout.not_allowed_here': () =>
    definitionIssues(labelDefinition, (d) => d.body.children.push({ type: 'rule' })),
  'layout.position_required': () =>
    definitionIssues(labelDefinition, (d) => delete d.body.children[0].xMm),
  'layout.position_not_allowed': () =>
    definitionIssues(flowDefinition, (d) => (d.body.children[0].xMm = 5)),
  'layout.size_required': () =>
    definitionIssues(flowDefinition, (d) =>
      d.body.children.push({ type: 'image', src: 'logo.png' }),
    ),
  'layout.weight_outside_row': () =>
    definitionIssues(flowDefinition, (d) => (d.body.children[0].weight = 1)),
  'layout.out_of_bounds': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].xMm = 60)),
  'layout.body_must_be_box': () =>
    definitionIssues(labelDefinition, (d) => (d.body = { type: 'stack', children: [] })),
  'layout.page_break_not_available': () =>
    definitionIssues(flowDefinition, (d) => {
      const table = d.body.children[1];
      table.rowBreaks = [{ when: { field: 'name', equals: '小計' }, rule: 'keepWithPrevious' }];
      d.body.children = [
        { type: 'row', children: [{ type: 'stack', weight: 1, children: [table] }] },
      ];
    }),
  'layout.fixed_table_count': () =>
    definitionIssues(fixedRowsDefinition, (d) => (d.pagination = { mode: 'single' })),
  'layout.fixed_table_source_mismatch': () =>
    definitionIssues(fixedRowsDefinition, (d) => {
      d.inputs.lists.other = { fields: { name: { type: 'string' }, amount: { type: 'number' } } };
      d.body.children[1].source = 'other';
    }),
  'layout.page_number_margin': () =>
    definitionIssues(flowDefinition, (d) => (d.paper.marginMm = 2)),
  'layout.labels_overlap': () =>
    definitionIssues(labelSheetDefinition, (d) => {
      d.pagination.pitchXMm = 60;
    }),
  'layout.flow_not_supported': () =>
    definitionIssues(flowDefinition, (d) => (d.watermark = { text: '再発行' })),
  'layout.background_margin': () =>
    definitionIssues(fixedRowsDefinition, (d) => (d.background = { src: 'base.png' })),
  'layout.module_not_supported': () =>
    definitionIssues(labelDefinition, (definition) => {
      Object.assign(definition.body.children[1], { symbology: 'japanpost', moduleMm: 0.6 });
    }),
  'layout.invalid_column_range': () =>
    definitionIssues(flowDefinition, (d) => {
      d.body.children[1].headerGroups = [[{ fromColumn: 1, toColumn: 99, header: 'まとめ' }]];
    }),
  'layout.column_range_overlap': () =>
    definitionIssues(flowDefinition, (d) => {
      const group = { fromColumn: 1, toColumn: 2, header: 'まとめ' };
      d.body.children[1].headerGroups = [[group, group]];
    }),
  'layout.vertical_text_cells': () =>
    definitionIssues(labelDefinition, (d) => {
      d.body.children[0].writingMode = 'vertical';
      d.body.children[0].cells = { count: 3 };
    }),
  'reference.invalid_syntax': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].field = '$page.unknown')),
  'reference.unknown_field': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].field = 'missing')),
  'reference.unknown_list': () =>
    definitionIssues(flowDefinition, (d) => (d.body.children[1].source = 'missing')),
  'reference.unknown_list_field': () =>
    definitionIssues(flowDefinition, (d) => (d.body.children[1].columns[0].field = 'missing')),
  'reference.not_a_number_field': () =>
    definitionIssues(fixedRowsDefinition, (d) => (d.body.children[2].field = '$page.sum.name')),
  'reference.page_value_not_available': () =>
    definitionIssues(flowDefinition, (d) => (d.body.children[0].field = '$page.number')),
  'reference.copy_value_not_available': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].field = '$copy.label')),
  'reference.unknown_format': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].format = 'missingFormat')),
  'reference.unknown_text': () =>
    definitionIssues(labelDefinition, (d) => (d.body.children[0].field = '$text.missing')),
  'reference.format_type_mismatch': () =>
    definitionIssues(
      labelDefinition,
      (d) => (d.body.children[0].format = { type: 'date', pattern: 'yyyy' }),
    ),
  'reference.duplicate_id': () =>
    definitionIssues(labelDefinition, (d) => {
      d.body.children[0].id = 'same';
      d.body.children[1].id = 'same';
    }),
  'reference.extends_unresolved': () => [...validateDefinition(labelVariant).issues],
  'reference.extends_not_found': async () => {
    const result = await resolveDefinition(labelVariant, () =>
      Promise.reject(new Error('ファイルがありません')),
    );
    return [...result.issues];
  },
  'reference.extends_chain': () => variantIssues(labelVariant, labelVariant),
  'reference.extends_base_invalid': () => {
    const broken = copy(labelDefinition) as Record<string, any>;
    broken.body.children[0].fontPt = 2;
    return variantIssues(labelVariant, broken);
  },
  'reference.unused_override': () =>
    variantIssues({ ...labelVariant, texts: { notInBase: 'x' } }, labelDefinition),
  'reference.unknown_component': () =>
    variantIssues({ ...labelVariant, overrides: { notInBase: { xMm: 1 } } }, labelDefinition),
  'reference.override_not_allowed': () => {
    const base = copy(labelDefinition) as Record<string, any>;
    base.body.children[0].id = 'code';
    return variantIssues({ ...labelVariant, overrides: { code: { src: 'a.png' } } }, base);
  },
  'data.invalid': () => dataIssues({ values: 'not-an-object' }),
  'data.missing_required': () => dataIssues({ values: { quantity: 1 } }),
  'data.type_mismatch': () => dataIssues({ values: { code: 'A', quantity: '10' } }),
  'data.unknown_field': () => dataIssues({ values: { code: 'A', extra: 1 } }),
  'data.too_long': () => limitIssues({ values: { code: 'ABCDEF' } }),
  'data.out_of_range': () => limitIssues({ values: { code: 'A', quantity: -1 } }),
  'data.too_many_rows': () => limitIssues({ values: { code: 'A' }, lists: { lines: [{}, {}] } }),
  'data.unknown_list': () => dataIssues({ values: { code: 'A' }, lists: { extra: [] } }),
  'data.invalid_asset_path': () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.inputs.values.photo = { type: 'string' };
    definition.body.children.push({
      type: 'image',
      field: 'photo',
      xMm: 50,
      yMm: 2,
      widthMm: 18,
      heightMm: 18,
    });
    const validated = validateDefinition(definition);
    if (!validated.ok) throw new Error('画像の帳票定義が不正です');
    return [
      ...validateRecords(validated.value, {
        values: { code: 'A', photo: 'https://example.com/a.png' },
      }).issues,
    ];
  },
  'data.barcode_invalid': () => dataIssues({ values: { code: 'ラベル' } }),
  'data.unsupported_character': () => dataIssues({ values: { code: '𠮷' } }),
  'lint.small_font': () =>
    lintIssues((definition) => {
      definition.body.children[0].fontPt = 5;
    }),
  'lint.barcode_module': () => lintIssues(() => undefined, { dpi: 203 }),
  'lint.quiet_zone': () =>
    lintIssues((definition) => {
      definition.body.children[1].xMm = 0;
    }),
  'lint.color_on_monochrome': () =>
    lintIssues(
      (definition) => {
        definition.body.children[0].color = '#c62828';
      },
      { isMonochrome: true },
    ),
  'part.unresolved': () => definitionIssues(labelDefinition, (d) => d.body.children.push(partUse)),
  'part.not_found': () => partIssues({ file: 'none.json' }),
  'part.invalid': () => partIssues({}, { ...partFile, title: '' }),
  'part.version_mismatch': () => partIssues({ version: 2 }),
  'part.cycle': () =>
    partIssues(
      {},
      { ...partFile, body: { type: 'box', children: [{ ...partUse, fields: { name: 'name' } }] } },
    ),
  'part.too_many': () => {
    const children = Array.from({ length: 201 }, (_, index) => ({ ...partUse, id: `p${index}` }));
    return partIssues({}, partFile, { body: { type: 'box', children } });
  },
  'part.missing_field': () => partIssues({ fields: {} }),
  'part.unknown_field': () => partIssues({ fields: { name: 'code', kana: 'code' } }),
  'part.field_type_mismatch': () => partIssues({ fields: { name: 'quantity' } }),
  'part.duplicate_name': () => partIssues({}, partFile, { texts: { shipTo_honorific: '御中' } }),
  'part.not_supported': () => [
    ...validatePart({ ...partFile, body: { type: 'spacer', heightMm: 5 } }).issues,
  ],
  'catalog.duplicate_form': () => {
    const catalog = copy(validCatalog);
    catalog.forms.push(copy(validCatalog.forms[0]!));
    return [...validateCatalog(catalog).issues];
  },
  'catalog.duplicate_version': () => {
    const catalog = copy(validCatalog);
    catalog.forms[0]!.versions.push({ version: 1, file: 'b.json' });
    return [...validateCatalog(catalog).issues];
  },
  'catalog.duplicate_dataset': () => {
    const catalog = copy(validCatalog) as Record<string, any>;
    const dataset = { id: 'basic', name: '基本', file: 'basic.json' };
    catalog.forms[0].datasets = [dataset, { ...dataset, file: 'other.json' }];
    return [...validateCatalog(catalog).issues];
  },
  'catalog.definition_mismatch': () => {
    const form = validCatalog.forms[0]!;
    return checkDefinitionMatchesCatalog(
      form,
      form.versions[0]!,
      { id: 'label', version: 2 },
      '/forms/0/versions/0/file',
    );
  },
  'catalog.published_version_missing': () => {
    const catalog = copy(validCatalog);
    catalog.forms[0]!.publishedVersion = 2;
    return [...validateCatalog(catalog).issues];
  },
};

describe('検証結果のコード', () => {
  it.each(Object.entries(CASES))('%s が出る入力がある', async (code, run) => {
    expect((await run()).map((issue) => issue.code)).toContain(code);
  });

  it('render.* 以外のすべてのコードに入力が用意されている', () => {
    const expected = ISSUE_CODES.filter((code) => !code.startsWith('render.'));
    expect(Object.keys(CASES).sort()).toEqual([...expected].sort());
  });

  it('fixture の帳票定義はどれも問題がない', () => {
    for (const definition of [labelDefinition, flowDefinition, fixedRowsDefinition]) {
      expect(validateDefinition(definition).issues).toEqual([]);
    }
  });
});
