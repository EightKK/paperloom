import { z } from 'zod';
import {
  definitionHeaderShape,
  presentationShape,
  type FormDefinition,
} from './form-definition.js';
import { componentOverridesSchema, overrideComponents } from './component-override.js';
import { DEFINITION_FILE_PATTERN } from './primitives.js';
import { isJsonObject } from './unknown-value.js';

/**
 * 派生定義：基の帳票定義の本体（用紙・ページ分け・入力・部品）をそのまま使い、
 * 書式（formats）・文言（texts）・帳票全体の書体（font）と、id で指定した部品の位置・文字の大きさ・画像（overrides）だけを変えた帳票定義。
 * 取引先・拠点・言語ごとに見せ方だけが違う帳票を、本体を複製せずに作るために使う。
 */

/** 基の帳票定義の場所。派生定義のファイルからの相対パス。 */
export const definitionReferenceSchema = z
  .string()
  .regex(
    DEFINITION_FILE_PATTERN,
    '派生定義のファイルからの相対パス（例：./delivery-note-v1.json）で、上の階層をたどらない形にしてください',
  )
  .describe(
    '基にする帳票定義のファイル。このファイルからの相対パス（例：./delivery-note-v1.json）。基にできるのは extends を使っていない帳票定義だけ',
  );

export const formVariantSchema = z
  .object({
    ...definitionHeaderShape,
    extends: definitionReferenceSchema,
    font: presentationShape.font.describe(
      '帳票全体の書体を変えるときに書く。部品ごとの font は基の定義のまま',
    ),
    formats: presentationShape.formats.describe(
      '基の定義の formats のうち、変えたい書式だけを書く。名前ごとに置き換わり、書かなかった名前は基の定義のまま',
    ),
    texts: presentationShape.texts.describe(
      '基の定義の texts のうち、変えたい文言だけを書く。名前ごとに置き換わり、書かなかった名前は基の定義のまま',
    ),
    overrides: componentOverridesSchema
      .optional()
      .describe(
        '基の定義の部品のうち、位置と大きさ・文字の大きさ・画像を変えたいものを、部品の id ごとに書く。共通部品の中の部品は「使う場所の id_部品の id」と書く。書かなかった属性は基の定義のまま',
      ),
  })
  .strict()
  .describe(
    '派生定義。基の帳票定義の本体を使い、書式・文言・帳票全体の書体と、部品の位置・文字の大きさ・画像だけを変える',
  );

export type FormVariant = z.infer<typeof formVariantSchema>;

/**
 * JSON を読み込んだだけの値が、派生定義として書かれているか（extends があるか）。
 * 形の検証の前に、どちらのスキーマで検証するかを決めるために使う。
 */
export function isVariantInput(input: unknown): boolean {
  return isJsonObject(input) && 'extends' in input;
}

/**
 * 基の帳票定義に派生定義を重ねて、1つの帳票定義にする。
 * - 帳票を名指す項目（id・版・名前・説明）は派生定義のものを使う。説明がなければ基の定義のもの
 * - 書体（font）は派生定義に書けばそれを使う
 * - formats・texts は名前ごとに派生定義で置き換える
 * - 部品（overrides）は id ごとに、書いた属性だけを置き換える。基にない id は無視するので、resolveOverrides で先に確かめる
 * - それ以外（用紙・ページ分け・入力・本体）は基の定義のまま
 */
export function applyVariant(base: FormDefinition, variant: FormVariant): FormDefinition {
  // エディタ用の $schema は基の定義のファイルの場所なので、重ねた結果には引き継がない。
  const merged: FormDefinition = { ...base };
  delete merged.$schema;
  return {
    ...merged,
    id: variant.id,
    version: variant.version,
    title: variant.title,
    description: variant.description ?? base.description,
    font: variant.font ?? base.font,
    formats: { ...base.formats, ...variant.formats },
    texts: { ...base.texts, ...variant.texts },
    body:
      variant.overrides === undefined
        ? base.body
        : overrideComponents(base.body, variant.overrides),
  };
}
