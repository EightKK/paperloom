# scripts

確認・生成・起動のためのコマンドです。使い方は[開発のコマンド](../docs/commands.md)にまとめています。

| 場所        | 中身                                                                                                                                                                                                                                                        |
| ----------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `check/`    | 帳票を描いて確かめるコマンド（`render-check`・`print-check`・`compare-renderers`・`compare-definitions`・`form-test`・`form-test-mutations`・`sample-test`・`scan-test`・`baseline`・`baseline-updates`・`cli-package-test`・`skill-task`・`form-preview`） |
| `generate/` | 生成物を作り直すコマンド（JSON Schema と項目一覧・GS1 の表・書体の表・SKILL の検証スクリプト・配布する CLI）                                                                                                                                                |
| `lib/`      | 上のコマンドとリポジトリのテストが使う共通の処理。配布する CLI でも使うものは `packages/cli/src/lib` に置く                                                                                                                                                 |
| `dev.ps1`   | Windows で作例の画面とサーバをまとめて起動・停止する                                                                                                                                                                                                        |
