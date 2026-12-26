# paperloom-pdfbox

帳票定義（JSON）と印字データ（JSON）から、Apache PDFBox で PDF を作る Java ライブラリです。
ブラウザやヘッドレス Chrome を使わずに、Java のプロセスの中だけで帳票を PDF にします。

- 依存は PDFBox と Jackson だけです（Jackson は Spring Boot に同梱されています）。
- バーコード13種類、SVG と WebP の画像の読み込みは自前で実装しています。
- 帳票定義は、Paperloom の帳票定義の形式（formatVersion 1）で書きます。描く前に、形式の規則で帳票定義と印字データを検証します。
- 描けなかった部品（バーコードにできない値、読めない画像）は、ブラウザと同じ形の検証結果で知らせます。発行用に、そのときは PDF を作らない指定（`strict`）もあります。

## できること

| 項目           | 内容                                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| -------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| ページの分け方 | `single`（1件1ページ）・`flow`（流し込み。改ページ、表の見出しの繰り返し、ページ番号）・`fixedRows`（決まった行数ごとにページを分ける。頁計・繰越）・`labelSheet`（ラベル用紙に並べる。使用済みの面を飛ばせる）                                                                                                                                                                                                                                                                                    |
| 部品           | `box`・`stack`・`row`・`text`・`rect`・`line`・`rule`・`spacer`・`image`・`barcode`・`table`・`fixedTable`                                                                                                                                                                                                                                                                                                                                                                                         |
| 文字           | 折り返し（`wrap`）・1行で切る（`clip`）・枠に収まるまで縮める（`shrink`）・折り返してから縮める（`wrapShrink`）、左・中央・右揃えと均等割付（`distribute`）、縦の揃え、桁枠（`cells`）、太字、行の高さ、縦書き（`writingMode`・`textOrientation`）、回転（`rotateDeg`）                                                                                                                                                                                                                            |
| 書式           | 数値（3桁区切り・小数の桁・0埋め・負の数の表し方）、日付（日本語・英語の月名と曜日、和暦）、桁そろえ、コードの対応表                                                                                                                                                                                                                                                                                                                                                                               |
| 参照           | 印字データの項目、`$page.*`（ページ番号・最終ページ・頁計・繰越）、`$list.*`（行数・合計）、`$record.*`、`$copy.*`（複写式の部）、`$text.名前`                                                                                                                                                                                                                                                                                                                                                     |
| 用紙           | 複写式（`copies`。1件を「納品書・受領書・控」のように部の数だけ描く）、下地（`background`。印刷済みの用紙への重ね刷り）、透かし（`watermark`）                                                                                                                                                                                                                                                                                                                                                     |
| 画像           | PNG・JPEG・GIF・BMP・WebP（可逆・非可逆・透明）・SVG（ベクターのまま PDF に描く）。印字データの値で選ぶ画像（`image` の `field`、流し込みの表の列の `image`）                                                                                                                                                                                                                                                                                                                                      |
| バーコード     | QR コード・DataMatrix・GS1 DataMatrix・PDF417・Code 128・GS1-128・Code 39・NW-7・JAN（EAN-13・EAN-8）・UPC-A・ITF-14・郵便のカスタマバーコード。モジュールの幅の指定（`moduleMm`）                                                                                                                                                                                                                                                                                                                 |
| 検証           | 帳票定義と印字データを、形式の規則（JSON Schema と配置・参照の規則）で確かめる。問題は `code`・`path`（JSON Pointer）・`message` で返す                                                                                                                                                                                                                                                                                                                                                            |
| 出力           | 複数の帳票を1つの PDF にまとめる、1件ずつ（決まった件数ずつ）別の PDF に分ける、しおり、ほかの PDF（約款・図面）をつなぐ、PNG・TIFF（FAX 用の白黒 G4）の画像、ラベルプリンタの言語（SBPL・ZPL）、PDF/A-2b、パスワードと印刷・複製・編集の制限（AES 256 ビット）、印字位置の補正、省メモリ                                                                                                                                                                                                          |
| その他         | 名前付きの書式（`formats`）と文言（`texts`）、派生定義（`extends`。部品の上書き `overrides` を含む）、共通部品（`part`）、表示の条件（`when`）、表の列のバーコード、行の書式（`rowStyles`）、流し込みの表のグループの見出しと改ページの指定（`group`・`rowBreaks`）、列をまたぐ見出しと横に結合したセル（`headerGroups`・`mergedCells`）、行の最低の高さ（`minRowHeightMm`）、見出しとセルの揃え（`headerAlign`・`verticalAlign`）、同じ値の省略（`hideRepeated`）、明細の行の条件（`detailWhen`） |

## できないこと

| 項目                                             | 扱い                                                                                                                                                                                                                                                                                               |
| ------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| アニメーションの WebP・CMYK の JPEG を含む PDF/A | アニメーションの WebP は「画像なし」の印を描きます。CMYK の JPEG は描けますが、PDF/A（sRGB）の規則に合わないので、PDF/A では RGB の画像を使ってください                                                                                                                                            |
| SVG の一部の機能                                 | 図形・パス・線・塗り・グラデーション・切り抜き・文字・`use`・`transform`・`viewBox`・`style` 要素の簡単な規則・埋め込みの画像（data:）を描きます。フィルター・マスク・パターン・マーカー・外部ファイルの画像は描きません。SVG を用意するときに避ける書き方は、下の「SVG で使えない指定」にあります |
| 書体にない文字                                   | 代わりのフォント（後述）にもないときは、その文字の幅だけ空けて描きません                                                                                                                                                                                                                           |
| JPEG の EXIF の向き                              | 向き（Orientation 1〜8）を直して描きます（ブラウザの img と同じ）。画素は作り直さず、描くときに回す・反転するので画質は変わりません。向き 5〜8 は縦と横が入れ替わるので、`contain`・`cover` の縦横の比も直した後の形で決めます。PNG・WebP の向きの情報は、ブラウザと同じく扱いません               |
| 大きすぎる画像・壊れた画像                       | 1辺が 16384 画素を超える、または 4000 万画素を超える画像と、読めない画像・SVG（上限を超える入れ子・`use` の展開を含む）は「画像なし」の印を描きます。帳票全体は止めません                                                                                                                          |
| フォント                                         | TrueType のアウトラインを持つ `.ttf` だけを使えます（`.otf`（CFF）と `.ttc` は使えません）                                                                                                                                                                                                         |

### SVG で使えない指定

次の指定は、エラーにせず「描き方」の列のとおりに描きます。結果がブラウザと違うので、作図ソフトで図形や文字をパスに変換するか、使わない形で書き出してください。

| 指定                                                                        | 描き方                                                                       |
| --------------------------------------------------------------------------- | ---------------------------------------------------------------------------- |
| CSS（`style` 要素・`style` 属性）の `transform`                             | 無視します。`transform` 属性は使えます                                       |
| CSS の子孫・子の選択子（`g rect`・`g > rect`）、`!important`                | 選択子の規則は当てません。`!important` は優先の順を変えません                |
| `font` の一括指定                                                           | 無視します。`font-family`・`font-size`・`font-weight` を分けて書いてください |
| `letter-spacing`・`dominant-baseline`、文字ごとの `x` の並び                | 無視します。`x` が並んでいれば、最初の値だけを使います                       |
| 文字の線のグラデーション                                                    | 最初の色の区切りの色で引きます                                               |
| `vector-effect`                                                             | 無視します。線の太さも、図形と一緒に拡大・縮小します                         |
| グラデーションの `spreadMethod`・`stop-opacity`                             | 無視します。端の色を外側へ延ばし、色の区切りは不透明として描きます           |
| まとまり（`g`）の `opacity`                                                 | 中の図形1つずつに掛けます。重なったところは濃くなります                      |
| `clipPath` の中の文字、図形でない要素の `clipPathUnits="objectBoundingBox"` | 切り抜かずに描きます                                                         |
| `switch` の `systemLanguage`                                                | サーバの言語によらず、日本語（`ja`）の候補を選びます                         |

## 必要なもの

- Java 21 以上
- 帳票の6書体の TTF（Regular と Bold）。Google Fonts で SIL Open Font License 1.1 で配布されています。

```sh
scripts/download-fonts.sh fonts
```

取得する書体の版は固定しています。書体が更新されると字の形や幅が変わり、帳票を直していないのに結果が変わるためです。取得したファイルは `scripts/fonts.sha256` のハッシュで確かめます。

| 書体のキー  | ファイル                                          |
| ----------- | ------------------------------------------------- |
| `gothic`    | BIZUDGothic-Regular.ttf・BIZUDGothic-Bold.ttf     |
| `mincho`    | BIZUDMincho-Regular.ttf・BIZUDMincho-Bold.ttf     |
| `pgothic`   | BIZUDPGothic-Regular.ttf・BIZUDPGothic-Bold.ttf   |
| `pmincho`   | BIZUDPMincho-Regular.ttf・BIZUDPMincho-Bold.ttf   |
| `oldmincho` | ZenOldMincho-Regular.ttf・ZenOldMincho-Bold.ttf   |
| `rounded`   | ZenMaruGothic-Regular.ttf・ZenMaruGothic-Bold.ttf |

帳票で使う書体の分だけあれば足ります。帳票定義に `font` がないときは `gothic` を使います。

ファイル名の一覧（12 個）は `FontLibrary.fileNames()` で得られます。書体のファイルがそろっているかをアプリで確かめるときに使います（作例のサーバの `FontFiles` が使っています）。

## 使い方

### ビルド

このフォルダか、リポジトリの最上位（作例のサーバも一緒に作る）で実行します。

```sh
mvn install
```

```xml
<dependency>
  <groupId>dev.paperloom</groupId>
  <artifactId>paperloom-pdfbox</artifactId>
  <version>0.1.0</version>
</dependency>
```

### Spring Boot のバッチから使う

`PaperloomPdf` は1つ作れば、複数のスレッドから同時に使えます。

```java
@Configuration
class PaperloomConfig {

  @Bean
  PaperloomPdf paperloomPdf() {
    return PaperloomPdf.builder()
        .fonts(FontLibrary.fromDirectory(Path.of("/opt/app/fonts")))
        .assetDirectory(Path.of("/opt/app/forms"))
        .build();
  }
}
```

```java
@Service
class SlipPrinter {

  private final PaperloomPdf paperloomPdf;

  SlipPrinter(PaperloomPdf paperloomPdf) {
    this.paperloomPdf = paperloomPdf;
  }

  byte[] print(Path definitionFile, String recordsJson) {
    FormDefinition definition = DefinitionLoader.load(definitionFile);
    List<FormData> records = FormData.listFromJson(recordsJson);
    return paperloomPdf.render(definition, records);
  }
}
```

- 帳票定義をデータベースや S3 から読むときは、`DefinitionLoader.fromJson(json, reference -> 基の定義か共通部品の JSON)` を使います。帳票定義のファイルからの相対パスを受け取り、基の帳票定義（`extends`）か共通部品（`part` の `file`）の JSON を返す関数を渡します（派生定義を使わないなら、何もしない関数でかまいません）。
- 画像をファイル以外から読むときは、`assets(src -> バイト列)` を使います。
- フォントを jar に入れるときは、`FontLibrary.fromClasspath("fonts/")` を使います。

### 描くときの指定（RenderOptions）

印刷する環境や用途ごとに変える値は、`RenderOptions` で渡します。

```java
RenderOptions options = RenderOptions.builder()
    .labelSkip(5)                    // ラベル用紙の使用済みの面を飛ばす
    .printOffsetMm(0.5, -0.3)        // プリンタの印字位置のずれを補正する（右・下が正）
    .build();
byte[] pdf = paperloomPdf.render(definition, records, options);
```

| 指定                            | 内容                                                                                      |
| ------------------------------- | ----------------------------------------------------------------------------------------- |
| `labelSkip(面の数)`             | ラベル用紙（`labelSheet`）の1枚目の、使用済みの面の数                                     |
| `printOffsetMm(右, 下)`         | 内容をずらす距離（mm）。下地は動かさない                                                  |
| `previewBackground(true)`       | 印刷しない下地（`background` の `print: false`）も描く。画面で位置を確かめる PDF にする   |
| `pdfA(true)`                    | PDF/A-2b（長期保存用）にする                                                              |
| `protection(PdfProtection)`     | パスワードと制限。PDF/A と一緒には指定できない                                            |
| `title(題名)`・`author(作成者)` | 文書のプロパティ。題名を省くと帳票定義の `title`                                          |
| `lowMemory(true)`               | ページの中身を一時ファイルに置き、メモリーを節約する（数千ページの PDF を作るとき）       |
| `bookmarks(true)`               | しおりを付ける。印字データ1件ごとに、その最初のページを「N 件目」で指す                   |
| `bookmarkField(項目名)`         | しおりを付け、1件ごとの題名を `values` の項目の値にする（納品番号・得意先名など）         |
| `appendPdf(題名, PDF)`          | 帳票の後ろにほかの PDF（約款・図面など）のページをつなぐ。何度でも呼べる                  |
| `onRenderIssue(関数)`           | 描くときに見つけた問題（描けなかった部品）を受け取る（後述）                              |
| `strict(true)`                  | 描けない部品や文字が1つでもあれば、PDF を作らずに `RenderException` を投げる（発行用）    |
| `onRenderTrace(関数)`           | どこに何を描いたかの記録を受け取る（[描画の記録](#描画の記録)）。指定しなければ記録しない |
| `traceValues(true)`             | 描画の記録に、印字データの値と描いた文字を含める                                          |

```java
PdfProtection protection = PdfProtection.builder()
    .userPassword("1234")      // 開くときのパスワード（省略すると誰でも開ける）
    .allowCopying(false)       // 文字の複製を禁止する
    .allowEditing(false)       // 編集を禁止する
    .build();
```

制限を外せる権限者のパスワード（`ownerPassword`）を省くと、推測できない値を作って使います。制限は PDF を開くソフトが守ることで働きます。

### まとめて出力する

種類の違う帳票を1つの PDF にまとめるときは `renderAll`、印字データを別々の PDF に分けるときは `renderEach` を使います。

```java
// 見積書・部品表・合格証を1つの PDF に（並べた順にページが続く）
byte[] pdf = paperloomPdf.renderAll(
    List.of(FormJob.of(estimate, estimateRecords), FormJob.of(bom, bomRecords), FormJob.of(certificate, certificateRecords)),
    RenderOptions.builder().title("出荷書類一式").build());

// 取引先ごとの請求書を1件ずつ別の PDF に
List<byte[]> invoices = paperloomPdf.renderEach(invoice, invoiceRecords, RenderOptions.DEFAULT);

// 1万件の伝票を、1000件ずつのファイルに書き出す
paperloomPdf.renderEach(slip, slipRecords, 1000, RenderOptions.builder().lowMemory(true).build(),
    (index, chunk) -> Files.newOutputStream(Path.of("out", String.format("slip-%03d.pdf", index + 1))));
```

- 検証は、描く前に全件をまとめて行います。
- `flow` の帳票のページ番号は、帳票ごとに 1 から数えます。
- `flow` の帳票の表（`table`）は、本体の `stack` に置くと行の間で改ページします。1ページより高い行（2段の明細では1件）は、ブラウザと同じく、セルの文字を文字の行の境で分けて続きを次のページに描きます。`row` の中の `stack` に置いた表（図の横の工具の一覧など）は、`row` ごと途中で分けずに描きます。
- `renderAll` では、ラベル用紙の使用済みの面を `FormJob` ごとに指定します（`new FormJob(定義, データ, 面の数)`）。

### しおりと、ほかの PDF をつなぐ

```java
byte[] pdf = paperloomPdf.renderAll(
    List.of(FormJob.of(invoice, invoiceRecords), FormJob.of(deliveryNote, deliveryRecords)),
    RenderOptions.builder()
        .bookmarkField("customerName")                      // 1件ごとのしおりの題名を得意先名にする
        .appendPdf("取引約款", Files.readAllBytes(termsPdf)) // 最後に約款のページをつなぐ
        .build());
```

- しおりは、帳票が1つなら1件ごとに最上位に並べ、複数なら帳票ごと（帳票定義の `title`）の下に並べます。つないだ PDF にも、渡した題名でしおりを付けます。
- つなぐ PDF のページは、そのまま後ろに足します（大きさ・向きは元のまま）。パスワードの付いた PDF、PDF として読めないものは `IllegalArgumentException` です。
- `pdfA(true)` と一緒に使うときは、つなぐ PDF も PDF/A-2b にそろえてください。ライブラリは中身を確かめません。

### 画像にする

作った PDF を、ページごとの PNG か、複数ページの TIFF にします（FAX で送る、画像で保管する）。画像には解像度を書き込むので、印刷すると帳票の大きさ（mm）のまま出ます。

```java
byte[] pdf = paperloomPdf.render(definition, records);
List<byte[]> pages = PdfImages.toPng(pdf, 200, PdfImages.Color.GRAY);         // ページごとの PNG
byte[] fax = PdfImages.toTiff(pdf, 200, PdfImages.Color.BLACK_AND_WHITE);      // 白黒の TIFF（CCITT G4）
```

| 色                | 内容                                                        |
| ----------------- | ----------------------------------------------------------- |
| `COLOR`           | カラー。TIFF は LZW で圧縮                                  |
| `GRAY`            | 灰色（8 ビット）。TIFF は LZW で圧縮                        |
| `BLACK_AND_WHITE` | 白黒の2値。TIFF は FAX と同じ CCITT G4 で圧縮（小さくなる） |

- 解像度は 72〜1200dpi です。画素の数の端数は切り捨てます（70mm を 203dpi で 559 画素）。

### ラベルプリンタの言語にする

PDF を印刷できないラベルプリンタには、作った PDF を、SATO の SBPL か Zebra の ZPL のデータにして送ります（[ADR 0008](../../docs/adr/0008-label-printer-languages.md)）。ページをプリンタの解像度の白黒の画像にし、画像を描く命令だけでデータを作るので、文字・バーコード・書体は PDF と同じ見た目のままです。プリンタに日本語の書体を入れる必要もありません。

```java
int dpi = 203;
// バーコードをプリンタのドットの格子に揃えて描く。LabelPrinterData に渡す解像度と同じにする。
byte[] pdf = paperloomPdf.render(definition, records, RenderOptions.builder().labelPrinterDpi(dpi).build());
byte[] sbpl = LabelPrinterData.create(pdf, LabelPrinterData.Language.SBPL, dpi, 1); // 解像度、1枚ごとの部数
NetworkPrinter.of("socket://192.168.1.30").print(PrintDocument.of(sbpl, PrintDocument.FORMAT_RAW));
```

| 言語   | 画像の命令                        | ラベルの大きさ | 部数  |
| ------ | --------------------------------- | -------------- | ----- |
| `SBPL` | 図形の命令の2進（`GB`）           | `A1`（ドット） | `Q`   |
| `ZPL`  | `^GFA`（16進の文字と ZPL の圧縮） | `^PW`・`^LL`   | `^PQ` |

- 1ページを1枚のラベルにします。ラベルの幅と長さは、帳票定義の用紙の大きさから決めます。
- 解像度に既定の値はありません。プリンタの解像度を必ず渡してください。機種の解像度はメーカーで違います（SATO は 203・305・609dpi、Zebra は 203・300・600dpi）。違う解像度のデータを送ると、ラベルが伸び縮みします（305dpi の機種に 300 で作ると約1.6%縮み、60mm が約 59.1mm になる）。
- 203・305・609（と 152・406）は、1mm あたり 6・8・12・16・24 ドットの呼び名なので、その密度（203 なら 203.2dpi）で描きます。203 のまま描くと少しずつずれ、バーコードの途中の棒が1ドット増減します。ラベルの幅と長さのドットは、用紙の大きさに密度を掛けて四捨五入します（70mm を 203dpi で 560 ドット）。
- PDF は `RenderOptions.builder().labelPrinterDpi(dpi)` を付けて描きます。バーコードの位置を最大で半ドット動かしてドットの格子に揃え、棒の縁がドットの途中に来て棒ごとに太さが変わるのを防ぎます。
- バーコードは `moduleMm` をプリンタのドットの整数倍にします（8 ドット/mm は 0.125mm、12 ドット/mm は 0.0833mm の倍数）。
- 灰色はしきい値（半分の明るさ）で白か黒に分けます。ディザはかけません（バーコードと細い線の縁がぼけないように）。写真や淡い塗りは、白黒で見え方を確かめてください。
- 濃度・速度・カッター・剥離などは命令に入れず、プリンタの設定に従います。印字位置のずれは、PDF と同じ `printOffsetMm` で直します。
- ZPL の `^GF` 1つのバイトの数は 99999 までなので、大きなラベル（100×150mm を 203dpi で 120000 バイト）は横の帯に分けて描きます。
- 部数は 1〜99999 です。ページがその言語で描ける大きさ（SBPL は横 7992 ドット・縦 7992 ドット、ZPL は 32000 ドット）を超えるときは `IllegalArgumentException` です。
- 命令は、各社の説明書をもとに作り、データを読み戻すテストで確かめています。実機ではまだ確かめていないので、使う機種で [プリンタの確認](../../docs/printer-check.md) の帳票を送って確かめてください。

### 検証

`render` は、描く前に帳票定義と印字データを検証し、エラーがあれば `ValidationException`（`issues()` で一覧）を投げます。検証だけをするときは `validate` を使います。

```java
List<Issue> issues = paperloomPdf.validate(definition, records);
for (Issue issue : issues) {
  System.out.println(issue.severity() + " " + issue.code() + " " + issue.path() + " " + issue.message());
}
```

| code の例                            | 内容                                                       |
| ------------------------------------ | ---------------------------------------------------------- |
| `schema.invalid`                     | 形や型の誤り、知らない項目、範囲外の値                     |
| `layout.out_of_bounds`               | 部品が枠や描ける領域からはみ出す                           |
| `layout.background_margin`           | 下地を使う帳票の余白が 0 でない                            |
| `reference.unknown_field`            | `inputs` にない項目を参照している                          |
| `reference.copy_value_not_available` | `copies` のない帳票で `$copy.*` を参照している             |
| `data.missing_required`              | 必須の値が印字データにない                                 |
| `data.type_mismatch`                 | 印字データの値の型が `inputs` の型と違う                   |
| `data.too_long`・`data.out_of_range` | `inputs` の上限・下限（`maxLength`・`min`・`max`）を超える |
| `data.barcode_invalid`（警告）       | バーコードにできない値（GS1 のチェックデジットなど）       |
| `data.unsupported_character`（警告） | 値を印字する文字が、その値を描く部品の書体にない           |

検証済みのものを大量に描くときは、`PaperloomPdf.builder().validate(false)` で検証を止めると、その分だけ速くなります。

### 描けなかった部品

描くときに分かる問題（バーコードにできない値、`moduleMm` では枠に収まらないバーコード、読めない画像）は、既定では部品の代わりに赤い破線の枠と理由を描き、PDF を作ります（画面で確かめるプレビュー用）。問題は、ブラウザの描画の診断（`@paperloom/vue` の `collectDiagnostics`）と同じ `code`・`path`・`message` の検証結果（`RenderIssue`）で受け取れます。

```java
List<RenderIssue> issues = new ArrayList<>();
byte[] pdf = paperloomPdf.render(definition, records, RenderOptions.builder().onRenderIssue(issues::add).build());
issues.forEach(issue -> log.warn(issue.toString()));
```

| `RenderIssue`   | 内容                                                                                                                                                                             |
| --------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `issue()`       | 問題（`Issue`）。`path` は帳票定義の中の部品の場所（`/body/children/1`。表の列のバーコードと画像は `/body/children/2/columns/1`）。部品に `id` があれば `componentId()` で分かる |
| `jobIndex()`    | `renderAll` に渡した帳票の何番目か（0 から）。`render`・`renderEach` では 0                                                                                                      |
| `recordIndex()` | 何件目の印字データか（0 から。印字データの検証結果の場所 `/件の番号` と同じ）。`renderEach` でも分ける前の一覧での位置                                                           |
| `pageNumber()`  | 出力した PDF の何ページ目か（1 から）。`renderEach` では分けた PDF ごとに数える                                                                                                  |

| code の例                 | 内容                                                                                                                                       |
| ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| `render.barcode_invalid`  | バーコードにできない値・空の値、`moduleMm` では枠に収まらない                                                                              |
| `render.asset_missing`    | 画像（`image`・表の列の画像・下地）を読めない。パスの形が誤っている値も含む                                                                |
| `layout.not_allowed_here` | 置けない場所の部品（`stack` の中の `line` など）。検証を止めて描いたときだけ                                                               |
| `render.page_overflow`    | 大きさの決まった帳票で、部品が描ける領域（`labelSheet` ではラベル1面）からはみ出す。はみ出した部分は描かない                               |
| `render.row_too_tall`     | 改ページの指定（`group`・`rowBreaks`）がある表の行が、1行だけで1ページに収まらない。`strict` でなければ、文字の行の境で分けて描く          |
| `render.missing_glyph`    | どの書体にもない文字があり、その文字が欠ける（幅だけ空ける）。固定の文言・表の見出し・透かし・SVG の中の文字も含む。ブラウザでは知らせない |

- `render.page_overflow` の場所は、はみ出した部品のうちいちばん内側の部品です（ブラウザの診断と同じ）。`single`・`fixedRows`・`labelSheet` で確かめ、`flow` では確かめません。
- 同じ件の同じ部品の同じ問題は、複写式の部や固定行数の帳票のページが変わっても1件にまとめます。件が違えば別に知らせます。`render.missing_glyph` は、文字が違えば別に知らせます。
- 文字のはみ出し（`render.text_overflow`）と、row の幅からのはみ出し（`render.row_overflow`）は、Java では知らせません。ブラウザの描画（`render-check`）で確かめます。

出荷ラベルや伝票のように、誤った印刷物を出してはいけない発行では `strict(true)` を指定します。描けない部品や文字（エラー）が1つでもあれば、PDF を作らずに `RenderException`（`issues()` で一覧）を投げます。ほかの書体で描けた文字（`data.unsupported_character` の警告だけ）では止めません。

```java
try {
  byte[] pdf = paperloomPdf.render(definition, records, RenderOptions.builder().strict(true).build());
} catch (RenderException error) {
  error.issues().forEach(issue -> log.warn(issue.toString()));
}
```

- 出力先（`OutputStream`）には何も書きません。
- `renderEach` では、書き出す前に分けた PDF ごとに描いて確かめ、どれかの件が描けなければどの出力先も開きません（そのため描く手間は2回分かかります）。

### 書体にない文字

帳票の書体にない文字（記号など）は、次の順に探したフォントで描きます。印字データの検証（`validate`・`validateRecords`）は、書体にない文字を `data.unsupported_character`（警告）で知らせます。値そのものではなく、描くときと同じく部品の書式（`format`）と前後の文言（`prefix`・`suffix`、値が空なら `emptyText`）を当てた、印字する文字で確かめます。

1. `withFallback(Path)`・`withFallback(byte[])` で足したフォント（足した順）
2. 読み込んだ他の書体。同じ系統（明朝かゴシックか）の書体を先に探す
3. どれにもないときは、その文字の幅だけ空けて描かず、`render.missing_glyph`（エラー）で知らせる。`strict` では PDF を作らない

```java
FontLibrary fonts = FontLibrary.fromDirectory(Path.of("fonts"))
    .withFallback(Path.of("fonts/NotoSansSymbols2-Regular.ttf"));
```

### 描画の記録

帳票のテストで、部品が何ページ目のどこに、どの文字で描かれたかを確かめるときに使います。形式は [`schema/render-trace.schema.json`](../../schema/render-trace.schema.json) で、ブラウザの `collectRenderTrace`（`@paperloom/vue`）と同じです（[ADR 0009](../../docs/adr/0009-render-trace.md)）。

```java
List<RenderTrace> traces = new ArrayList<>();
RenderOptions options = RenderOptions.builder().onRenderTrace(traces::add).traceValues(true).build();
byte[] pdf = paperloomPdf.render(definition, records, options);
// traces.get(0).entries()：部品・セルごとの、ページ・位置（mm）・描いた文字。toJson() で JSON にする
```

- 帳票1つを描き終えるたびに1回渡します（`renderAll` では帳票ごと、`renderEach` では分けた PDF ごと）。
- `traceValues(true)` を指定しないと、印字データの値と描いた文字は記録しません。実データで描いた帳票の記録をログに残すときは指定しないでください。
- 描かなかった部品も、理由（`hiddenReason()`）を付けて記録します。
- flow の帳票の改ページの位置と理由（`pageBreaks()`）は、この記録でだけ分かります（ブラウザでは測れません）。

### コマンドラインから使う

依存の jar の場所は `mvn dependency:build-classpath -Dmdep.outputFile=classpath.txt` で書き出せます。

```sh
F=../../samples
java -cp "target/classes:$(cat classpath.txt)" \
  dev.paperloom.pdf.RenderCommand $F/definitions/waybill-v1.json $F/data/waybill.json waybill.pdf \
  --fonts fonts --assets $F
```

| 引数                                   | 内容                                                                                                    |
| -------------------------------------- | ------------------------------------------------------------------------------------------------------- |
| `--fonts`                              | フォントのフォルダ（必須）                                                                              |
| `--assets`                             | 画像のフォルダ。帳票定義の `src` はこのフォルダからの相対パス                                           |
| `--fallback-font`                      | 書体にない文字を描くフォント（複数指定できる）                                                          |
| `--label-skip`                         | ラベル用紙の、使用済みの面の数                                                                          |
| `--also 定義 データ`                   | 別の帳票を同じ PDF の後ろに足す（何度でも指定できる）                                                   |
| `--split 件数`                         | 印字データを件数ずつ別の PDF にする（`出力-001.pdf` など）。`--also` とは一緒に使えない                 |
| `--replace`                            | `--split` の出力先に残っている、前の番号付きのファイルを消してから作る                                  |
| `--pdfa`                               | PDF/A-2b にする                                                                                         |
| `--user-password`・`--owner-password`  | 開くときのパスワード・権限者のパスワード                                                                |
| `--no-print`・`--no-copy`・`--no-edit` | 印刷・複製・編集を禁止する                                                                              |
| `--title`・`--author`                  | 文書のプロパティ                                                                                        |
| `--offset 右,下`                       | 印字位置の補正（mm）                                                                                    |
| `--preview-background`                 | 印刷しない下地も描く                                                                                    |
| `--low-memory`                         | ページの中身を一時ファイルに置く                                                                        |
| `--check`                              | 検証だけをして、問題を表示する（エラーがあれば終了コード 1）                                            |
| `--strict`                             | 描けない部品や文字が1つでもあれば PDF を作らない（`--split` ではどのファイルも作らない）                |
| `--trace 記録.json`                    | どこに何を描いたかの記録も書き出す（[描画の記録](#描画の記録)）。`--also`・`--split` とは一緒に使えない |
| `--trace-values`                       | `--trace` の記録に、印字データの値と描いた文字を含める                                                  |
| `--printer-language sbpl\|zpl`         | PDF の代わりに、ラベルプリンタの言語のデータを書き出す。`--dpi` と一緒に使う                            |
| `--dpi 解像度`・`--copies 部数`        | ラベルプリンタの解像度（必須。バーコードもこの解像度のドットに揃えて描く）と、1枚ごとの部数（既定は 1） |

検証の問題と、描くときに見つけた問題（[描けなかった部品](#描けなかった部品)）を、標準エラーに1行ずつ出します。描けなかった部品の行には、印字データの場所と PDF のページを添えます。

```text
エラー render.barcode_invalid /body/children/1 moduleMm 1 mm では枠に収まりません（必要な幅 21.0mm、枠の幅 10.0mm）（印字データ /0、PDF の 1 ページ目）
```

| 終了コード | 意味                                                                                                                 |
| ---------- | -------------------------------------------------------------------------------------------------------------------- |
| 0          | PDF を作った（`--strict` でなければ、描けなかった部品があっても代わりの印を描いて作る）                              |
| 1          | 帳票定義か印字データにエラーがある、または `--strict` で描けない部品や文字があった。どちらも出力のファイルは作らない |
| 2          | 使い方の誤り。`--split` の出力先に前の番号付きのファイルが残っているときも（何も書かない）                           |

`--split` の出力先のフォルダに、前に作った番号付きのファイル（`出力-001` から番号が途切れずに続く、拡張子が同じもの）が残っていると、件数が減ったときに前の `出力-003.pdf` などが今回の分と並んで区別できません。そこで書き出す前に探し、残っていれば一覧を標準エラーに出して終了コード 2 で止めます。`--replace` を付けたときだけ、それらを消してから作ります。`出力-2025.pdf` のように番号付きに見えても `出力-001` から続いていないファイルは、このコマンドが作ったものと言えないので、知らせも消しもしません。消すのは最初のファイルを書き出す直前なので、`--strict` で作らないと決まったときは前のファイルが残ります。

## 作例

作例の帳票定義・印字データ・画像は、このリポジトリの [`samples`](../../samples) にあります（このライブラリの中には写しを置きません）。一覧は同じフォルダの `catalog.json`（帳票・版・試し刷りのデータ）です。

| 作例                                                          | 内容                                                                                                                                                                        |
| ------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 現品票（`item-label-v1`・`v2`）                               | 70×40mm のラベル。縮小表示、均等割付、QR コード、ロゴ                                                                                                                       |
| 納品書（`delivery-note-v1`）                                  | 流し込み（`flow`）、表の見出しの繰り返し、ページ番号                                                                                                                        |
| 出荷伝票（`shipping-slip-v1`）                                | 固定行数の明細、頁計・繰越                                                                                                                                                  |
| 仕入伝票（`purchase-slip-v1`）                                | 固定行数の2段の明細（列の `lower`）、上下2段をつないだ欄                                                                                                                    |
| 部品見積明細書（`parts-quotation-v1`）                        | 流し込みの2段の明細、備考の長い行は上下2段の高さを広げる                                                                                                                    |
| 不適合報告書（`nonconformance-report-v1`）                    | 写真と印影を印字データの値で選ぶ（`image` の `field`）、承認前の透かし                                                                                                      |
| 得意先別 売上明細表（`sales-ledger-v1`）                      | 小計の行（`detailWhen`・`rowStyles`）、同じ値の省略、最終ページだけの総合計                                                                                                 |
| 得意先別 売上明細一覧（`customer-sales-list-v1`）             | 流し込み、得意先ごとの見出しと続きのページでの再掲（`group`）、小計を前の行と離さない指定（`rowBreaks`）                                                                    |
| 月次 受払・在庫一覧（`monthly-stock-list-v1`）                | 流し込み、まとめの見出し（`headerGroups`）、行の書式での横の結合（`mergedCells`）、行の最低の高さ（`minRowHeightMm`）、見出しとセルの揃え（`headerAlign`・`verticalAlign`） |
| 寸法検査成績書（`dimension-inspection-report-v1`）            | 固定行数の表のまとめの見出しと横の結合                                                                                                                                      |
| A社・B社向け納品書（`customer-a-delivery-note-v1`・`-b-`）    | 住所欄と自社情報の共通部品（`part`）。B社向けは住所欄を2か所で使う                                                                                                          |
| A社 第2工場向け納品書（`customer-a-plant2-delivery-note-v1`） | 派生定義での部品の上書き（`overrides`）。ロゴと納品先の名前を変える                                                                                                         |
| チェーンストア統一伝票（`chain-store-slip-v1`）               | 細かい罫線の多い伝票、Code 128                                                                                                                                              |
| GS1 物流ラベル（`gs1-logistic-label-v1`）                     | GS1-128 を3段                                                                                                                                                               |
| 現品票（JAMA・JAPIA 標準帳票）（`jama-parts-tag-v1`）         | 制御文字を含む QR コード、破線                                                                                                                                              |
| 検査成績書（`inspection-certificate-v1`・`-en-v1`）           | 英語版は派生定義（`extends`）、英語の日付                                                                                                                                   |
| 適格請求書（`qualified-invoice-v1`）                          | 流し込み、税率ごとの合計                                                                                                                                                    |
| 御見積書（`estimate-v1`）                                     | 明朝、朱色の罫線                                                                                                                                                            |
| 送り状（`waybill-v1`）                                        | 丸ゴシック、郵便番号の桁枠、NW-7、条件で出す帯                                                                                                                              |
| 給与明細書（`payslip-v1`）                                    | Pゴシック、角の丸い枠、条件で出す連絡事項                                                                                                                                   |
| 製造指図書（`work-order-v1`）                                 | 白黒、工程ごとのバーコード（表の列のバーコード）                                                                                                                            |
| Commercial Invoice（`commercial-invoice-v1`）                 | 英文、流し込み                                                                                                                                                              |
| Packing List（`packing-list-v1`）                             | 英文、ORIGINAL と COPY の2部、パレットごとの見出しと小計の行、危険物の帯                                                                                                    |
| Export Case Mark（`export-case-mark-v1`）                     | 線で描くダイヤのマーク、荷扱い表示を選んで並べる、SSCC、再発行の透かし                                                                                                      |
| Kanban Cards（`kanban-cards-v1`）                             | A4 8面のカード、種類ごとの色と見出し（`map`）、回した文字、臨時の透かし                                                                                                     |
| Shift Production Report（`shift-production-report-v1`）       | 固定行の頁計・繰越、最終ページだけの合計と承認欄、KPI の色分け                                                                                                              |
| 宛名ラベル（`address-labels-v1`）                             | A4 12面のラベル用紙、使用済みの面を飛ばす                                                                                                                                   |
| 3枚複写の納品書セット（`delivery-set-v1`）                    | 複写式（控・納品書・受領書）、受領印の欄は受領書だけ、控に透かし                                                                                                            |
| 外注加工依頼書（`outsourcing-order-v1`）                      | 印刷済みの用紙への重ね刷り（下地は印刷しない）                                                                                                                              |
| 検査合格証（`pass-certificate-v1`）                           | SVG の飾り枠の下地、縦書き、再発行の透かし                                                                                                                                  |
| 長形3号封筒（`envelope-naga3-v1`）                            | 縦書きの宛名、郵便のカスタマバーコード                                                                                                                                      |
| 外装ラベル（`carton-label-v1`）                               | ITF-14・PDF417・GS1 DataMatrix、回したバーコード                                                                                                                            |
| 部品棚ラベル（`bin-labels-v1`）                               | ラベル用紙に棚用・箱用の2部、縦書き、回した文字                                                                                                                             |
| 部品表（`bom-list-v1`）                                       | 流し込みの一覧、外枠だけの表、バーコードの列                                                                                                                                |
| 工程管理票（`process-traveler-v2`）                           | A4 横、工程・使用材料・検査記録の3つの表、工程ごとの QR、行の書式                                                                                                           |
| 作業指示書（`work-instruction-v1`）                           | 工程ごとの図を条件で選ぶ、保護具のアイコン、`row` の中の表                                                                                                                  |
| バーコード一覧（`barcode-catalog-v1`）                        | 13種類のバーコード                                                                                                                                                          |
| 書式の例（`format-demo-a-v1`・`b-v1`）                        | 同じデータを、名前付きの書式だけ変えて描く                                                                                                                                  |
| プリンタ確認（`printer-check-*`）                             | 寸法・線の太さ、バーコードの読み取りの確認                                                                                                                                  |

業務システムへの組み込み方は、Spring Boot の作例のサーバ（[`examples/business-app/backend`](../../examples/business-app/README.md)）にあります。

| 作例                                  | 内容                                                                                                                                                                         |
| ------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 帳票の見本（`samples`）               | 一覧の帳票・版・試し刷りのデータを PDF にする                                                                                                                                |
| 得意先ごとのラベル（`labels`）        | 得意先ごとに載せる項目が違っても、業務の処理を変えずに、帳票定義と割り当てのマスタを足すだけでラベルを追加する。出荷のすべての箱のラベル（帳票の種類が混ざる）を1つの PDF に |
| 工程管理票と作業指示書（`shopfloor`） | 製造実行システムのデータから印字データを作り、工程管理票・作業指示書・作業パック（2種類の帳票を1つの PDF に）・QR を読んだ工程の指示書・日次の一括出力を作る                 |

一覧の帳票をすべて PDF にするには、テストのクラスの `SampleRenderer` を使います。ファイル名は「帳票の id-v版-データの id.pdf」です。

```sh
mvn test-compile dependency:build-classpath -Dmdep.outputFile=classpath.txt
java -cp "target/classes:target/test-classes:$(cat classpath.txt)" \
  dev.paperloom.pdf.SampleRenderer fonts ../../samples out
```

## 文字の置き方

文字の位置は、印刷物として揃って見えるよう、次の規則で決めます。

| 項目               | 規則                                                                                                                                                                                        |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 単位               | 配置は px（1/96 インチ）で計算し、描くときに mm・pt に直す                                                                                                                                  |
| 描ける領域の位置   | 用紙の余白を px の整数に丸めた位置                                                                                                                                                          |
| 行の高さ           | 文字の大きさを 1/64 px に丸めてから `lineHeight`（既定 1.2）を掛け、1/64 px に切り捨てる                                                                                                    |
| ベースライン       | 書体の上の高さ・下の深さ（hhea 表）を px の整数に丸め、行の高さとの差の半分（整数に切り捨て）を上に足す                                                                                     |
| ベースラインの位置 | 描ける領域の上端から、px の整数の位置にそろえる                                                                                                                                             |
| 折り返し           | 改行文字で必ず改行する。日本語の禁則に従って折り返し、1語が枠より長いときは文字の途中でも折り返す。折り返せる位置は Chrome（`line-break: strict`）と同じにする                              |
| 書式の文字         | ソフトハイフン・ゼロ幅スペース・異体字セレクタなどは、ブラウザと同じく幅 0 で描かない（書体にない文字としても知らせない）                                                                   |
| 縮小（`shrink`）   | 0.25pt 刻みで、1行のまま枠に収まる最大の大きさを探す。下限は `minFontPt`（既定 5pt）と文字の大きさの小さいほう                                                                              |
| 縦書き             | 句読点・括弧・長音は縦書き用の字形（OpenType の `vert`）にする。行の中心は、行の高さと書体の高さから決め、文字は縦の送り（vmtx 表）で並べる。英数字は横に倒す（`upright` ではすべて立てる） |
| 枠からのはみ出し   | 枠で切り抜く。枠より長い行は、揃えに関係なく左端から描く                                                                                                                                    |

## バーコードの図柄

バーコードの図柄は、Barcode Writer in Pure PostScript（BWIPP）と同じ規則で作ります。

- QR コードは、値を UTF-8 にし、数字・英数字・8ビットバイトのモードを混ぜて短くします。収まる最も小さい型番を選び、同じ型番に収まるなら誤り訂正レベルを指定より高くします。
- DataMatrix は、ASCII・C40・Text・X12・EDIFACT・Base256 の符号化を、先の文字を見積もって切り替えます。大きさは 10×10〜144×144 の正方形です。
- BWIPP の不具合で正しく読めない図柄になる2つの場合だけは、BWIPP に合わせず、規格どおりに作ります。画面（`@paperloom/core`）も、この2つは bwip-js に符号化させず、同じ手順で作ります。
  - 郵便のカスタマバーコードのチェックデジット（BWIPP は、合計が19の倍数になるときに誤った値を出す）
  - DataMatrix の空の Base256（BWIPP は長さ 0 の Base256 を作ることがあり、読み取ると埋め草までが値になる。少なくとも1バイトを入れる）

## 構成

| パッケージ                                                  | 役割                                                                                                                     |
| ----------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `dev.paperloom.pdf`                                         | 入口（`PaperloomPdf`）、描くときの指定（`RenderOptions`・`PdfProtection`・`FormJob`）、コマンドライン（`RenderCommand`） |
| `dev.paperloom.pdf.definition`                              | 帳票定義・印字データの読み込み、派生定義の重ね合わせ、既定値                                                             |
| `dev.paperloom.pdf.validation`                              | 帳票定義と印字データの検証（JSON Schema と配置・参照の規則）。描けなかった部品の問題も同じ `Issue` で表す                |
| `dev.paperloom.pdf.validation.schema`・`rules`・`record`    | 検証の中身：JSON Schema での確かめ、配置・参照などの規則（観点ごとに1クラス）、印字データの確かめ                        |
| `dev.paperloom.pdf.values`                                  | 書式、参照の解決、表示の条件                                                                                             |
| `dev.paperloom.pdf.pagination`                              | ページ分け、ラベル用紙の面の並び、複写式の部                                                                             |
| `dev.paperloom.pdf.text`                                    | フォント、文字の幅の計測、折り返し、行の高さ、縮小、縦書き                                                               |
| `dev.paperloom.pdf.draw`                                    | 描画の入口（部品の振り分け）、描くときの状態、下地・透かし、描けなかった部品の代わりの表示                               |
| `dev.paperloom.pdf.draw.canvas`・`text`・`image`・`barcode` | PDF への出力と、文字・画像・バーコードの部品の描画                                                                       |
| `dev.paperloom.pdf.draw.table`・`layout`                    | 固定行数と流し込みの表、row・stack の配置と flow の改ページ                                                              |
| `dev.paperloom.pdf.trace`                                   | 描画の記録（どこに何を描いたか）の形と、描く間に集める処理                                                               |
| `dev.paperloom.pdf.barcode`                                 | バーコードの符号化（リード・ソロモン符号を含む）                                                                         |
| `dev.paperloom.pdf.image`                                   | WebP の復号（可逆・非可逆・透明）                                                                                        |
| `dev.paperloom.pdf.svg`                                     | SVG を PDF の図形にする                                                                                                  |
| `dev.paperloom.pdf.geometry`                                | 描画（draw）と SVG（svg）で同じ値を使う図形の計算（円弧のベジェ曲線での近似）                                            |
| `dev.paperloom.pdf.json`                                    | JSON の読み込み（Jackson を使うのはここだけ）                                                                            |

## 確認

`mvn test` で確かめます（JUnit。テストのときだけ使い、ライブラリの依存には入りません）。

- `LibraryCheck` で、書式・条件・ページ分け・複写式・検証・バーコード・WebP を確かめます。環境変数 `PAPERLOOM_FONTS` に書体のフォルダを指定すると、作例を PDF にする確認（複数の帳票のまとめ、分割、PDF/A、暗号化、縦書き、SVG の文字の書体の埋め込み、row の中の表）もします。
- 帳票定義と印字データの検証・数値の書式などは、リポジトリ最上位の `test/parity` にある入力と期待値で確かめます。core（TypeScript）のテストも同じファイルを読むので、片方だけを直すともう片方のテストが失敗します。

```sh
PAPERLOOM_FONTS=../../fonts mvn test
```

`LibraryCheck` は java コマンドだけでも動かせます。

```sh
mvn test-compile dependency:build-classpath -Dmdep.outputFile=classpath.txt
java -cp "target/classes:target/test-classes:$(cat classpath.txt)" \
  dev.paperloom.pdf.LibraryCheck fonts ../../samples
```

画面の描画（ブラウザ）と同じ結果になることは、リポジトリの最上位の `npm run compare-renderers` で確かめます。一覧の、試し刷りのデータがある帳票のすべての版を両方で PDF にし、ページ数と見た目、描画の記録を突き合わせます。

- バーコードは、bwip-js（BWIPP）の出力とモジュール単位で一致することを確かめています（13種類。QR コードと DataMatrix は、数字・英字・記号・制御文字・日本語を混ぜた値の約900件で、上の2つの場合を除いて一致）。zxing-cpp で読み取り、値が元のバイト列と一致することも確かめています。
- WebP は、libwebp（Pillow）で読んだ画素と一致することを確かめています（可逆・非可逆・透明、1×1〜640×427）。
- PDF/A は、XMP・出力インテント・書体の埋め込み・文書の情報の一致を確かめています。正式な適合の確認には veraPDF などの検証ツールを使ってください。

## 性能

2 コアの環境で測った目安です。

| 処理                      | 時間                           |
| ------------------------- | ------------------------------ |
| 現品票1枚の PDF           | 約 25ms                        |
| 現品票100枚を1つの PDF に | 約 140ms（PDF/A でもほぼ同じ） |
| 部品表（A4・3ページ）     | 約 30ms                        |

PDF には、使った文字だけのフォントを埋め込みます（現品票100枚の PDF で約 200KB）。
フォントのデータは `FontLibrary` が持ち（6書体の Regular と Bold で約 70MB）、PDF を作るたびに必要な書体だけを解析します。

## ログ

PDFBox（FontBox）は、フォントの読み込みのたびに「Format 14 cmap table is not supported」という警告を出します。
描画には影響しません。抑えるときは、ロガー `org.apache.fontbox.ttf.CmapSubtable` の出力レベルを ERROR にします
（Spring Boot なら `logging.level.org.apache.fontbox.ttf.CmapSubtable=ERROR`）。コマンドライン（`RenderCommand`）では出しません。

## ライセンス

MIT ライセンスです。フォントはこのライブラリに含みません（各フォントのライセンスに従ってください）。
WebP の復号、PDF417 の符号化などは、他のソフトウェアの手順と表を移植しています。著作権の表示と許諾の文は [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) にあります。
