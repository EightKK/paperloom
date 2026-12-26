import { z } from 'zod';
import { catalogSchema } from './catalog.js';
import { formDataSchema } from './form-data.js';
import { formDefinitionSchema } from './form-definition.js';
import { formPartSchema } from './form-part.js';
import { formVariantSchema } from './form-variant.js';
import { renderTraceSchema } from './render-trace.js';

/**
 * zod スキーマから JSON Schema を作る（ADR 0002）。
 * 生成したファイルは schema/ に置き、エディタの補完とAIの参照に使う。
 *
 * @returns ファイル名と JSON Schema の組
 */
export function buildJsonSchemas(): Readonly<Record<string, unknown>> {
  return {
    'form-definition.schema.json': withTitle(
      z.toJSONSchema(formDefinitionSchema),
      'Paperloom 帳票定義',
    ),
    'form-variant.schema.json': withTitle(
      z.toJSONSchema(formVariantSchema),
      'Paperloom 派生定義（extends）',
    ),
    'form-part.schema.json': withTitle(z.toJSONSchema(formPartSchema), 'Paperloom 共通部品'),
    'form-data.schema.json': withTitle(
      z.toJSONSchema(formDataSchema),
      'Paperloom 印字データ（1件）',
    ),
    'catalog.schema.json': withTitle(z.toJSONSchema(catalogSchema), 'Paperloom 帳票の一覧'),
    'render-trace.schema.json': withTitle(
      z.toJSONSchema(renderTraceSchema),
      'Paperloom 描画の記録',
    ),
  };
}

/** $schema の次に title を置く。読む人が最初にどのスキーマかを分かるようにする。 */
function withTitle(schema: Record<string, unknown>, title: string): Record<string, unknown> {
  const { $schema, ...rest } = schema;
  return { $schema, title, ...rest };
}
