# ADR 0002 帳票定義の形は zod スキーマだけで決める

- 状態：採用
- 日付：2026-12-04

## 背景

帳票定義の形は、TypeScriptの型、実行時の検証、AIが参照するJSON Schemaの3か所で必要になる。それぞれを手で書くと、いずれずれる。

## 決定

帳票定義の形は `packages/core/src/definition` の zod スキーマだけで定義する。

- TypeScriptの型は `z.infer` で作る。
- 実行時の検証は同じスキーマで行う。
- JSON Schema は `npm run schema` で `schema/form-definition.schema.json` に生成する。生成結果とリポジトリ内のファイルが一致することをテストで確かめる。

## 理由

- 1か所を直せば、型・検証・JSON Schemaがそろって変わる。
- zod は MIT ライセンスで保守が続いており、JSON Schema への変換を標準で持つ。

## 影響

- 部品の置き場所による制約（座標で配置する領域の中でだけ座標が必須、など）はスキーマでは表しにくい。これらは `validation/rules` の意味検証で扱う。
