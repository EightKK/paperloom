import type { FormDefinition } from '../../definition/form-definition.js';
import { bodyAreaOf, hasDrawableArea } from '../../definition/geometry.js';
import { DEFAULTS } from '../../definition/defaults.js';
import { MM_PER_PT } from '../../definition/units.js';
import { createError, createWarning, type Issue } from '../issue.js';
import { BODY_PATH, type ComponentVisit } from '../walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import { roundMm, TOLERANCE_MM } from './mm-tolerance.js';
import { ownValue } from '../../values/own-value.js';

/** ページ番号と本文の間に最低限あける距離（mm）。 */
const PAGE_NUMBER_CLEARANCE_MM = 2;

/**
 * ページの分け方（pagination）と body の組み合わせを確かめる。
 */
export const paginationRule: DefinitionRule = (definition, visits) => [
  ...checkBodyIsBox(definition),
  ...checkBodySize(definition),
  ...checkFixedTables(definition, visits),
  ...checkPaginationList(definition),
  ...checkPageNumberMargin(definition),
];

function checkBodyIsBox(definition: FormDefinition): Issue[] {
  if (definition.pagination.mode === 'flow' || definition.body.type === 'box') {
    return [];
  }
  return [
    createError(
      'layout.body_must_be_box',
      BODY_PATH,
      `${definition.pagination.mode} の帳票では body を box にしてください`,
    ),
  ];
}

function checkBodySize(definition: FormDefinition): Issue[] {
  const { body, pagination } = definition;
  if (pagination.mode === 'flow' || body.type !== 'box') {
    return [];
  }
  // 描ける領域がないときは、paper-rule.ts が余白の誤りとして知らせる。
  if (pagination.mode !== 'labelSheet' && !hasDrawableArea(definition)) {
    return [];
  }
  const area = bodyAreaOf(definition);
  // 余白を引いた領域は小数の誤差を含む（30.4 - 3.3 * 2 は 23.799999999999997）ので、部品のはみ出しと同じ幅を許す。
  const tooWide = body.widthMm !== undefined && body.widthMm > area.widthMm + TOLERANCE_MM;
  const tooTall = body.heightMm !== undefined && body.heightMm > area.heightMm + TOLERANCE_MM;
  if (!tooWide && !tooTall) {
    return [];
  }
  return [
    createError(
      'layout.out_of_bounds',
      BODY_PATH,
      `body の box が、${pagination.mode === 'labelSheet' ? 'ラベル1枚' : '用紙の描ける領域'}（${roundMm(area.widthMm)}×${roundMm(area.heightMm)}mm）より大きくなっています`,
    ),
  ];
}

function checkFixedTables(definition: FormDefinition, visits: readonly ComponentVisit[]): Issue[] {
  const tables = visits.filter((visit) => visit.component.type === 'fixedTable');
  const { pagination } = definition;
  if (pagination.mode !== 'fixedRows') {
    return tables.map((visit) =>
      createError(
        'layout.fixed_table_count',
        visit.path,
        'fixedTable は fixedRows の帳票でだけ使えます',
      ),
    );
  }
  if (tables.length !== 1) {
    return [
      createError(
        'layout.fixed_table_count',
        BODY_PATH,
        `fixedRows の帳票には fixedTable を1つだけ置いてください（現在 ${tables.length} 個）`,
      ),
    ];
  }
  return tables.flatMap((visit) => {
    const { component } = visit;
    if (component.type !== 'fixedTable' || component.source === pagination.list) {
      return [];
    }
    return [
      createError(
        'layout.fixed_table_source_mismatch',
        `${visit.path}/source`,
        `fixedTable の source を pagination.list と同じ「${pagination.list}」にしてください`,
      ),
    ];
  });
}

function checkPaginationList(definition: FormDefinition): Issue[] {
  const { pagination, inputs } = definition;
  if (pagination.mode !== 'fixedRows' || ownValue(inputs.lists, pagination.list) !== undefined) {
    return [];
  }
  return [
    createError(
      'reference.unknown_list',
      '/pagination/list',
      `一覧「${pagination.list}」が inputs.lists にありません`,
    ),
  ];
}

function checkPageNumberMargin(definition: FormDefinition): Issue[] {
  const { pagination, paper } = definition;
  if (pagination.mode !== 'flow' || pagination.pageNumber === undefined) {
    return [];
  }
  const fontPt = pagination.pageNumber.fontPt ?? DEFAULTS.pageNumberFontPt;
  const neededMm = fontPt * MM_PER_PT + PAGE_NUMBER_CLEARANCE_MM;
  if (paper.marginMm >= neededMm) {
    return [];
  }
  return [
    createWarning(
      'layout.page_number_margin',
      '/paper/marginMm',
      `ページ番号を余白に表示するには marginMm を ${Math.ceil(neededMm)}mm 以上にしてください`,
    ),
  ];
}
