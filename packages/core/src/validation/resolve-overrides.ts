import { componentPropertiesOf, type Component } from '../definition/components.js';
import type { ComponentOverrides, OverrideAttribute } from '../definition/component-override.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { walkComponents } from '../definition/walk-components.js';
import { ownValue } from '../values/own-value.js';
import { appendPointer, createError, type Issue } from './issue.js';

/** 派生定義で変えた、部品の属性1つ。 */
export interface ResolvedOverride {
  /** 変えた部品の id。共通部品の中の部品では、使う場所の id が前に付く（例：issuer_logo）。 */
  readonly componentId: string;
  /** 変えた部品の場所。重ねた後の帳票定義での JSON Pointer。 */
  readonly path: string;
  readonly attribute: OverrideAttribute;
  /** 基の帳票定義の値。書いていない（既定値を使う）ときは省く。 */
  readonly before?: number | string;
  readonly after: number | string;
}

const OVERRIDES_PATH = '/overrides';

/**
 * 派生定義の部品の上書きを、基の帳票定義と突き合わせる。基にない部品と、その部品では変えられない属性をエラーにする。
 *
 * @param base 共通部品を組み込んで、検証を通った基の帳票定義
 */
export function resolveOverrides(
  base: FormDefinition,
  overrides: ComponentOverrides,
): { readonly issues: readonly Issue[]; readonly overrides: readonly ResolvedOverride[] } {
  const places = new Map(
    walkComponents(base).flatMap(({ component, path }) =>
      component.id === undefined ? [] : [[component.id, { component, path }] as const],
    ),
  );
  const issues: Issue[] = [];
  const resolved: ResolvedOverride[] = [];
  for (const [componentId, override] of Object.entries(overrides)) {
    const place = places.get(componentId);
    if (place === undefined) {
      issues.push(unknownComponent(componentId));
      continue;
    }
    const { component, path } = place;
    for (const [name, after] of Object.entries(override)) {
      const attribute = name as OverrideAttribute;
      const reason = reasonNotAllowed(component, attribute);
      if (reason === undefined) {
        const before = valueOf(component, attribute);
        resolved.push({ componentId, path, attribute, ...before, after });
      } else {
        issues.push(notAllowed(componentId, attribute, reason));
      }
    }
  }
  return { issues, overrides: resolved };
}

/** 基の帳票定義に書いてある値。書いていなければ空。 */
function valueOf(
  component: Component,
  attribute: OverrideAttribute,
): Pick<ResolvedOverride, 'before'> {
  const properties = component as unknown as Readonly<Record<string, number | string>>;
  const before = ownValue(properties, attribute);
  return before === undefined ? {} : { before };
}

function notAllowed(componentId: string, attribute: OverrideAttribute, reason: string): Issue {
  const path = appendPointer(OVERRIDES_PATH, componentId, attribute);
  const message = `部品「${componentId}」の ${attribute} は変えられません（${reason}）`;
  return { ...createError('reference.override_not_allowed', path, message), componentId };
}

function unknownComponent(componentId: string): Issue {
  return createError(
    'reference.unknown_component',
    appendPointer(OVERRIDES_PATH, componentId),
    `id が「${componentId}」の部品は、基の帳票定義にありません。共通部品の中の部品は「使う場所の id_部品の id」と書いてください`,
  );
}

function reasonNotAllowed(component: Component, attribute: OverrideAttribute): string | undefined {
  if (!componentPropertiesOf(component.type).has(attribute)) {
    return `${component.type} にはない項目です`;
  }
  // 画像を選ぶ値の参照（field）を、決めた画像に置き換えることになる。参照先は派生定義では変えられない。
  return attribute === 'src' && 'field' in component && component.field !== undefined
    ? '印字データの値で選ぶ画像です'
    : undefined;
}
