# 実帳票のサンプル

作例（[`examples/business-app`](../examples/business-app/README.md)）で作った帳票のうち、請求書・見積書・納品書などの業務の帳票を、取り出して使いやすいようにまとめたものです。データはすべて架空です。

| フォルダ                       | 中身                                                           |
| ------------------------------ | -------------------------------------------------------------- |
| [`catalog.json`](catalog.json) | 帳票の一覧（版と試し刷りのデータの組）。作例のカタログと同じ形 |
| [`definitions`](definitions)   | 帳票定義                                                       |
| [`data`](data)                 | 試し刷りの印字データ                                           |
| [`images`](images)             | 帳票定義と印字データが使う画像（ロゴ・署名）                   |
| [`previews`](previews)         | 1ページ目の見本の画像（`npm run render-check` で描いたもの）   |

## 帳票

| 見本                                                                                              | 帳票                                  | 帳票定義                                                             | 印字データ                                                                                                  | 見どころ                                                                         |
| ------------------------------------------------------------------------------------------------- | ------------------------------------- | -------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------- |
| <img src="previews/qualifiedInvoice.png" width="160" alt="再現：適格請求書（インボイス）">        | 再現：適格請求書（インボイス）        | [qualified-invoice-v1.json](definitions/qualified-invoice-v1.json)   | [38行（2ページ）](data/qualified-invoice.json)                                                              | 登録番号、軽減税率の ※、税率ごとの合計と消費税、ページをまたぐ明細               |
| <img src="previews/estimate.png" width="160" alt="作例：御見積書（明朝・朱）">                    | 作例：御見積書（明朝・朱）            | [estimate-v1.json](definitions/estimate-v1.json)                     | [9行](data/estimate.json)                                                                                   | BIZ UD明朝・朱、和暦、角印、二重線、承認欄                                       |
| <img src="previews/partsQuotation.png" width="160" alt="作例：部品見積明細書（2段の明細）">       | 作例：部品見積明細書（2段の明細）     | [parts-quotation-v1.json](definitions/parts-quotation-v1.json)       | [見積明細 32 件（複数ページ）](data/parts-quotation.json)                                                   | 流し込みの2段の明細、見出しの繰り返し、備考の長い行は上下2段の高さを広げる       |
| <img src="previews/deliveryNote.png" width="160" alt="納品書">                                    | 納品書                                | [delivery-note-v1.json](definitions/delivery-note-v1.json)           | [出荷明細 6 件](data/delivery-note-short.json) [出荷明細 72 件（複数ページ）](data/delivery-note-long.json) | 流し込み、見出しの繰り返し、ページ番号                                           |
| <img src="previews/deliverySet.png" width="160" alt="3枚複写の納品書セット">                      | 3枚複写の納品書セット                 | [delivery-set-v1.json](definitions/delivery-set-v1.json)             | [9行（1部2ページ×3部）](data/delivery-set.json)                                                             | `copies` で控・納品書・受領書の3部、受領印の欄は受領書だけ、控に透かし           |
| <img src="previews/shippingSlip.png" width="160" alt="出荷伝票">                                  | 出荷伝票                              | [shipping-slip-v1.json](definitions/shipping-slip-v1.json)           | [出荷明細 30 件（4ページ）](data/shipping-slip.json)                                                        | 固定行数、頁計・繰越                                                             |
| <img src="previews/purchaseSlip.png" width="160" alt="作例：仕入伝票（2段の明細）">               | 作例：仕入伝票（2段の明細）           | [purchase-slip-v1.json](definitions/purchase-slip-v1.json)           | [仕入明細 14 件（3ページ）](data/purchase-slip.json)                                                        | 固定行数の2段の明細（商品コードと商品名を上下に）                                |
| <img src="previews/chainStoreSlip.png" width="160" alt="再現：チェーンストア統一伝票（2型）">     | 再現：チェーンストア統一伝票（2型）   | [chain-store-slip-v1.json](definitions/chain-store-slip-v1.json)     | [8行（2枚）](data/chain-store-slip.json)                                                                    | 11.5×5インチ、1枚6行、年・月・日に分かれた日付欄、伝票ごとの合計                 |
| <img src="previews/salesLedger.png" width="160" alt="得意先別 売上明細表">                        | 得意先別 売上明細表                   | [sales-ledger-v1.json](definitions/sales-ledger-v1.json)             | [4社・小計付き（2ページ）](data/sales-ledger.json)                                                          | 小計の行（`detailWhen`・`rowStyles`）、繰り返しを消す、最終ページだけの総合計    |
| <img src="previews/payslip.png" width="160" alt="作例：給与明細書（Pゴシック・色分け）">          | 作例：給与明細書（Pゴシック・色分け） | [payslip-v1.json](definitions/payslip-v1.json)                       | [2人分](data/payslip.json)                                                                                  | Pゴシック、勤怠・支給・控除の色分け、連絡事項がある人だけ出す枠（when）          |
| <img src="previews/waybill.png" width="160" alt="作例：送り状（丸ゴシック・橙と紺）">             | 作例：送り状（丸ゴシック・橙と紺）    | [waybill-v1.json](definitions/waybill-v1.json)                       | [2個口](data/waybill.json)                                                                                  | 丸ゴシック・橙と紺、郵便番号の桁枠、NW-7、時間帯の選択表示、クール便の帯（when） |
| <img src="previews/commercialInvoice.png" width="160" alt="作例：Commercial Invoice（英文・紺）"> | 作例：Commercial Invoice（英文・紺）  | [commercial-invoice-v1.json](definitions/commercial-invoice-v1.json) | [7 lines](data/commercial-invoice.json)                                                                     | 英文・紺、当事者欄の枠、HS コード、金額の英字表記、英語の日付                    |
| <img src="previews/packingList.png" width="160" alt="輸出：Packing List（英文・2部）">            | 輸出：Packing List（英文・2部）       | [packing-list-v1.json](definitions/packing-list-v1.json)             | [4 pallets / 40 cartons（1部2ページ×2部）](data/packing-list.json)                                          | 英文、ORIGINAL と COPY の2部（署名は ORIGINAL だけ）、小計の行、危険物の注意の帯 |

## 使い方

- ブラウザで見る：`npm run form-preview -- samples`（ビルド不要。保存すると描き直す）
- 検証する：`npm run validate -- --catalog samples/catalog.json`（core のビルド後）
- PDF と画像にする：`npm run render-check -- samples/definitions/qualified-invoice-v1.json samples/data/qualified-invoice.json`（ビルド後）
- 自分のアプリで使う：`definitions` の帳票定義と `data` の印字データを、[使い方（Vue / Nuxt）](../README.md#使い方vue--nuxt) の `validateDefinition`・`validateRecords`・`PaperloomDocument` に渡す。画像は `resolve-asset` で `samples/` からの相対パスを返す。Java では [Java のライブラリ](../packages/pdfbox/README.md) で同じ帳票定義を PDF にできる

## 直すとき

- ここにあるのは作例の写しです。帳票を直すときは `examples/business-app/forms` の側を直し、同じファイルをここへ写してください。写しが元と同じ中身であることは `test/samples.test.ts` で確かめています。
- 公開した版の帳票定義は書き換えず、`<名前>-v<N+1>.json` を作ります。見本の画像も描き直します。
