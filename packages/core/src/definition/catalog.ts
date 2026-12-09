import { z } from 'zod';
import { identifierSchema, MAX_VERSION } from './primitives.js';

/**
 * 帳票の一覧（カタログ）。帳票ごとに、公開中の版と、置いてある版のファイルを持つ。
 * 定義ファイルをS3などに置き、デプロイなしで版を切り替えるために使う。
 */

const definitionPathSchema = z
  .string()
  .regex(
    /^(?:[A-Za-z0-9_-][A-Za-z0-9_.-]*\/)*[A-Za-z0-9_-][A-Za-z0-9_.-]*\.json$/,
    'JSON ファイルの相対パスで指定してください（.. は使えません）',
  )
  .describe('JSON ファイルの相対パス');

export const catalogVersionSchema = z
  .object({
    version: z.number().int().min(1).max(MAX_VERSION).describe('帳票の版'),
    file: definitionPathSchema.describe('帳票定義のファイル'),
    note: z.string().optional().describe('変更内容のメモ'),
  })
  .strict();

export const catalogDatasetSchema = z
  .object({
    id: identifierSchema.describe(
      '印字データの識別子。試し刷りでの選択と、描画の突き合わせ（compare-renderers）の名前に使うので、同じ帳票の中で重ならないようにする',
    ),
    name: z.string().min(1).describe('印字データの名前。試し刷りの画面で選ぶときに表示する'),
    file: definitionPathSchema.describe('印字データのファイル。1件のデータか、データの配列'),
  })
  .strict()
  .describe('試し刷り用の印字データ');

export const catalogFormSchema = z
  .object({
    id: identifierSchema.describe('帳票の識別子。帳票定義の id と同じにする'),
    title: z.string().min(1).describe('帳票の名前。一覧の画面に表示する'),
    publishedVersion: z.number().int().min(1).max(MAX_VERSION).describe('業務で使う版'),
    versions: z
      .array(catalogVersionSchema)
      .min(1)
      .describe('置いてある版。版の番号は帳票の中で重ならないようにする'),
    datasets: z
      .array(catalogDatasetSchema)
      .optional()
      .describe('試し刷り用の印字データ。id は帳票の中で重ならないようにする'),
  })
  .strict();

export const catalogSchema = z
  .object({
    $schema: z
      .string()
      .optional()
      .describe('エディタ用の JSON Schema の場所。検証と描画には使わない'),
    forms: z
      .array(catalogFormSchema)
      .min(1)
      .describe('帳票ごとの公開中の版と、置いてある版のファイル。id は重ならないようにする'),
  })
  .strict()
  .describe('帳票の一覧');

export type CatalogVersion = z.infer<typeof catalogVersionSchema>;
export type CatalogDataset = z.infer<typeof catalogDatasetSchema>;
export type CatalogForm = z.infer<typeof catalogFormSchema>;
export type Catalog = z.infer<typeof catalogSchema>;
