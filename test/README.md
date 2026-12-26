# test

パッケージをまたぐテストと、2つの描画（TypeScript と Java）が共通で使う入力と期待値です。パッケージの中だけで確かめられるテストは、各パッケージの `test`（Java は `src/test`）に置きます。

| 場所           | 中身                                                                                                                                        |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| `parity/`      | core と Java のテストが両方で読む入力と期待値（検証・書式・バーコードなど）                                                                 |
| `rendering/`   | Chrome で描いて確かめるテスト。`page-overflow/`・`print-pages/` の入力と期待値は Java のテストも読む。`scan/` は `npm run scan-test` の入力 |
| `consistency/` | 生成物・写し・SKILL・サンプル・ESLint の設定が、元のデータや開発標準と合っていることを確かめるテスト                                        |
| `skill-tasks/` | 帳票作成の手順書（SKILL）の練習課題（[説明](skill-tasks/README.md)）                                                                        |
| `scripts/`     | `scripts/` のコマンドと共通の処理のテスト                                                                                                   |

`rendering/renderer-comparison-candidate.json` は、全帳票の `compare-renderers` の初回の結果と、そのときの環境・時間・メモリの記録（出力先の `measurement.json` の写し）です。人が確かめていない承認候補（`approved` は `false`）なので、合否の判定には使いません。
