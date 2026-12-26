# @paperloom/testing

帳票に正しい値が出ることを、期待値ファイルと描画の記録で確かめます（[ADR 0010](../../docs/adr/0010-form-tests.md)）。描く手段には依存しません。記録は、`@paperloom/vue` の `collectRenderTrace` か、Java の `RenderOptions.onRenderTrace` で作ります。

```ts
const parsed = parseFormTest(JSON.parse(text));
if (!parsed.ok) throw new Error(JSON.stringify(parsed.problems));
const { failures, unmeasured } = checkFormTest({ test: parsed.value, definition, trace });
console.log(failures.map(formatFormTestFailure).join('\n'));
```

- `value`・`text` を確かめるには、値を含めて記録したもの（`includeValues`・`traceValues`）を渡します。
- `disclosesValues: true` を指定しないと、失敗に印字データの値を含めません。実データを確かめるときは指定しないでください。
- `unmeasured` は、ブラウザで描いた flow の帳票の、測れないページと位置の検査の数です。0 でなければ、Java の記録でも確かめてください。

## 期待値ファイル

```json
{
  "testVersion": 1,
  "name": "現品票（3枚まとめて発行）",
  "form": "itemLabel",
  "version": 2,
  "dataset": "batch",
  "pageCount": 3,
  "minFontPt": 6,
  "assertions": [
    { "id": "tagQr", "page": 1, "value": "TAG-261204-017", "sourceField": "tagNumber" },
    { "path": "/body/children/9", "page": 1, "text": "TAG-261204-017" }
  ]
}
```

値は、業務の担当者が確かめたものだけを書きます。描いた結果から写すと、誤りをそのまま正しいものとして残してしまいます。

| 項目                                                     | 内容                                                                                                   |
| -------------------------------------------------------- | ------------------------------------------------------------------------------------------------------ |
| `id`・`part`・`path`                                     | 確かめる部品。`id` を使い、`id` のない部品だけ `path` で指す。表の列は、表の `id` と `part` でも指せる |
| `page`・`recordIndex`・`copyId`・`slotIndex`・`rowIndex` | 対象を絞る。`page` は 1 から、`recordIndex`・`slotIndex`・`rowIndex` は 0 から数える                   |
| `isEmpty`                                                | 文字が空のもの（`true`）か、あるもの（`false`）に絞る。小計の行と明細の行を分けて数えるときなどに使う  |
| `count`                                                  | 対象の数。省略すると、対象が1つに決まらなければ失敗にする                                              |
| `visible`                                                | `false` なら、条件などで描いていないことを確かめる                                                     |
| `value`・`text`・`sourceField`                           | 書式を当てる前の値、描いた文字、値の参照元                                                             |
| `boundsMm`・`toleranceMm`                                | 用紙の左上からの位置と大きさ、許す差（省略すると 0.3mm）                                               |
| `minFontPt`                                              | 文字の大きさの下限（縮めた後）。ファイルの直下に書くと、帳票のすべての文字を確かめる                   |

すべての項目は [`schema/form-test.schema.json`](../../schema/form-test.schema.json) にあります。このリポジトリの作例は `npm run form-test` で確かめます。

## 帳票の変更の範囲を確認する

`compareChanges` は、承認済みの描画結果と現在の描画結果を比べ、変更許可にない違いを返します（[ADR 0011](../../docs/adr/0011-approved-baselines.md)）。帳票定義と描画の記録を比べます。ページ画像の比較は含みません。

```ts
import { changePlanSchema, compareChanges, formatChangeFinding } from '@paperloom/testing';

const plan = changePlanSchema.parse(planJson);
const { findings, problems } = compareChanges(
  { definition: approvedDefinition, traces: approvedTraces },
  { definition: currentDefinition, traces: currentTraces },
  plan,
);
const unexpected = findings.filter(({ isAllowed }) => !isAllowed).map(formatChangeFinding);
```

合格は、`unexpected` と `problems` がどちらも空のときです。変更許可の項目は [`schema/change-plan.schema.json`](../../schema/change-plan.schema.json) にあります。

| 書き方                                                         | 意味                                          |
| -------------------------------------------------------------- | --------------------------------------------- |
| `{ "operation": "add", "id": "purchaseOrder" }`                | 部品の追加を許す（枠なら中の部品も含む）      |
| `{ "operation": "change", "id": "…", "attributes": ["text"] }` | 部品の、指定した属性の変更だけを許す          |
| `{ "operation": "change", "path": "/inputs" }`                 | 部品でない項目の変更を許す                    |
| `protect` に `{ "id": "tagQr" }`                               | 変更・削除・`id` の変更を、すべて不合格にする |
