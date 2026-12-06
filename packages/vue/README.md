# @paperloom/vue

帳票定義（JSON）と印字データを Vue の画面部品として描画し、ブラウザの印刷機能で出力します。

- `PaperloomDocument`：帳票を描画する。描画が終わると `data-pl-ready="true"` を付け、`rendered` イベントで診断結果を通知する
- `printDocument()`：描画の完了を待ってから印刷画面を開く
- `collectDiagnostics(element)`：描画した帳票の問題（文字のはみ出しなど）を調べる
- スタイル：`import '@paperloom/vue/style.css'`

詳しくはリポジトリの [README](../../README.md) と [docs](../../docs) を参照してください。
