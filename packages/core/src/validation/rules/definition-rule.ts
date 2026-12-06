import type { FormDefinition } from '../../definition/form-definition.js';
import type { Issue } from '../issue.js';
import type { ComponentVisit } from '../../definition/walk-components.js';

/**
 * スキーマでは表しにくい、意味の検証を行う関数の型。
 * 1つのルールは1つの観点だけを確かめ、見つけた問題をすべて返す。
 */
export type DefinitionRule = (
  definition: FormDefinition,
  visits: readonly ComponentVisit[],
) => Issue[];
