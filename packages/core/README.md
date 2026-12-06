# @paperloom/core

帳票定義（JSON）の形と検証、値の解決と書式、ページ分割、バーコード生成、発行記録を扱います。画面に依存しないので、ブラウザでも Node.js のバッチでも使えます。

- `validateDefinition(input)`：帳票定義を検証する
- `validateRecords(definition, input)`：印字データを検証する（1件でも配列でもよい）
- `paginate(definition, records)`：描画するページに分ける
- `formatValue(value, options)`・`resolveFieldValue(reference, scope)`：値を取り出し、書式を付ける
- `renderBarcode(request)`：バーコードの SVG を作る
- `createPrintRecord(definition, records)`：発行の記録を作る
- `buildJsonSchemas()`・`buildDefinitionReference()`：JSON Schema と項目一覧を作る

コマンド：`paperloom-validate <帳票定義.json> [印字データ.json] [--json]`

詳しくはリポジトリの [README](../../README.md) と [docs](../../docs) を参照してください。
