# Paperloom

業務システムから、多種類のラベルと帳票を発行するためのライブラリです。帳票はJSONの定義で表し、デプロイなしで追加・差し替えできます。帳票定義の作成と修正はAIに任せる前提で作っています。

- 帳票定義（JSON）と印字データを、Vue の画面部品として描画します。画面での表示と印刷は、ブラウザ（Chrome / Edge）の印刷機能に任せます。
- 同じ帳票定義を、Java（Apache PDFBox）でサーバの PDF にもできます。Spring Boot などの業務システムのサーバから、Chromium なしで PDF を作れます。
- サーバで作った PDF は、印刷ダイアログを出さずに、ネットワークのプリンタ・複合機へ直接送れます（IPP・LPR・Raw）。部数・両面・用紙・給紙口を指定できます。PDF を印刷できないラベルプリンタには、SATO の SBPL か Zebra の ZPL のデータにして送れます。
- 帳票定義と印字データの誤りは、場所（JSON Pointer）付きの検証結果で返します。描画したときの文字のはみ出しなども診断できます。

| パッケージ                              | 言語       | 役割                                                                                     |
| --------------------------------------- | ---------- | ---------------------------------------------------------------------------------------- |
| `@paperloom/core`（`packages/core`）    | TypeScript | 帳票定義の形と検証、値の書式、ページ分割、バーコード。画面に依存しない                   |
| `@paperloom/vue`（`packages/vue`）      | TypeScript | Vue の画面部品として描画し、ブラウザで印刷する                                           |
| `paperloom-pdfbox`（`packages/pdfbox`） | Java       | 同じ帳票定義を PDF にする（[説明](packages/pdfbox/README.md)）。形式の検証も行う         |
| `paperloom-print`（`packages/print`）   | Java       | PDF などを、ネットワークのプリンタ・複合機へ直接送る（[説明](packages/print/README.md)） |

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

同じ本体で書式と文言だけを変えた帳票（取引先別・言語別など）は、本体を複製せずに派生定義（`extends`）で作れます。

部品：座標配置の領域（box）、縦・横の並び（stack・row）、文字（書式・均等割付・縮小表示・桁枠）、線、四角形、画像、バーコード（上の13種類）、表（流し込み・固定行数。列ごとにバーコードも描ける）。どの部品にも表示の条件（when）を付けられます。日付は月名・曜日を日本語と英語で出せます（`Dec 4, 2026`・`12月4日（金）`）。製造日時・印刷日時のような日時や、開始時刻のような時刻も、時刻の書式（`2026/12/04 13:07`・`午後 1:07`）で出せます。書体はゴシック・明朝・プロポーショナル・伝統的な明朝・丸ゴシックから選べます。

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
| 帳票の見本   | 下の帳票を、版と試し刷りのデータを選んで描く。ブラウザで印刷するか、サーバの PDF と並べて見比べる                               |
| 得意先ラベル | 出荷の箱ごとに、得意先ごとに違うラベルをサーバが組み立てる。帳票定義とマスタを足すだけで得意先を増やせる                        |
| 製造現場     | 工程管理票と作業指示書。実績はサーバから配信され、別タブ（別の PC）のモニタも描き直す。作業パックや日次の一括出力はサーバの PDF |

帳票の見本で開ける帳票は次のとおりです。「再現」は、公開されている標準帳票や記載要件を参考に、架空のデータで作り直したものです。

| 帳票                                      | 見どころ                                                                                                       |
| ----------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| 現品票（第1版・第2版）                    | 版の管理、ロゴ、QR、縮小表示                                                                                   |
| 納品書                                    | 流し込み、見出しの繰り返し、ページ番号                                                                         |
| 出荷伝票                                  | 固定行数、頁計・繰越                                                                                           |
| 作例：仕入伝票（2段の明細）               | 固定行数の2段の明細（商品コードと商品名を上下に）、No.・単価・金額・備考は上下2段をつないだ欄                  |
| 作例：部品見積明細書（2段の明細）         | 流し込みの2段の明細、見出しの繰り返し、備考の長い行は上下2段の高さを広げる                                     |
| プリンタ確認（寸法・バーコード）          | プリンタの寸法・線・読み取りの確認（[手順](docs/printer-check.md)）                                            |
| 書式の例：設定A・設定B                    | 同じ印字データを `formats`・`texts` で出し分ける。B は A の派生定義                                            |
| 再現：チェーンストア統一伝票（2型）       | 11.5×5インチ、1枚6行、年・月・日に分かれた日付欄、伝票ごとの合計                                               |
| 再現：GS1 物流ラベル（SSCC）              | A5、データタイトル付きの文字情報、GS1-128 を3段（SSCC を最下段）                                               |
| 再現：現品票（JAMA・JAPIA 標準帳票）      | 297×105mm、200mm のミシン目、ISO/IEC 15434 形式のQR、白抜きの受入                                              |
| 再現：検査成績書・英語版                  | A4、1ページ16行、判定のコード変換、承認欄。英語版は派生定義で、表の見出しも `texts` で変える                   |
| 再現：適格請求書（インボイス）            | 登録番号、軽減税率の ※、税率ごとの合計と消費税、ページをまたぐ明細                                             |
| 作例：御見積書                            | BIZ UD明朝・朱、和暦、角印、二重線、承認欄                                                                     |
| 作例：送り状（架空の「ひばり便」）        | 丸ゴシック・橙と紺、郵便番号の桁枠、NW-7、時間帯の選択表示、曜日付きの日付、クール便の帯（when）               |
| 作例：給与明細書                          | Pゴシック、勤怠・支給・控除の色分けと項目の多い格子、連絡事項がある人だけ出す枠（when）                        |
| 作例：製造指図書                          | 白黒の高コントラスト、黄色の注意、手書きの空欄と確認欄（☐）、工程ごとのバーコード、特急の帯（when）            |
| 作例：Commercial Invoice                  | 英文・紺、当事者欄の枠、HS コード、金額の英字表記、英語の日付（`Dec 4, 2026`）                                 |
| 作例：宛名ラベル（A4 12面）               | 伝統的な明朝、ラベル用紙への面付け（使用済みの面を飛ばせる）                                                   |
| 作例：3枚複写の納品書セット               | `copies` で控・納品書・受領書の3部、受領印の欄は受領書だけ、控に透かし                                         |
| 作例：外注加工依頼書（印刷済み用紙）      | 重ね刷り。様式の SVG を下地にして画面で位置を合わせ、印刷では値だけを刷る                                      |
| 作例：検査合格証                          | SVG の飾り枠を下地に、縦書きの本文、再発行のときだけ透かし                                                     |
| 作例：長形3号封筒                         | 縦書きの宛名（番地は文字を立てる）、郵便のカスタマバーコード                                                   |
| 作例：外装ラベル（段ボール）              | ITF-14・PDF417・GS1 DataMatrix、縦に回したバーコード、再発行のときだけ透かし                                   |
| 作例：部品棚ラベル                        | ラベル用紙に棚用・箱用の2部（copies）、縦書きの棚番、回した文字、JAN（短縮）                                   |
| 作例：部品表（BOM）                       | 流し込みの一覧、外枠だけの表、部品番号のバーコードの列                                                         |
| 印刷チェック：バーコード一覧              | 13種類のバーコードを1枚に並べ、読み取りを確かめる                                                              |
| 作例：不適合報告書                        | 写真と承認欄の印影を印字データの値で選ぶ（`image` の `field`）、拡大写真がなければ「写真なし」、承認前は透かし |
| 作例：得意先別 売上明細表                 | 変換の側で入れた小計の行（`detailWhen`・`rowStyles`）、得意先と日付の繰り返しを消す、最終ページだけの総合計    |
| 製造現場：工程管理票（第1版・第2版）      | A4 横、工程・使用材料・検査記録の3つの表、工程ごとの QR、作業中・不良の行の強調（`rowStyles`）                 |
| 製造現場：作業指示書                      | 工程ごとの図を条件で選ぶ、必要な保護具のアイコンだけを出す、手順と急所、図の横の表                             |
| 輸出：Packing List                        | 英文・Pゴシック、ORIGINAL と COPY の2部（署名は ORIGINAL だけ）、パレット・こん包・小計の行、危険物の注意の帯  |
| 輸出：Export Case Mark                    | A5 横、線で描いたダイヤ、荷扱い表示を値で選んで row に詰める、重量物・危険物の表示、SSCC（GS1-128）            |
| 製造現場（英文）：Kanban Cards            | A4 8面のラベル用紙、種類ごとの帯の色、map の書式で選ぶ見出し、縦書きの番地、臨時かんばんの透かし               |
| 製造現場（英文）：Shift Production Report | A4 横・固定行数、頁計・繰越と直の合計、休憩の行を件数から外す、条件で色を変える行と KPI、DRAFT の透かし        |

上のすべての帳票と得意先別ラベルは、定義・試し刷りのデータ・見本の画像を [`samples`](samples/README.md) にまとめています。取り出して自分のアプリで使うときは、こちらから始めてください。

帳票の見本だけなら、サーバなしで `npm run dev -w paperloom-example-business-app` で開けます。公開用の見本（[https://eightkk.github.io/paperloom/](https://eightkk.github.io/paperloom/)）でも、ブラウザだけで帳票を描いて印刷できます。

## はじめ方

TypeScript の部分は Node.js 22 以上、Java の部分は Java 21 以上と Maven が必要です。Windows・Mac・Linux で動きます。

1. `npm install`：依存ライブラリを入れ、最後にライブラリ（core・vue）を自動でビルドする。
2. `npm run dev -w paperloom-example-business-app`：作例の画面を開く（表示された `http://localhost:5173/` をブラウザで開く）。サーバがなくても、帳票の見本は画面とブラウザの印刷で使える。
3. サーバも動かすときは、書体を取得し（`packages/pdfbox/scripts/download-fonts.sh fonts`）、`mvn install` でライブラリとサーバを作ってから、`examples/business-app/backend` で `mvn spring-boot:run` を実行する（[作例の説明](examples/business-app/README.md)）。
4. 印刷の確認（`render-check`・`print-check`・`compare-renderers`）を使うときは、先に `npm run build` を実行する。Chrome か Edge を自動で探す。見つからないときは環境変数 `CHROME_PATH` に場所を指定する。ページの画像を作るには poppler の `pdftoppm` が必要（なければ PDF だけを出す）。

### Windows で作例をまとめて起動・停止する

Windows では、リポジトリの最上位の `dev-start.cmd` と `dev-stop.cmd` をダブルクリックすると、作例の画面とサーバをまとめて起動・停止できます。起動が終わると `http://localhost:5173/` をブラウザで開きます。

- 起動のたびに、足りないものだけを用意する。`node_modules` がない、書体がない、Java のソースがサーバの jar より新しいときに、`npm install`・書体の取得・`mvn install -DskipTests` を行う。
- 画面とサーバは裏で動き、プロセス番号とログは `output\dev` に置く。停止では、このスクリプトで起動したものだけを止める。
- 細かい操作は PowerShell から `scripts\dev.ps1` を使う。

| コマンド                              | 内容                                                                                                         |
| ------------------------------------- | ------------------------------------------------------------------------------------------------------------ |
| `scripts\dev.ps1 start`               | 起動する（`dev-start.cmd` と同じ）                                                                           |
| `scripts\dev.ps1 start -FrontendOnly` | 画面だけを起動する（Java と Maven がなくても使える）                                                         |
| `scripts\dev.ps1 start -Rebuild`      | Java のライブラリとサーバを必ず作り直してから起動する（起動中なら作り直さず、`restart -Rebuild` を案内する） |
| `scripts\dev.ps1 start -NoBrowser`    | 起動後にブラウザを開かない                                                                                   |
| `scripts\dev.ps1 stop`                | 停止する（`dev-stop.cmd` と同じ）                                                                            |
| `scripts\dev.ps1 restart`             | 停止してから起動する（`-Rebuild` を付けると作り直す）                                                        |
| `scripts\dev.ps1 status`              | 起動しているかを表示する                                                                                     |
| `scripts\dev.ps1 logs`                | 画面とサーバのログの末尾を表示する                                                                           |

実行の方針で `.ps1` を実行できないときは、`powershell -ExecutionPolicy Bypass -File scripts\dev.ps1 start` のように実行します（`.cmd` はこの指定を付けて呼び出しています）。

| コマンド                                                                                         | 内容                                                                                                                                                                                                                                                                 |
| ------------------------------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `npm install`                                                                                    | 依存ライブラリを入れる                                                                                                                                                                                                                                               |
| `npm run dev -w paperloom-example-business-app`                                                  | 作例の画面を開く（`/api` はサーバ `http://localhost:8080` に中継する）                                                                                                                                                                                               |
| `npm run form-preview -- [フォルダ]`                                                             | 帳票定義を業務アプリなしでブラウザに描画する。複数を並べ、部品の位置・項目名・入る文字数の目安を重ねて見せる。保存すると描き直す（[説明](tools/form-preview/README.md)）                                                                                             |
| `npm run check`                                                                                  | 整形・静的検査・ビルド・型・テストをまとめて確かめる（TypeScript の部分）                                                                                                                                                                                            |
| `mvn install`                                                                                    | Java のライブラリと作例のサーバを作り、テストする（書体のフォルダを環境変数 `PAPERLOOM_FONTS` で渡すと、PDF を作るテストも行う）                                                                                                                                     |
| `npm run validate -- <定義.json> [データ.json]`                                                  | 帳票定義と印字データを検証する（core のビルド後）。`--catalog <catalog.json>` でカタログ全体、`--quiet` で問題のあるファイルだけを出す。オプションの誤り（値がない、知らないオプション、`--dpi` などが正の数でない）は終了コード 2                                   |
| `npm run sample-data -- <定義.json> [データ.json] --out <出力.json>`                             | いちばん厳しい（長い・大きい・多い）試験用の印字データを作る。`inputs` の `maxLength`・`max`・`maxRows` を使う。日付は項目に当てた書式でいちばん長くなる日にする。バーコード・画像の項目は渡したデータの値を使う。データや出力先を読み書きできないときは終了コード 1 |
| `npm run generate-types -- <定義.json> --ts <出力.ts> --java <出力.java> --package <パッケージ>` | `inputs` から印字データの型（TypeScript の interface、Java の record と `toFormData()`）を作る。`--package` は Java のパッケージ名として正しいかを確かめる                                                                                                           |
| `npm run validate -- <定義.json> --lint [--dpi 203] [--min-font-pt 6] [--monochrome]`            | 帳票定義の点検（小さい文字、ドットの半端なバーコード、バーコードの余白、白黒のプリンタでの色）を警告で知らせる                                                                                                                                                       |
| `npm run build:skill`                                                                            | SKILL に同梱する検証スクリプトを core から作り直す（`npm run build` にも含まれる）                                                                                                                                                                                   |
| `npm run schema`                                                                                 | JSON Schema と項目一覧を再生成する（Java のライブラリが使う写しも書き出す）                                                                                                                                                                                          |
| `npm run gs1-syntax`、`npm run font-coverage`                                                    | Java のライブラリが使う GS1 の AI の表（bwip-js を上げた後）と、書体にある文字の表（書体を変えた後）を作り直す                                                                                                                                                       |
| `npm run render-check -- <定義.json> <データ.json>`                                              | 1つの帳票定義を Chrome で描き、検証結果・描画の診断・PDF・ページの画像を出す（ビルド後。帳票定義を書いた後の確認に使う）                                                                                                                                             |
| `npm run print-check`                                                                            | 作例の一覧のすべての版と試し刷りのデータを Chrome で PDF にし、ページ数を確かめる。検証や描画の診断にエラーがあっても失敗にする（ビルド後。`CHROME_PATH` で Chrome の場所を指定）                                                                                    |
| `npm run compare-renderers -- --fonts <フォルダ>`                                                | 作例の一覧の、試し刷りのデータがある帳票のすべての版を、ブラウザと Java の両方で PDF にし、ページ数と見た目を突き合わせる（ビルド後。Maven と pdftoppm を使う）                                                                                                      |

## 文書

| 文書                                                 | 内容                                                                                                                            |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- |
| [開発標準](docs/development-standards.md)            | コードと帳票定義を書くときの決まり                                                                                              |
| [構成](docs/architecture.md)                         | パッケージとモジュールの役割、部品の追加手順、サーバーでPDFを作る方法                                                           |
| [Java のライブラリ](packages/pdfbox/README.md)       | Java（PDFBox）で PDF を作るときの使い方、指定、確認                                                                             |
| [プリンタへ送るライブラリ](packages/print/README.md) | ネットワークのプリンタ・複合機へ直接送るときの使い方、指定、失敗の扱い                                                          |
| [業務アプリの作例](examples/business-app/README.md)  | 画面とサーバで帳票定義を共有する作り方、API、動かし方                                                                           |
| [帳票のサンプル](samples/README.md)                  | すべての帳票定義と試し刷りのデータ、見本の画像                                                                                  |
| [帳票定義の書き方](docs/definition-format.md)        | 帳票定義の考え方と書き方。AIに渡す文書                                                                                          |
| [帳票定義の項目一覧](docs/definition-reference.md)   | すべての項目の説明（スキーマから生成）                                                                                          |
| [設計判断の記録](docs/adr)                           | ブラウザへの印刷の委任、zod を唯一の定義にすること、汎用部品の木構造、Java の描画、プリンタへ直接送ること、ラベルプリンタの言語 |

## ライセンス

MIT。作例のフォント（BIZ UDゴシックなど）は SIL Open Font License 1.1 です。Java のライブラリが使う PDFBox は Apache License 2.0 です（[THIRD-PARTY-NOTICES](packages/pdfbox/THIRD-PARTY-NOTICES.md)）。
