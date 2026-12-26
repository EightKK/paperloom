# 開発のコマンド

リポジトリで使うコマンドの一覧です。はじめて動かすときの手順は [README](../README.md#はじめ方) にあります。

## 1. コマンドの一覧

| コマンド                                                                                         | 内容                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `npm install`                                                                                    | 依存ライブラリを入れる                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| `npm run dev -w paperloom-example-business-app`                                                  | 作例の画面を開く（`/api` はサーバ `http://localhost:8080` に中継する）                                                                                                                                                                                                                                                                                                                                                                                 |
| `npm run form-preview -- [フォルダ]`                                                             | 帳票定義を業務アプリなしでブラウザに描画する。複数を並べ、部品の位置・項目名・入る文字数の目安を重ねて見せる。ページ・部・行ごとに部品を選んで実際の大きさやはみ出しを確かめ、自動で作った試験データにも切り替えられる。保存すると描き直す（[説明](../tools/form-preview/README.md)）                                                                                                                                                                  |
| `npm run check`                                                                                  | 整形・静的検査・ビルド・型・テストをまとめて確かめる（TypeScript の部分）                                                                                                                                                                                                                                                                                                                                                                              |
| `mvn install`                                                                                    | Java のライブラリと作例のサーバを作り、テストする（書体のフォルダを環境変数 `PAPERLOOM_FONTS` で渡すと、PDF を作るテストも行う）                                                                                                                                                                                                                                                                                                                       |
| `npm run validate -- <定義.json> [データ.json]`                                                  | 帳票定義と印字データを検証する（core のビルド後）。`--catalog <catalog.json>` でカタログ全体、`--quiet` で問題のあるファイルだけを出す。オプションの誤り（値がない、知らないオプション、`--dpi` などが正の数でない、`--lint` なしで `--dpi` などを書いた）は終了コード 2                                                                                                                                                                               |
| `npm run sample-data -- <定義.json> [データ.json] --out <出力.json>`                             | いちばん厳しい（長い・大きい・多い）試験用の印字データを作る。`inputs` の `maxLength`・`max`・`maxRows` を使う。日付は項目に当てた書式でいちばん長くなる日にする。バーコード・画像の項目は渡したデータの値を使う。データや出力先を読み書きできないときは終了コード 1                                                                                                                                                                                   |
| `npm run sample-data -- <定義.json> [データ.json] --cases <フォルダ> [--seed <番号>]`            | 行数の境界・文字の幅・日付・条件の分岐・ラベルの面の試験データ（正常系）と、1か所だけを誤らせた試験データ（異常系）を作る。作る規則は [ADR 0014](adr/0014-generated-sample-cases.md)。同じ `--seed` からは同じデータができる                                                                                                                                                                                                                           |
| `npm run generate-types -- <定義.json> --ts <出力.ts> --java <出力.java> --package <パッケージ>` | `inputs` から印字データの型（TypeScript の interface、Java の record と `toFormData()`）を作る。`--package` は Java のパッケージ名として正しいかを確かめる                                                                                                                                                                                                                                                                                             |
| `npm run validate -- <定義.json> --lint [--dpi 203] [--min-font-pt 6] [--monochrome]`            | 帳票定義の点検（小さい文字、ドットの半端なバーコード、バーコードの余白、白黒のプリンタでの色）を警告で知らせる                                                                                                                                                                                                                                                                                                                                         |
| `npm run paperloom -- parts [--part <共通部品の id か、ファイル>]`                               | 共通部品（`part`）の版ごとに、使っている帳票の版と場所を一覧にする（`npm run pack:cli` の後）。共通部品を直す前に使う                                                                                                                                                                                                                                                                                                                                  |
| `npm run --silent paperloom -- resolve <定義.json> [--out <出力.json>]`                          | 派生定義・共通部品・部品の上書きをすべて反映した帳票定義の JSON を出力する（`npm run pack:cli` の後）                                                                                                                                                                                                                                                                                                                                                  |
| `npm run build:skill`                                                                            | SKILL に同梱する検証スクリプトを core から作り直す（`npm run build` にも含まれる）                                                                                                                                                                                                                                                                                                                                                                     |
| `npm run schema`                                                                                 | JSON Schema と項目一覧を再生成する（Java のライブラリが使う写しも書き出す）                                                                                                                                                                                                                                                                                                                                                                            |
| `npm run gs1-syntax`、`npm run font-coverage`                                                    | Java のライブラリが使う GS1 の AI の表（bwip-js を上げた後）と、書体にある文字の表（書体を変えた後）を作り直す                                                                                                                                                                                                                                                                                                                                         |
| `npm run render-check -- <定義.json> <データ.json>`                                              | 1つの帳票定義を Chrome で描き、検証結果・描画の診断・PDF・ページの画像を出す（ビルド後。帳票定義を書いた後の確認に使う）                                                                                                                                                                                                                                                                                                                               |
| `npm run print-check`                                                                            | 作例の一覧のすべての版と試し刷りのデータを Chrome で PDF にし、ページ数を確かめる。検証や描画の診断にエラーがあっても失敗にする（ビルド後。`CHROME_PATH` で Chrome の場所を指定）                                                                                                                                                                                                                                                                      |
| `npm run compare-renderers -- --fonts <フォルダ>`                                                | 作例の一覧の、試し刷りのデータがある帳票のすべての版を、ブラウザと Java の両方で PDF にし、ページ数と見た目、描画の記録（部品ごとの文字・位置・表示。[ADR 0009](adr/0009-render-trace.md)）を突き合わせる（ビルド後。Maven と pdftoppm を使う）                                                                                                                                                                                                        |
| `npm run compare-renderers -- --representative`                                                  | 同じ突き合わせを、代表帳票6種類（`scripts/lib/compare-cases.mjs` の `REPRESENTATIVE_FORM_IDS`）だけで行う。どちらも、動かした環境・時間・メモリを出力先の `measurement.json` に残す                                                                                                                                                                                                                                                                    |
| `npm run compare-definitions -- <変更前.json> <変更後.json> <印字データ.json>`                   | 帳票定義の変更前と変更後を Java で PDF にし、違うところをすべて出す。許容値はなく、1画素でも違えば終了コード1。場所（mm）・違うところを赤くした画像・前後の切り抜きを `output/compare-definitions` に出す。項目を足した変更では、`--data-after` で変更後の印字データを渡す（ビルドは不要。Maven・書体・pdftoppm を使う）                                                                                                                               |
| `npm run form-test -- [--only <名前>]`                                                           | 作例の帳票に正しい値が出ることを、業務の担当者が確かめた期待値（`samples/tests`）で確かめる。ブラウザと Java の両方の描画の記録を、値・文字・数・表示と非表示・ページ・位置・文字の大きさについて比べる（[ADR 0010](adr/0010-form-tests.md)）。`--only` は期待値ファイルの名前か帳票の id。`--definition <定義.json>`・`--data <データ.json>` で、直した定義や次の版を同じ期待値で確かめる。結果は `output/form-test` に出す（ビルド後。Maven が必要） |
| `npm run form-test-mutations`                                                                    | 帳票定義をわざと誤らせてブラウザと Java で描き、`form-test` の検査が両方で誤りを見つけることを確かめる（ビルド後。Maven が必要）                                                                                                                                                                                                                                                                                                                       |
| `npm run sample-test -- [--only <帳票の id>] [--seed <番号>]`                                    | 帳票定義から試験データを作り、ブラウザと Java で描いて、ページ数・行の欠落と重複・文字のはみ出し・描画の診断を確認する。誤りのあるデータは、想定した診断だけが出ることを確認する（先に `npm run pack:cli` を実行する。全帳票で約4分）。結果は `output/paperloom/samples`（[ADR 0014](adr/0014-generated-sample-cases.md)）                                                                                                                             |
| `npm run scan-test -- [--only <名前>]`                                                           | 作例のバーコードを Java で描いた PDF（600dpi）から読み取り、元の値と比べる。ラベル（`samples/scan-tests.json`）は、SBPL・ZPL のデータも 203・300・600dpi で読み取る（[ADR 0012](adr/0012-barcode-scan-tests.md)）。結果は `output/scan-test/result.json`（ビルド後。Maven・poppler が必要）                                                                                                                                                            |
| `npm run baseline -- <create\|compare\|check-change <変更許可.json>\|approve>`                   | 作例の帳票を描き、承認済みの描画結果（`samples/baselines`）と比べる（[ADR 0011](adr/0011-approved-baselines.md)）。`create` は承認の候補を `output/baselines` に書き出し、`compare` は基準と比べ、`check-change` は帳票の新しい版を変更許可ファイル（`samples/changes`）と照合し、`approve` は候補を基準に写す。基準を書き換えるのは `approve` だけ（ビルド後。Maven・poppler が必要）                                                                 |
| `npm run baseline-updates -- <参照>`                                                             | 指定したブランチかコミットから更新された、承認済みの基準を一覧にする。CI がプルリクエストで使う                                                                                                                                                                                                                                                                                                                                                        |
| `npm run build:cli`、`npm run pack:cli`                                                          | 業務アプリに配布する CLI（[説明](../packages/cli/README.md)）を作る。`build:cli` は `packages/cli/dist` だけを作る（`npm run build` にも含まれる）。`pack:cli` は Java のライブラリも入れて `output/cli` に tgz を作る（Java 21 と Maven が必要）                                                                                                                                                                                                      |
| `npm run paperloom -- <コマンド>`                                                                | 業務アプリに配布する CLI を、作例（`paperloom.config.json`）に対して実行する。描画するコマンドは、先に `npm run pack:cli` が必要                                                                                                                                                                                                                                                                                                                       |
| `npm run skill-task -- <prepare\|check> <create\|update\|review> <フォルダ>`                     | 帳票作成の手順書（SKILL）の練習課題を準備し、AI が作業した結果を判定する（`pack:cli` の後。[説明](../test/skill-tasks/README.md)）。`self-test` は、判定そのものを確かめる                                                                                                                                                                                                                                                                             |
| `npm run cli-package-test`                                                                       | `pack:cli` で作った tgz を空のプロジェクトにインストールし、本体のソースなしで全コマンドが動くこと、不足や誤りのときに決めた終了コードになることを確認する（約30秒）                                                                                                                                                                                                                                                                                   |

## 2. 帳票の作成・修正・レビューの手順

業務アプリのリポジトリでも、このリポジトリの作例でも、同じコマンドを使います。描画するコマンドを使う前に、`npm run paperloom -- doctor` で必要なものを確認します。AI に作業を任せるときの詳しい手順は、[帳票作成の手順書](../.claude/skills/paperloom-form-authoring/SKILL.md)にあります。

### 新規作成

1. 帳票定義と印字データを作り、`npm run paperloom -- validate <定義.json> <データ.json> --lint --dpi <解像度>` で検証する。
2. `npm run paperloom -- render <定義.json> <データ.json>` で描画し、すべてのページ画像を確認する。
3. 帳票の一覧（`catalog.json`）に登録し、`npm run paperloom -- sample-test --only <帳票の id>` で、長い文字や行数の境界を検査する。
4. `npm run paperloom -- verify --only <帳票の id>` を実行する。新しい帳票は未承認なので、比較だけが不合格になる。
5. 人がページ画像を確認し、`npm run paperloom -- approve --only <帳票の id>` で承認する。
6. 誤ると困る番号・合計・バーコードは、業務の担当者が確認した値を期待値ファイルに書く。

### 既存の帳票の修正

1. 変更前に `verify --only <帳票の id>` を実行し、もともと不合格のものがないことを確認する。
2. 依頼された変更だけを、変更許可ファイルに書く。
3. 前の版を複製して、次の版を作る。公開済みの版は変更しない。
4. `validate`・`sample-test`・`verify` を実行する。前の版は合格のままで、新しい版だけが未承認になる。
5. `npm run paperloom -- diff --baseline <承認済みのフォルダ> --candidate <出力先> --plan <変更許可.json>` で、依頼した変更のほかに違いがないことを確認する。
6. 人がページ画像を確認して承認する。

### レビュー

1. 依頼の内容と、変更許可ファイルの内容が一致することを確認する。
2. 公開済みの版・期待値・承認済みの描画結果・上限値が、一緒に変更されていないことを確認する。
3. 次の検査を、途中で不合格になってもすべて実行する。見つかる誤りが、それぞれ違うため。

   | コマンド        | 見つかる誤り                               |
   | --------------- | ------------------------------------------ |
   | `validate`      | 定義と印字データの誤り、印刷に向かない指定 |
   | `verify`        | 値の誤り、参照する項目の取り違え           |
   | `sample-test`   | 長い文字のはみ出し、行の欠落と重複         |
   | `diff --plan …` | 依頼にない変更                             |

4. ページ画像を見て、重なり・読みにくさ・文言の誤りを確認する。

### 不合格のとき

- 終了コード 1 は帳票などの不適合、2 は引数か設定の誤り、3 は必要なものの不足です。2 と 3 は、検査していないので合格ではありません。
- 承認済みの描画結果・期待値・上限値・許容差・変更許可を変えて、合格にしないでください。
- 帳票定義を直せないときは、帳票の id と版、部品の `id` か場所、違いの内容、原因を報告し、判断が必要な点を担当者に確認します。

## 3. Windows で作例をまとめて起動・停止する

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
