# Paperloom

業務システムから、多種類のラベルと帳票を発行するためのライブラリです。帳票はJSONの定義で表し、デプロイなしで追加・差し替えできます。帳票定義の作成と修正はAIに任せる前提で作っています。

- 帳票定義（JSON）と印字データを、Vue の画面部品として描画します。画面での表示と印刷は、ブラウザ（Chrome / Edge）の印刷機能に任せます。
- 同じ帳票定義を、Java（Apache PDFBox）でサーバの PDF にもできます。Spring Boot などの業務システムのサーバから、Chromium なしで PDF を作れます。
- サーバで作った PDF は、印刷ダイアログを出さずに、ネットワークのプリンタ・複合機へ直接送れます（IPP・LPR・Raw）。部数・両面・用紙・給紙口を指定できます。PDF を印刷できないラベルプリンタには、SATO の SBPL か Zebra の ZPL のデータにして送れます。
- 帳票定義と印字データの誤りは、場所（JSON Pointer）付きの検証結果で返します。描画したときの文字のはみ出しなども診断できます。

| パッケージ                                 | 言語             | 役割                                                                                                   |
| ------------------------------------------ | ---------------- | ------------------------------------------------------------------------------------------------------ |
| `@paperloom/core`（`packages/core`）       | TypeScript       | 帳票定義の形と検証、値の書式、ページ分割、バーコード。画面に依存しない                                 |
| `@paperloom/vue`（`packages/vue`）         | TypeScript       | Vue の画面部品として描画し、ブラウザで印刷する                                                         |
| `@paperloom/testing`（`packages/testing`） | TypeScript       | 帳票に正しい値が出ることを、期待値と描画の記録で確かめる（[説明](packages/testing/README.md)）         |
| `@paperloom/cli`（`packages/cli`）         | TypeScript・Java | 業務アプリのリポジトリで、帳票の検証・描画・検査・比較を行うコマンド（[説明](packages/cli/README.md)） |
| `paperloom-pdfbox`（`packages/pdfbox`）    | Java             | 同じ帳票定義を PDF にする（[説明](packages/pdfbox/README.md)）。形式の検証も行う                       |
| `paperloom-print`（`packages/print`）      | Java             | PDF などを、ネットワークのプリンタ・複合機へ直接送る（[説明](packages/print/README.md)）               |

## できること

| 種類       | 例                    | ページの分け方                                                   |
| ---------- | --------------------- | ---------------------------------------------------------------- |
| ラベル     | 現品票、出荷ラベル    | `single`：1件1枚。まとめて何枚でも発行できる                     |
| 一覧の帳票 | 納品書、在庫一覧      | `flow`：流し込み。見出しの繰り返しとページ番号付き               |
| 定型の伝票 | 出荷伝票              | `fixedRows`：1ページの行数を固定。頁計・繰越を計算               |
| ラベル用紙 | 宛名ラベル（A4 12面） | `labelSheet`：1件を1面にして用紙に並べる。使いかけの用紙も使える |

ページの分け方と組み合わせて、次のような帳票も作れます。

- 複写式の伝票（納品書・受領書・控）：`copies` で1件を部の数だけ描き、部ごとに表題や欄を変える
- 印刷済みの用紙への重ね刷り：様式の画像を `background` に敷いて位置を合わせ、値だけを刷る。プリンタごとのずれは `print-offset` で補正する
- 縦書き（封筒の宛名・賞状）と、文字・画像・バーコードの回転
- 「再発行」「控」などの透かし
- バーコード13種類：QR・DataMatrix・GS1 DataMatrix・PDF417・Code128・GS1-128・Code39・NW-7・JAN（標準・短縮）・UPC-A・ITF-14・郵便のカスタマバーコード

同じ本体で書式・文言や、一部の部品の位置・文字の大きさ・画像だけを変えた帳票（取引先別・言語別など）は、本体を複製せずに派生定義（`extends`）で作れます。住所欄や自社情報など、複数の帳票で使う部品は、版の付いた共通部品のファイル（`part`）にして使えます。

部品：座標配置の領域（box）、縦・横の並び（stack・row）、文字（書式・均等割付・縮小表示・桁枠）、線、四角形、画像、バーコード（上の13種類）、表（流し込み・固定行数。列ごとにバーコードも描ける。流し込みの表では、行ごとの画像も描ける）。どの部品にも表示の条件（when）を付けられます。日付は月名・曜日を日本語と英語で出せます（`Dec 4, 2026`・`12月4日（金）`）。製造日時・印刷日時のような日時や、開始時刻のような時刻も、時刻の書式（`2026/12/04 13:07`・`午後 1:07`）で出せます。書体はゴシック・明朝・プロポーショナル・伝統的な明朝・丸ゴシックから選べます。

## 使い方（Vue / Nuxt）

```ts
import '@fontsource/biz-udgothic/400.css';
import '@fontsource/biz-udgothic/700.css';
// 帳票定義の font で使う書体だけを追加で読み込む（例：明朝）
import '@fontsource/biz-udmincho/400.css';
import '@fontsource/biz-udmincho/700.css';
import '@paperloom/vue/style.css';
```

```vue
<script setup lang="ts">
import { validateDefinition, validateRecords, type Issue } from '@paperloom/core';
import { PaperloomDocument, printDocument } from '@paperloom/vue';
// 説明のため静的に読み込んでいる。実際は S3 などから実行時に取得する（examples/business-app/frontend/src/forms-source.ts）。
import definitionJson from './forms/item-label-v2.json';
import dataJson from './data/labels.json';

const definition = validateDefinition(definitionJson);
const records = definition.ok ? validateRecords(definition.value, dataJson) : undefined;

function showIssues(issues: Issue[]): void {
  // 文字のはみ出しなど、描画して分かった問題が届く
}
</script>

<template>
  <template v-if="definition.ok && records?.ok">
    <button class="pl-screen-only" @click="printDocument()">印刷</button>
    <PaperloomDocument
      :definition="definition.value"
      :records="records.value"
      :resolve-asset="(path) => `/forms/${path}`"
      @rendered="showIssues"
    />
  </template>
</template>
```

- `printDocument(root)` は指定した `PaperloomDocument` の要素（省略時は先頭）の描画を待ち、その用紙設定で印刷します。印刷中は同じ文書のほかの帳票を非表示にします。描画待ちの間に対象が変わった場合、対象が外れた場合、同時に再度呼び出した場合は Promise が失敗します。ブラウザの印刷メニューから直接印刷すると、この制御は働きません。 Shadow DOM 内では要素を明示し、内部でも Paperloom の CSS を読み込んでください。印刷設定は `afterprint` または `pagehide` まで保持します。通知が5分間届かなければ設定を戻し、Promise が失敗します。印刷の成否は判定できません。
- 帳票と同じ画面にある、印刷しない部品には `pl-screen-only` を付けます。
- Nuxt では、印刷はブラウザでしか行えないため、`<ClientOnly>` の中に置きます。
- 日本語フォントを同梱して使ってください（端末ごとに書体が変わると、折り返しが変わります）。帳票定義が使う書体を読み込んでいないと、`rendered` に `render.font_unavailable` が届きます。

## 作例：業務アプリ

業務アプリの作例（[`examples/business-app`](examples/business-app/README.md)）で、画面（Vue）とサーバ（Spring Boot と Java のライブラリ）が、1か所に置いた同じ帳票定義を使います。

| 画面         | 内容                                                                                                                            |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------- |
| 帳票の見本   | 用意した帳票を、版と試し刷りのデータを選んで描く。ブラウザで印刷するか、サーバの PDF と並べて見比べる                           |
| 得意先ラベル | 出荷の箱ごとに、得意先ごとに違うラベルをサーバが組み立てる。帳票定義とマスタを足すだけで得意先を増やせる                        |
| 製造現場     | 工程管理票と作業指示書。実績はサーバから配信され、別タブ（別の PC）のモニタも描き直す。作業パックや日次の一括出力はサーバの PDF |

現品票・納品書・請求書・送り状・宛名ラベルなど、作例のすべての帳票と得意先別ラベルは、見どころ・定義・試し刷りのデータ・見本の画像を [`samples`](samples/README.md) にまとめています。取り出して自分のアプリで使うときは、こちらから始めてください。

帳票の見本だけなら、サーバなしで `npm run dev -w paperloom-example-business-app` で開けます。公開用の見本（[https://eightkk.github.io/paperloom/](https://eightkk.github.io/paperloom/)）でも、ブラウザだけで帳票を描いて印刷できます。

## はじめ方

TypeScript の部分は Node.js 22 以上、Java の部分は Java 21 以上と Maven が必要です。Windows・Mac・Linux で動きます。

1. `npm install`：依存ライブラリを入れ、最後にライブラリ（core・vue・testing）を自動でビルドする。
2. `npm run dev -w paperloom-example-business-app`：作例の画面を開く（表示された `http://localhost:5173/` をブラウザで開く）。サーバがなくても、帳票の見本は画面とブラウザの印刷で使える。
3. サーバも動かすときは、書体を取得し（`packages/pdfbox/scripts/download-fonts.sh fonts`）、`mvn install` でライブラリとサーバを作ってから、`examples/business-app/backend` で `mvn spring-boot:run` を実行する（[作例の説明](examples/business-app/README.md)）。
4. 印刷の確認（`render-check`・`print-check`・`compare-renderers`）を使うときは、先に `npm run build` を実行する。Chrome か Edge を自動で探す。見つからないときは環境変数 `CHROME_PATH` に場所を指定する。ページの画像を作るには poppler の `pdftoppm` が必要（なければ PDF だけを出す）。

Windows では、リポジトリの最上位の `dev-start.cmd` と `dev-stop.cmd` をダブルクリックすると、作例の画面とサーバをまとめて起動・停止できます。細かい操作と、検証・確認・生成のコマンドの一覧は[開発のコマンド](docs/commands.md)にあります。

## 文書

| 文書                                                 | 内容                                                                                                                                                          |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [開発標準](docs/development-standards.md)            | コードと帳票定義を書くときの決まり                                                                                                                            |
| [開発のコマンド](docs/commands.md)                   | 検証・確認・生成のコマンドの一覧と、Windows での起動・停止                                                                                                    |
| [構成](docs/architecture.md)                         | パッケージとモジュールの役割、部品の追加手順、サーバーでPDFを作る方法                                                                                         |
| [Java のライブラリ](packages/pdfbox/README.md)       | Java（PDFBox）で PDF を作るときの使い方、指定、確認                                                                                                           |
| [プリンタへ送るライブラリ](packages/print/README.md) | ネットワークのプリンタ・複合機へ直接送るときの使い方、指定、失敗の扱い                                                                                        |
| [帳票の検査の CLI](packages/cli/README.md)           | 業務アプリのリポジトリで帳票を検証・描画・検査するコマンドと、AI エージェント用の手順書                                                                       |
| [業務アプリの作例](examples/business-app/README.md)  | 画面とサーバで帳票定義を共有する作り方、API、動かし方                                                                                                         |
| [帳票のサンプル](samples/README.md)                  | すべての帳票定義と試し刷りのデータ、見本の画像                                                                                                                |
| [帳票定義の書き方](docs/definition-format.md)        | 帳票定義の考え方と書き方。AIに渡す文書                                                                                                                        |
| [帳票定義の項目一覧](docs/definition-reference.md)   | すべての項目の説明（スキーマから生成）                                                                                                                        |
| [設計判断の記録](docs/adr)                           | ブラウザへの印刷の委任、zod を唯一の定義にすること、汎用部品の木構造、Java の描画、プリンタへ直接送ること、ラベルプリンタの言語、描画の記録、期待値による検査 |

## ライセンス

MIT。作例のフォント（BIZ UDゴシックなど）は SIL Open Font License 1.1 です。Java のライブラリが使う PDFBox は Apache License 2.0 です（[THIRD-PARTY-NOTICES](packages/pdfbox/THIRD-PARTY-NOTICES.md)）。
