import type { FormDefinition } from '../../definition/form-definition.js';
import { createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';
import { checkScopeReference } from './reference-rule.js';

/**
 * 用紙全体にかかわる設定（background・watermark・copies）を確かめる。
 * - 下地と透かしは、ページの大きさが決まる帳票（flow 以外）でだけ使える
 * - 下地は用紙全体に敷くので、用紙の余白は 0（ブラウザは余白の領域に描けない）
 * - 透かしは text か field のどちらか1つで、field の参照がその帳票で使えること
 * - 部（copies）の id が重ならないこと
 * 透かしの when は condition-rule.ts で確かめる。
 */
export const sheetOptionsRule: DefinitionRule = (definition) => [
  ...checkFlowSupport(definition),
  ...checkBackgroundMargin(definition),
  ...checkWatermarkSource(definition),
  ...checkCopyIds(definition),
];

function checkFlowSupport(definition: FormDefinition): Issue[] {
  if (definition.pagination.mode !== 'flow') {
    return [];
  }
  const names = (['background', 'watermark'] as const).filter(
    (name) => definition[name] !== undefined,
  );
  return names.map((name) =>
    createError(
      'layout.flow_not_supported',
      `/${name}`,
      `${name} は flow の帳票では使えません。改ページの位置が決まらず、ページごとに描けないためです`,
    ),
  );
}

function checkBackgroundMargin(definition: FormDefinition): Issue[] {
  if (definition.background === undefined || definition.paper.marginMm === 0) {
    return [];
  }
  return [
    createError(
      'layout.background_margin',
      '/paper/marginMm',
      '下地（background）を使う帳票では marginMm を 0 にしてください。下地は用紙全体に敷き、ブラウザは余白の領域に描けないためです。部品の位置は用紙の左上から測ります',
    ),
  ];
}

function checkWatermarkSource(definition: FormDefinition): Issue[] {
  const { watermark } = definition;
  if (watermark === undefined) {
    return [];
  }
  const sourceCount = Number(watermark.text !== undefined) + Number(watermark.field !== undefined);
  if (sourceCount !== 1) {
    return [
      createError(
        'schema.exactly_one_of',
        '/watermark',
        'watermark には text か field のどちらか1つを指定してください',
      ),
    ];
  }
  return checkScopeReference(definition, watermark.field, '/watermark/field');
}

function checkCopyIds(definition: FormDefinition): Issue[] {
  const seen = new Set<string>();
  const issues: Issue[] = [];
  (definition.copies ?? []).forEach((copy, index) => {
    if (seen.has(copy.id)) {
      issues.push(
        createError(
          'reference.duplicate_id',
          `/copies/${index}/id`,
          `部の id「${copy.id}」が重複しています`,
        ),
      );
    }
    seen.add(copy.id);
  });
  return issues;
}
