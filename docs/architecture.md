# 構成

Paperloom は、帳票定義（JSON）と印字データから帳票を描画するライブラリです。画面での表示と印刷はブラウザに任せ、ライブラリはレンダリングに専念します（[ADR 0001](adr/0001-delegate-printing-to-browser.md)）。サーバで PDF を作るときのために、同じ形式を Java でも描きます（[ADR 0004](adr/0004-java-renderer.md)）。作った PDF を、サーバからネットワークのプリンタへ直接送ることもできます（[ADR 0007](adr/0007-direct-network-printing.md)）。

## 1. パッケージ

| パッケージ                                                                         | 役割                                                                                                                                                                                                   | 主な公開API                                                                                                                   |
| ---------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------- |
| `@paperloom/core`                                                                  | 帳票定義の形と検証、値の解決と書式、ページ分割、バーコード生成、発行記録。画面に依存しない                                                                                                             | `validateDefinition`・`resolveDefinition`・`validateRecords`・`paginate`・`formatValue`・`renderBarcode`・`createPrintRecord` |
| `@paperloom/vue`                                                                   | Vue の画面部品として描画し、印刷用の CSS と診断を扱う                                                                                                                                                  | `PaperloomDocument`・`printDocument`・`collectDiagnostics`・`collectRenderTrace`                                              |
| `@paperloom/testing`                                                               | 帳票に正しい値が出ることを、期待値ファイルと描画の記録で確かめる（[ADR 0010](adr/0010-form-tests.md)）。帳票の変更が、許可した範囲に収まることを確認する（[ADR 0011](adr/0011-approved-baselines.md)） | `parseFormTest`・`checkFormTest`・`formatFormTestFailure`・`compareChanges`                                                   |
| `@paperloom/cli`                                                                   | 業務アプリのリポジトリで検証・描画・検査・比較を行うコマンド。描画の画面と Java のライブラリを同梱する（[ADR 0013](adr/0013-cli-package.md)）                                                          |
| `paperloom-pdfbox`（`packages/pdfbox`、Maven の `dev.paperloom:paperloom-pdfbox`） | 帳票定義を Java（PDFBox）で PDF にする。形式の検証と、描けなかった部品の診断も行う                                                                                                                     | `PaperloomPdf`・`DefinitionLoader`・`FormData`・`PaperloomValidator`・`RenderTrace`                                           |
| `paperloom-print`（`packages/print`、Maven の `dev.paperloom:paperloom-print`）    | 印刷する文書（PDF など）を、ネットワークのプリンタ・複合機へ直接送る。帳票定義は知らない                                                                                                               | `NetworkPrinter`・`PrintDocument`・`PrintOptions`・`PrintException`                                                           |

## 2. 処理の流れ

1. 利用側のアプリが、帳票定義と印字データを取得する（S3 などに置いた JSON）。
2. `validateDefinition` で帳票定義を、`validateRecords` で印字データを検証する。派生定義（`extends`）か共通部品（`part`）を扱うときは、`validateDefinition` の代わりに `resolveDefinition` を使い、基の定義と共通部品を読み込む関数を渡す。読み込んで1つの帳票定義にしてから検証するので、この後の処理は派生定義と共通部品を扱わない（[ADR 0017](adr/0017-form-parts.md)、[ADR 0018](adr/0018-component-overrides.md)）。
3. `PaperloomDocument` に渡すと、`paginate` がページに分け、部品ごとのコンポーネントが描画する。
4. 描画が終わると、要素に `data-pl-ready="true"` が付き、`rendered` イベントで画面上の診断結果（文字のはみ出しなど）が届く。
5. `printDocument` でブラウザの印刷画面を開く。「PDFに保存」でPDFにもなる。

## 3. core のモジュール

| 場所          | 役割                                                                                                                                                                                                                    |
| ------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `definition/` | zod スキーマ（帳票定義・印字データ・カタログ）、既定値（`DEFAULTS`）、寸法の計算、部品の木のたどり方（`walk-components.ts`）、JSON Schema の生成。ほかのフォルダに依存しない                                            |
| `validation/` | 検証結果（Issue）、スキーマの検証、意味の検証（`rules/` に観点ごとに1ファイル）、派生定義（部品の上書きを含む）と共通部品（`parts/`）の組み込み、印字データの検証（中身の検証：バーコードにできない値・書体にない文字） |
| `values/`     | 参照（`$page.sum.amount` など）の解釈と値の取り出し、参照が指す値の型、書式                                                                                                                                             |
| `pagination/` | 印字データを描画するページに分ける                                                                                                                                                                                      |
| `barcode/`    | bwip-js でバーコードの SVG を作る。DataMatrix（`data-matrix/`）とカスタマバーコードの符号化は、bwip-js が読み取れない図柄を作ることがあるため自前で行う                                                                 |
| `fit/`        | 枠に収まる文字の大きさを探す（計測は呼び出し側が渡す）                                                                                                                                                                  |
| `record/`     | 発行の記録（帳票の版とデータのハッシュ）                                                                                                                                                                                |
| `catalog/`    | 帳票の一覧（公開版の切り替え）の検証                                                                                                                                                                                    |
| `cli/`        | `paperloom-validate`・`paperloom-sample-data`・`paperloom-generate-types` のコマンド                                                                                                                                    |
| `tools/`      | コマンドと開発用の生成の中身：印刷して困りやすい書き方の点検（`lint-*.ts`）、いちばん厳しい試験用の印字データ、印字データの型（TypeScript・Java）、項目一覧（`docs/definition-reference.md`）                           |

## 4. vue のモジュール

| 場所                                                | 役割                                                                                    |
| --------------------------------------------------- | --------------------------------------------------------------------------------------- |
| `components/PaperloomDocument.vue`                  | 入口。ページ分割、@page の設定、描画完了の判定、診断の通知                              |
| `components/FormSheet.vue`                          | 1ページ（ラベル用紙では用紙1枚に並べたラベル）を描く                                    |
| `components/ScopedBody.vue`                         | 1件分の値で body を描く。部品が参照する値を provide する                                |
| `components/ComponentNode.vue`                      | 部品の種類ごとの描画コンポーネントへの振り分け                                          |
| `components/nodes/`                                 | 部品ごとの描画コンポーネント（1部品1ファイル）                                          |
| `components/shapes/`                                | 図形を SVG で描く部品（`LineShape` は line の線を、太さどおりに描く）                   |
| `components/WatermarkLayer.vue`                     | 透かし。本体（ラベル用紙では1面）の上に重ねる                                           |
| `components/AssetImage.vue`・`ErrorPlaceholder.vue` | 帳票定義が参照する画像と、描けなかった部品の代わりの表示（診断の印を付ける）            |
| `composables/`                                      | 描画に使う Vue の合成関数（枠に収まるまで文字を縮める `useShrinkToFit`）                |
| `injection.ts`                                      | 部品の描画コンポーネントが受け取る props と、1ページを描くあいだの値（provide・inject） |
| `layout/`                                           | 位置・線・固定行数の表の計算（画面なしでテストできる純粋な関数）                        |
| `values/`                                           | 部品に表示する文字を決める                                                              |
| `print/`                                            | @page の CSS、描画完了の待ち合わせ、印刷                                                |
| `diagnostics/`                                      | 描画した帳票を調べて Issue にする                                                       |

## 5. 部品を追加する手順

新しい帳票のために部品が足りないときは、帳票専用の処理ではなく汎用の部品を追加します（[ADR 0003](adr/0003-generic-component-tree.md)）。

1. `packages/core/src/definition` に部品の種類ごとのファイル（`text-component.ts` などにならう）でスキーマを作り、`components.ts` の `componentSchema` の一覧と `Component` の型に加える。すべての項目に `describe` で説明を書く。
2. `validation/rules/placement-rule.ts` に置ける場所を、`placement-size-checks.ts` に置き場所ごとに必須の位置と大きさを足す。
3. 必要なら参照や寸法の検証を `rules/` に足し、新しい検証結果のコードを `validation/issue.ts` とテストの一覧（`issue-codes.test.ts`）に加える。
4. `packages/vue/src/components/nodes/` に描画コンポーネントを作り、`ComponentNode.vue` の表に加える。
5. `npm run schema` で JSON Schema と項目一覧を再生成し、[帳票定義の書き方](definition-format.md) の部品の表を更新する。Java のライブラリが使う JSON Schema の写しも、このとき書き出される。
6. `packages/pdfbox` に Java の描画（`draw/`）と検証の規則（`validation/`）を足す。描画の記録（[ADR 0009](adr/0009-render-trace.md)）は、`packages/vue/src/diagnostics/trace-components.ts` と、Java の描画から呼ぶ `PageTrace` の両方に足す。
7. 作例の帳票の置き場（`samples`）に使用例を加え、`npm run check`・`npm run print-check`・`npm run compare-renderers`（ブラウザと Java の突き合わせ）を通す。

## 6. サーバーでPDFを作る場合

帳票定義を読んで PDF にする方法は2つあります。どちらも、画面と同じ帳票定義と印字データを使います。

| 方法                                             | 向く場面                                                                                                                                                                     |
| ------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Java のライブラリ（`packages/pdfbox`）           | Java（Spring Boot など）のサーバ。Chromium を置かずに PDF を作る。種類の違う帳票を1つの PDF に、件数ごとの分割、しおり、ほかの PDF をつなぐ、PNG・TIFF の画像、PDF/A、暗号化 |
| ヘッドレス Chromium で `@paperloom/vue` を動かす | Node.js のサーバ。画面の描画そのものを使う                                                                                                                                   |

Java の描画は、同じ形式の規則を Java で実装したものです（[ADR 0004](adr/0004-java-renderer.md)）。ブラウザと結果が一致することは `npm run compare-renderers` で、ページの画像と、どこに何を描いたかの記録（[ADR 0009](adr/0009-render-trace.md)）の両方から確かめます。組み込み方は、作例の業務アプリ（[`examples/business-app`](../examples/business-app/README.md)）のサーバにあります。

ヘッドレス Chromium で作るときは、次のようにします。`scripts/check/render-check.mjs`（任意の定義を描画）と `scripts/check/print-check.mjs`（作例の一括確認）がこの方式です。

1. `@paperloom/vue` を使った描画専用のページ（静的なHTMLとJS）を用意する。
2. サーバーのヘッドレス Chromium（Playwright など）でそのページを開き、帳票定義と印字データを渡す。
3. `data-pl-ready="true"` を待ってから `page.pdf({ preferCSSPageSize: true })` でPDFにする。

## 7. サーバからプリンタへ直接送る場合

印刷ダイアログを出さずに、決まったプリンタへ出すときは、サーバで作った PDF を `paperloom-print` で送ります（[ADR 0007](adr/0007-direct-network-printing.md)）。使い方は [`packages/print`](../packages/print/README.md) にあります。

1. 利用側のアプリが、プリンタの URI をマスタや設定に持つ（`ipp://192.168.1.20/ipp/print` など）。帳票定義や印字データからは決めない。
2. `PaperloomPdf` で PDF を作る。誤った印刷物を出してはいけない発行では、`strict(true)` で描く。
3. `NetworkPrinter.of(URI)` でプリンタを用意し、その `print` に `PrintDocument.pdf(PDF)` と印刷の指定（`PrintOptions`：部数・両面・用紙・給紙口など）を渡して送る。
4. 送れなかったときは `PrintException` が届く。理由を見て、送り直すか利用者に知らせるかを決める。文書を送り始めた後の失敗は、印刷されたかもしれないものとして扱う。

| 送り方 | URI                         | 向くプリンタ                                           |
| ------ | --------------------------- | ------------------------------------------------------ |
| IPP    | `ipp://`・`ipps://`         | 複合機。指定を伝えられ、プリンタとジョブの状態も分かる |
| LPR    | `lpd://ホスト/キューの名前` | IPP を使えない複合機・プリンタ                         |
| Raw    | `socket://ホスト`           | ラベルプリンタ（PDF か、プリンタの言語のデータを送る） |

作例（[`examples/business-app`](../examples/business-app/README.md)）のサーバが、この流れを組み込んだ例です（`example.businessapp.printing`）。
