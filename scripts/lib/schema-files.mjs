// npm run schema（scripts/generate/schema.mjs）が書き出す JSON Schema の置き場所と、Java のライブラリに写すファイル。
// 生成するスクリプトと、写しが同じであることを確かめるテスト（test/consistency/pdfbox-schema.test.ts）が同じ一覧を使うよう、
// 1か所に置く。別々に書くと、写すファイルを足したときに片方だけが変わり、確かめないまま古い写しが残るため。

/** core から生成した JSON Schema の置き場所。 */
export const SCHEMA_DIRECTORY = new URL('../../schema/', import.meta.url);

/** Java のライブラリ（packages/pdfbox）の検証が使う写しの置き場所。jar に入れて配るので、ライブラリの中にも置く。 */
export const JAVA_SCHEMA_DIRECTORY = new URL(
  '../../packages/pdfbox/src/main/resources/dev/paperloom/pdf/validation/',
  import.meta.url,
);

/**
 * Java のライブラリに写す JSON Schema のファイル名。帳票の一覧（catalog）は Java では使わないので写さない。
 *
 * @type {readonly string[]}
 */
export const JAVA_SCHEMA_FILES = Object.freeze([
  'form-definition.schema.json',
  'form-variant.schema.json',
  'form-part.schema.json',
  'form-data.schema.json',
]);
