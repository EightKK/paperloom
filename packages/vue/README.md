# @paperloom/vue

帳票定義（JSON）と印字データを Vue の画面部品として描画し、ブラウザの印刷機能で出力します。

## 公開API

| 名前                                                                                   | 内容                                                                                                                                          |
| -------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| `PaperloomDocument`                                                                    | 帳票を描画する。描画が終わると `data-pl-ready="true"` を付け、`rendered` イベントで診断結果（文字のはみ出し、読み込めない書体など）を通知する |
| `printDocument(root?)`                                                                 | 描画の完了を待ってから印刷画面を開く                                                                                                          |
| `waitUntilReady(root, timeoutMs?)`                                                     | 描画の完了（`data-pl-ready="true"`）を待つ。`READY_ATTRIBUTE` はその属性の名前                                                                |
| `collectDiagnostics(element)`                                                          | 描画した帳票の問題（文字のはみ出し、用紙からのはみ出し、描けないバーコード、読み込めない画像）を調べる                                        |
| `collectRenderTrace(element, input)`                                                   | 描画した帳票の、どこに何を描いたかの記録を作る（下を参照）                                                                                    |
| `findMissingFonts(definition, fontFaces)`                                              | 帳票定義が使う書体のうち、アプリが読み込んでいないもの（`render.font_unavailable`）。ブラウザでは `document.fonts` を渡す                     |
| `buildPageCss(definition, options?)`                                                   | 印刷用の `@page` の CSS（用紙の大きさと余白、flow の帳票のページ番号）。`PaperloomDocument` が文書に設定するので、通常は呼ばなくてよい        |
| `DEFAULT_FONT_FAMILY`                                                                  | 帳票定義に `font` がないときの書体（CSS の font-family）                                                                                      |
| `AssetResolver`・`PrintOffset`・`PageCssOptions`・`LoadedFontFace`・`RenderTraceInput` | 上の関数と props の型                                                                                                                         |

スタイルは `import '@paperloom/vue/style.css'` で読み込みます。

## PaperloomDocument の props

| props          | 内容                                                                                                           |
| -------------- | -------------------------------------------------------------------------------------------------------------- |
| `definition`   | 帳票定義（`validateDefinition` で検証したもの）。必須                                                          |
| `records`      | 印字データの一覧（`validateRecords` で検証したもの）。必須。描き直し方は下を参照                               |
| `resolveAsset` | 画像の相対パスを URL にする関数。省略すると画像は「画像なし」と表示する                                        |
| `fontFamily`   | 帳票定義に `font` がないときの書体。省略すると `DEFAULT_FONT_FAMILY`                                           |
| `labelSkip`    | ラベル用紙（labelSheet）の1枚目で、使用済みの面の数。その面を飛ばして並べる                                    |
| `printOffset`  | 印刷するときだけ内容をずらす距離（mm）。プリンタごとの印字位置のずれを補正する。下地（background）は動かさない |

### 印字データを変えたときの描き直し

- `records` の配列を差し替えても、`reactive`・`ref` にした配列の中身をその場で書き換えても（`records[0].values.name = ...`、行の追加・削除）、描き直します。
- どちらも `data-pl-ready` をいったん `"false"` にし、ページ分け・合計と繰越・文字の縮小・診断をやり直してから `"true"` に戻し、変更ごとに1回 `rendered` を通知します。同じ時点にいくつ書き換えても、通知は1回です。
- `rendered` を受けた親の描き直しで、テンプレートに直接書いた配列や関数（`:records="[{ values }]"`、`:resolve-asset="(path) => ..."`）の参照だけが変わったときは、中身と画像の URL が同じなら描き直しません。`resolveAsset` は、同じパスに同じ URL を返してください（呼ぶたびに `URL.createObjectURL` で新しい URL を作ると、描き直しが繰り返します）。
- その場の書き換えに気づくため、印字データが変わるたびにすべての値を1回たどります（`reactive` なラベル 5,000 件・各10項目で 80ms ほど）。`reactive` でない配列の中身を書き換えても Vue は気づかないので、配列を差し替えてください。
- 書き換えた値は検証を通っていません。印刷の前には `validateRecords` で検証してください。

### 隠した状態で描くとき

`display: none` の中（`v-show` で隠したタブなど）では大きさを計れないので、文字の縮小も診断もできません。そのあいだは `data-pl-ready` を `"false"` のままにし、`rendered` も通知しません。表示されたときに計り直し、完了にします。印刷は、帳票を画面に表示した状態で行ってください（隠したままの帳票は、`printDocument` が失敗にします）。

詳しくはリポジトリの [README](../../README.md) と [docs](../../docs) を参照してください。

## 描画の記録

帳票のテストで、部品が何ページ目のどこに、どの文字で描かれたかを確かめるときに使います。形式は [`schema/render-trace.schema.json`](../../schema/render-trace.schema.json) で、Java の `RenderOptions.onRenderTrace` と同じです（[ADR 0009](../../docs/adr/0009-render-trace.md)）。

```ts
// rendered イベントの後に呼ぶ。definition・records・labelSkip は PaperloomDocument と同じものを渡す
const trace = collectRenderTrace(element, { definition, records, includeValues: true });
const total = trace.entries.find((entry) => entry.componentId === 'grandTotal');
// total.page・total.boundsMm・total.displayText・total.visible など
```

- `includeValues` を指定しないと、印字データの値と描いた文字は記録しません。実データで描いた帳票の記録をログに残すときは指定しないでください。
- 描かなかった部品も、`visible: false` と理由（`hiddenReason`）を付けて記録します。
- 測れなかった項目は `null` です。flow の帳票は改ページを印刷のときにブラウザが決めるので、ページ・位置・改ページが `null` になります。必要なときは Java の記録を使ってください。
