# 開発のコマンド

リポジトリで使うコマンドの一覧です。はじめて動かすときの手順は [README](../README.md#はじめ方) にあります。

## 1. コマンドの一覧

| コマンド                                                                                         | 内容                                                                                                                                                                                                                                                                                                                     |
| ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `npm install`                                                                                    | 依存ライブラリを入れる                                                                                                                                                                                                                                                                                                   |
| `npm run dev -w paperloom-example-business-app`                                                  | 作例の画面を開く（`/api` はサーバ `http://localhost:8080` に中継する）                                                                                                                                                                                                                                                   |
| `npm run form-preview -- [フォルダ]`                                                             | 帳票定義を業務アプリなしでブラウザに描画する。複数を並べ、部品の位置・項目名・入る文字数の目安を重ねて見せる。保存すると描き直す（[説明](../tools/form-preview/README.md)）                                                                                                                                              |
| `npm run check`                                                                                  | 整形・静的検査・ビルド・型・テストをまとめて確かめる（TypeScript の部分）                                                                                                                                                                                                                                                |
| `mvn install`                                                                                    | Java のライブラリと作例のサーバを作り、テストする（書体のフォルダを環境変数 `PAPERLOOM_FONTS` で渡すと、PDF を作るテストも行う）                                                                                                                                                                                         |
| `npm run validate -- <定義.json> [データ.json]`                                                  | 帳票定義と印字データを検証する（core のビルド後）。`--catalog <catalog.json>` でカタログ全体、`--quiet` で問題のあるファイルだけを出す。オプションの誤り（値がない、知らないオプション、`--dpi` などが正の数でない、`--lint` なしで `--dpi` などを書いた）は終了コード 2                                                 |
| `npm run sample-data -- <定義.json> [データ.json] --out <出力.json>`                             | いちばん厳しい（長い・大きい・多い）試験用の印字データを作る。`inputs` の `maxLength`・`max`・`maxRows` を使う。日付は項目に当てた書式でいちばん長くなる日にする。バーコード・画像の項目は渡したデータの値を使う。データや出力先を読み書きできないときは終了コード 1                                                     |
| `npm run generate-types -- <定義.json> --ts <出力.ts> --java <出力.java> --package <パッケージ>` | `inputs` から印字データの型（TypeScript の interface、Java の record と `toFormData()`）を作る。`--package` は Java のパッケージ名として正しいかを確かめる                                                                                                                                                               |
| `npm run validate -- <定義.json> --lint [--dpi 203] [--min-font-pt 6] [--monochrome]`            | 帳票定義の点検（小さい文字、ドットの半端なバーコード、バーコードの余白、白黒のプリンタでの色）を警告で知らせる                                                                                                                                                                                                           |
| `npm run build:skill`                                                                            | SKILL に同梱する検証スクリプトを core から作り直す（`npm run build` にも含まれる）                                                                                                                                                                                                                                       |
| `npm run schema`                                                                                 | JSON Schema と項目一覧を再生成する（Java のライブラリが使う写しも書き出す）                                                                                                                                                                                                                                              |
| `npm run gs1-syntax`、`npm run font-coverage`                                                    | Java のライブラリが使う GS1 の AI の表（bwip-js を上げた後）と、書体にある文字の表（書体を変えた後）を作り直す                                                                                                                                                                                                           |
| `npm run render-check -- <定義.json> <データ.json>`                                              | 1つの帳票定義を Chrome で描き、検証結果・描画の診断・PDF・ページの画像を出す（ビルド後。帳票定義を書いた後の確認に使う）                                                                                                                                                                                                 |
| `npm run print-check`                                                                            | 作例の一覧のすべての版と試し刷りのデータを Chrome で PDF にし、ページ数を確かめる。検証や描画の診断にエラーがあっても失敗にする（ビルド後。`CHROME_PATH` で Chrome の場所を指定）                                                                                                                                        |
| `npm run compare-renderers -- --fonts <フォルダ>`                                                | 作例の一覧の、試し刷りのデータがある帳票のすべての版を、ブラウザと Java の両方で PDF にし、ページ数と見た目を突き合わせる（ビルド後。Maven と pdftoppm を使う）                                                                                                                                                          |
| `npm run compare-renderers -- --representative`                                                  | 同じ突き合わせを、代表帳票6種類（`scripts/lib/compare-cases.mjs` の `REPRESENTATIVE_FORM_IDS`）だけで行う。どちらも、動かした環境・時間・メモリを出力先の `measurement.json` に残す                                                                                                                                      |
| `npm run compare-definitions -- <変更前.json> <変更後.json> <印字データ.json>`                   | 帳票定義の変更前と変更後を Java で PDF にし、違うところをすべて出す。許容値はなく、1画素でも違えば終了コード1。場所（mm）・違うところを赤くした画像・前後の切り抜きを `output/compare-definitions` に出す。項目を足した変更では、`--data-after` で変更後の印字データを渡す（ビルドは不要。Maven・書体・pdftoppm を使う） |

## 2. Windows で作例をまとめて起動・停止する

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
