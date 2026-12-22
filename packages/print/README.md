# paperloom-print

作った PDF などの文書を、ネットワークのプリンタ・複合機へ、ドライバも印刷ダイアログも通さずに直接送る Java ライブラリです。
送り方は IPP・LPR・Raw（ポート 9100）で、プリンタの URI の先頭で選びます。どれで送っても、呼び出し方は `NetworkPrinter` の1つです。

- 依存するライブラリはありません（JDK の `java.net` と `java.net.http` だけです）。
- PDF を作る `paperloom-pdfbox` にも依存しません。ヘッドレス Chromium で作った PDF や、プリンタの言語（ZPL・SBPL など）のデータも送れます。
- 送り方は3つです。IPP は指定と状態を扱え、LPR は部数だけを伝え、Raw は文書のバイト列をそのまま送るだけです。
- 変換・認証・プリンタの探索・印刷が終わるまで待つ処理・ステープルなどの仕上げは、意図して作っていません。理由は [ADR 0007](../../docs/adr/0007-direct-network-printing.md) にあります。

## 送り方

| URI                         | 送り方     | 省略したポート | 伝えられる指定                                   | 分かること                                             |
| --------------------------- | ---------- | -------------- | ------------------------------------------------ | ------------------------------------------------------ |
| `ipp://ホスト[/パス]`       | IPP        | 631            | 部数・両面・色・拡大縮小・用紙・給紙口・ジョブ名 | プリンタの状態と理由、ジョブの番号と状態、取り消し     |
| `ipps://ホスト[/パス]`      | IPP（TLS） | 631            | 同上                                             | 同上                                                   |
| `lpd://ホスト/キューの名前` | LPR        | 515            | 部数・ジョブ名                                   | プリンタが文書を受け取った（キューに入れた）こと       |
| `socket://ホスト[:ポート]`  | Raw        | 9100           | なし                                             | 送り終えたこと（受け取ったか、印刷したかは分からない） |

- IPP の URI にパスを書かないとき（`ipp://ホスト`・`ipp://ホスト:631`）は、IPP Everywhere が決めている標準の `/ipp/print` を使います。`ipp://ホスト/` のように `/` だけを書いたときは、書いたとおり `/` へ送ります。機種によってパスが違うことがあります（確かめ方は「実機で確かめるときの目安」）。
- `ipps` のポートも既定は 631 です。TLS 専用のポートを使う機種は、`ipps://ホスト:443/...` のようにポートを書きます。
- URI にユーザ情報・クエリ・フラグメントは書けません。`socket` にはパスを書けません。`lpd` には、キューの名前（英数字と `.` `_` `-` で 64 文字まで。`.` と `..` は不可）が要ります。
- IPv6 のアドレスは `[` `]` で囲みます（`ipp://[2001:db8::1]/ipp/print`）。
- `PrinterAddress` を `parse` を通さずに直接作るときも、同じ形だけを受け付けます（合わなければ `IllegalArgumentException`）。

使い分けの目安です。

| プリンタ                       | 送り方                                                                                                                     |
| ------------------------------ | -------------------------------------------------------------------------------------------------------------------------- |
| 複合機・IPP に対応したプリンタ | IPP。部数・両面・用紙・給紙口を伝えられ、状態も分かります                                                                  |
| ラベルプリンタ                 | Raw。PDF を直接印刷できる機種には PDF を、そうでなければプリンタの言語のデータを、そのまま送ります（形式は伝えられません） |
| IPP に対応しない古い機種       | LPR（部数だけ伝えられます）                                                                                                |

## 必要なもの

- Java 21 以上

```xml
<dependency>
  <groupId>dev.paperloom</groupId>
  <artifactId>paperloom-print</artifactId>
  <version>0.1.0</version>
</dependency>
```

## 使い方

最小の例です。

```java
NetworkPrinter printer = NetworkPrinter.of("ipp://192.168.1.20/ipp/print");
PrintReceipt receipt = printer.print(PrintDocument.pdf(pdf));
```

`NetworkPrinter.of` は通信しません（URI の形だけを確かめ、誤りなら `IllegalArgumentException` にします）。

`paperloom-pdfbox` の `PaperloomPdf` で PDF を作って送る、Spring Boot のサービスの例です。描けない部品があるときに PDF を作らない `strict(true)` を付け、不完全な帳票を送らないようにします。

```java
@Service
class SlipPrinter {

  private final PaperloomPdf paperloomPdf;
  private final NetworkPrinter printer;

  SlipPrinter(PaperloomPdf paperloomPdf, NetworkPrinter printer) {
    this.paperloomPdf = paperloomPdf;
    this.printer = printer;
  }

  PrintReceipt issue(FormDefinition definition, FormData record) {
    byte[] pdf = paperloomPdf.render(
        definition, List.of(record), RenderOptions.builder().strict(true).build());
    PrintOptions options = PrintOptions.builder()
        .copies(2)
        .scaling(PrintOptions.Scaling.ACTUAL_SIZE)
        .jobName("納品書 D-2026-0012")
        .build();
    return printer.print(PrintDocument.pdf(pdf), options);
  }
}

@Configuration
class PrinterConfig {

  @Bean
  NetworkPrinter slipPrinter(@Value("${app.printers.office}") String uri) {
    return NetworkPrinter.of(uri); // URI はアプリの設定（プリンタのマスタ）から読む
  }
}
```

- `NetworkPrinter` は状態を持たず、1つを複数のスレッドから同時に使えます。プリンタごとに1つ作って使い回してください（`IppPrinter` は、IPP 2.0 に対応しない機種で 1.1 に替えたことを覚えているので、使うたびに作ると毎回2度送ります）。
- `NetworkPrinter` はインタフェースなので、アプリのテストでは、この型を実装した代わりのものに差し替えられます。
- アプリへの組み込みの例は、作例（[`examples/business-app`](../../examples/business-app/README.md) の「プリンタへ直接送る」）にあります。設定に書いた名前でプリンタを選び、送り方に合わせて印刷の指定を決め、送れなかったときの理由を画面に返すところまでを示します。

## 印刷の指定（PrintOptions）

印刷1回ごとの指定です。指定しなかった項目はプリンタへ送らず、プリンタの既定に従います。

| メソッド                      | 内容                                                 | IPP の属性                                     | IPP | LPR | Raw |
| ----------------------------- | ---------------------------------------------------- | ---------------------------------------------- | --- | --- | --- |
| `copies(int)`                 | 部数（1〜999）                                       | `copies`                                       | ○   | ○   | ×   |
| `sides(Sides)`                | 片面・両面（長辺とじ・短辺とじ）                     | `sides`                                        | ○   | ×   | ×   |
| `colorMode(ColorMode)`        | `AUTO`・`COLOR`・`MONOCHROME`                        | `print-color-mode`                             | ○   | ×   | ×   |
| `scaling(Scaling)`            | `ACTUAL_SIZE`・`FIT`・`AUTO`                         | `print-scaling`（`none`・`fit`・`auto`）       | ○   | ×   | ×   |
| `mediaName(String)`           | 用紙の名前                                           | `media`                                        | ○   | ×   | ×   |
| `mediaSizeMm(double, double)` | 用紙の大きさ（幅・高さ。mm）                         | `media-col` の `media-size`（1/100 mm の整数） | ○   | ×   | ×   |
| `mediaSource(String)`         | 給紙口                                               | `media-col` の `media-source`                  | ○   | ×   | ×   |
| `jobName(String)`             | プリンタの履歴に出るジョブの名前（既定 `Paperloom`） | `job-name`                                     | ○   | ○   | －  |
| `userName(String)`            | プリンタの履歴に出る利用者の名前（既定 `paperloom`） | `requesting-user-name`                         | ○   | ○   | －  |
| `strict(boolean)`             | 守れない指定があるプリンタでは印刷しない             | `ipp-attribute-fidelity`                       | ○   | －  | －  |

- 指定を伝えられない送り方（LPR では `copies` 以外、Raw では表の × の全部）の指定を付けて送ると、黙って捨てずに `PrintException`（`UNSUPPORTED_OPTION`）にします。誤った枚数や片面で出さないためで、通信する前に断るので、文書は送られません。指定が要るときは IPP で送ってください。
- `jobName`・`userName` は指定の数に入れません。Raw では送る場所がないので送りません。
- `strict` は IPP だけで意味があります。Raw と LPR に付けても断らず、無視します。
- `scaling(ACTUAL_SIZE)` は、帳票とラベルでは付けてください。プリンタの既定が「用紙に合わせる」の機種があり、その場合は帳票の mm の寸法のまま出ません。
- `strict(true)` でないときは、守れない指定をプリンタが無視するか近い値に替えて印刷し、その属性の名前を `PrintReceipt#ignoredAttributes()` で返します。帳票では `strict(true)` にするか、受け取りの記録でこの一覧を確かめてください。
- 用紙は、名前か、大きさと給紙口かのどちらかで指定します。`mediaName` と、`mediaSizeMm`・`mediaSource` は一緒に指定できません（`build()` が `IllegalArgumentException` にします）。`mediaSizeMm` と `mediaSource` は一緒に指定できます。
  - `mediaName` は PWG 5101.1 の名前です（`iso_a4_210x297mm`・`jis_b5_182x257mm` など）。
  - `mediaSizeMm` は、ラベルのように名前のない大きさに使います（`mediaSizeMm(70, 40)`）。幅と高さは 0 より大きく 10000 mm までで、1/100 mm に丸めて 0 になる値は受け付けません。
  - `mediaSource` は `tray-1`・`tray-2`・`by-pass-tray`・`auto` など、プリンタが知っている名前です。名前と給紙口は英数字と `.` `_` `-` だけ（255 文字まで）を受け付けます。IPP の決まった名前（keyword）は小文字なので、大文字を含む値は、機種が独自に付けた名前（name）として送ります。
- LPR に送るジョブ名と利用者名は、ASCII の印字できる文字だけが残り、日本語などは `?` になります（利用者名の空白は `_`）。利用者名は 31 文字、ジョブ名は 99 文字で切ります。IPP には UTF-8 で送ります（255 バイトを超える分は切ります）。

## 接続の設定（PrintSettings）

プリンタやネットワークごとに変える値は、`PrintSettings` で渡します。

```java
PrintSettings settings = PrintSettings.builder()
    .connectTimeout(Duration.ofSeconds(3))
    .responseTimeout(Duration.ofSeconds(60))
    .build();
NetworkPrinter printer = NetworkPrinter.of("ipp://192.168.1.20/ipp/print", settings);
```

| 設定                        | 既定       | 内容                                                                                                                                                                                                                                                                                                                                          |
| --------------------------- | ---------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `connectTimeout(Duration)`  | 5 秒       | 接続できるまで待つ時間                                                                                                                                                                                                                                                                                                                        |
| `responseTimeout(Duration)` | 30 秒      | プリンタの応答を待つ時間。IPP では、文書を送り始めてから応答が届くまでで、文書を送る時間を含み、接続の時間は含みません（実際に待つのは接続と合わせて最大 `connectTimeout + responseTimeout`）。Raw と LPR では、プリンタが受け取りを止めてから（1バイトも進まなくなってから）と、確認を待つ時間で、送り続けているあいだは時間切れになりません |
| `closeWait(Duration)`       | 5 秒       | Raw で送り終えた後、プリンタが接続を閉じるのを待つ時間。閉じなくても成功とします（強制的に切られたときは `CONNECTION_LOST`）                                                                                                                                                                                                                  |
| `sslContext(SSLContext)`    | JVM の既定 | `ipps` でつなぐときの TLS の設定                                                                                                                                                                                                                                                                                                              |

- 待ち時間は 0 より長い時間で指定します。約 10 年より長い時間（`ChronoUnit.FOREVER` など）は、約 10 年として扱います。
- ホスト名を引く時間は、`connectTimeout` に含みません（OS の名前解決の設定に従います）。確実に時間を区切りたいときは、URI を IP アドレスで書いてください。

プリンタの証明書は自己署名のことが多く、JVM の既定では信頼されません。その証明書を信頼する `SSLContext` を `sslContext` で渡してください。信頼しても、JVM は証明書がホスト名と合うかも確かめます。URI のホストは、証明書の名前（または SAN）と同じにしてください（IP アドレスで書くと、証明書に IP アドレスが入っていない限り失敗します）。TLS で失敗したときは、`UNREACHABLE`（取り決めの失敗）か `CONNECTION_LOST` になります。

## 結果（PrintReceipt）

`print` は、プリンタが文書を受け取ったところで戻ります（紙が出るのは待ちません）。

| 項目                  | 内容                                                                                                        |
| --------------------- | ----------------------------------------------------------------------------------------------------------- |
| `printer()`           | 送り先                                                                                                      |
| `job()`               | プリンタが受け取ったジョブ（`JobStatus`：番号・状態・理由）。IPP だけで得られ、Raw と LPR では空            |
| `ignoredAttributes()` | プリンタが無視した、または近い値に替えた指定の属性名（`sides`・`media-col` など）。空なら全部受け入れられた |

IPP の応答にジョブの状態がない機種では、`JobState.PENDING` とみなします（`IppPrinter#job` の応答でも同じです）。ジョブの番号がない、または 1 より小さい応答は `INVALID_RESPONSE` にします。

## プリンタとジョブの状態

`status()` は、プリンタの今の状態を問い合わせます。

| 項目                | IPP                                                       | Raw・LPR   |
| ------------------- | --------------------------------------------------------- | ---------- |
| `state()`           | `IDLE`・`PROCESSING`・`STOPPED`（知らない値は `UNKNOWN`） | `UNKNOWN`  |
| `stateReasons()`    | `printer-state-reasons`（`media-empty-error` など）       | 空         |
| `acceptingJobs()`   | 受け付けているか（答えない機種では true）                 | true       |
| `makeAndModel()`    | メーカーと機種                                            | 空の文字列 |
| `documentFormats()` | 印刷できる形式（MIME タイプ）                             | 空         |

Raw と LPR の `status()` は、接続して閉じるだけで、接続できることしか確かめません。

IPP では、送る前に、受け付けているか・PDF を印刷できるかを確かめられます。`supports` は、形式が分からないとき（空のとき）は false を返します。

```java
PrinterStatus status = printer.status();
if (!status.acceptingJobs() || !status.supports(PrintDocument.FORMAT_PDF)) {
  // 利用者に知らせて、送らない
}
```

ジョブの状態の問い合わせと取り消しは、`IppPrinter` のメソッドです。

```java
IppPrinter printer = new IppPrinter(PrinterAddress.parse("ipp://192.168.1.20/ipp/print"), PrintSettings.DEFAULT);
PrintReceipt receipt = printer.print(PrintDocument.pdf(pdf), options);
int jobId = receipt.job().orElseThrow().id();

JobStatus job = printer.job(jobId);
long deadline = System.nanoTime() + Duration.ofMinutes(5).toNanos();
while (!job.state().isFinished() && System.nanoTime() < deadline) {   // 終えた・取り消された・中止された
  Thread.sleep(2000);
  job = printer.job(jobId);
}
// job.state() が COMPLETED なら、印刷を終えた。stateReasons() に理由が入る
```

待つ時間には必ず上限を付けてください。状態を答えない機種では `PENDING` のままなので、上限がないと終わりません。

```java
printer.cancel(jobId);                 // 取り消す（もう取り消せないときは PrintException）
```

印刷のときに `userName` を指定したなら、問い合わせと取り消しでも同じ名前を名乗ります（`printer.job(jobId, "tanaka")`・`printer.cancel(jobId, "tanaka")`）。ジョブの持ち主を確かめるプリンタでは、名前が違うと断られます（`REJECTED`）。名前を渡さないときは、既定の `paperloom` を名乗ります。

`JobState` は `PENDING`・`PENDING_HELD`・`PROCESSING`・`PROCESSING_STOPPED`・`CANCELED`・`ABORTED`・`COMPLETED` です。待つ回数と間隔は、業務に合わせて決めてください（ライブラリは待つ処理を持ちません）。

## 送れなかったとき（PrintException）

送れなかったとき、プリンタが断ったときは、例外（実行時例外の `PrintException`）で知らせます。`reason()` で理由を、`documentSent()` で文書を送り始めた後かを見分けます。

| `Reason`             | 意味                                                                                                                           | アプリですること                                                                                  |
| -------------------- | ------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------- |
| `UNREACHABLE`        | 接続できない（電源・アドレス・ポート・経路。ホスト名が引けない。`ipps` の TLS の取り決めの失敗）                               | 利用者に知らせる。URI と証明書の設定を確かめる。そのまま送り直してよい                            |
| `TIMEOUT`            | 時間内に応答がない（紙切れ・紙づまりで受信が止まった場合を含む）                                                               | `documentSent()` を見る。プリンタの状態を確かめてから送り直す                                     |
| `CONNECTION_LOST`    | 通信の途中で接続が切れた（TLS の通信の失敗、Raw で送り終えた後にプリンタが強制的に切った場合を含む）                           | 同上                                                                                              |
| `BUSY`               | プリンタが一時的に受け付けない（HTTP 503、IPP の混雑・一時的な誤り・紙づまりなどの機械の誤り・受け付け停止・ジョブが多すぎる） | `documentSent()` を見る。false なら、時間をおいて送り直す                                         |
| `REJECTED`           | プリンタが要求を断った（HTTP 401・403・404・426、IPP のそのほかの失敗、LPR の確認が 0 以外）                                   | 同じ要求は通らない。パス・キュー・認証なしの許可・TLS の設定を確かめる                            |
| `UNSUPPORTED_FORMAT` | プリンタがその文書の形式を印刷できない（IPP の `document-format-not-supported`）                                               | `status().documentFormats()` を確かめ、送る形式を変える                                           |
| `UNSUPPORTED_OPTION` | その送り方では伝えられない指定を付けた（通信前）。または IPP で、プリンタが指定の値に対応しない・指定どうしが両立しない        | 指定を変える、IPP で送る。`strict` を外せば、近い値で印刷させられる（ただし誤った出力になりうる） |
| `INVALID_RESPONSE`   | 応答を読めない（IPP のプリンタではないポート、応答が 4 MiB を超える、HTTP 200 以外の想定しない応答など）                       | `documentSent()` を見る。URI とポートを確かめる                                                   |

`documentSent()` は、プリンタが文書の全部か一部を受け取っているかを表します。

- `false`：文書を送る前に失敗したか、プリンタが要求を処理せずに断りました。印刷されていないので、送り直してかまいません。
- `true`：プリンタが文書を受け取り、印刷されたかもしれません。ラベルや伝票を自動で送り直すと二重に出るので、プリンタ（IPP ならジョブの状態、そうでなければ現物と表示）を確かめてから、人の判断で再発行してください。
- IPP のジョブの状態の問い合わせ・取り消し・`status()` は文書を送らないので、常に `false` です。
- IPP のプリンタが失敗の状態を返した場合は、プリンタが断ったと答えているので、ふつうは `false` です。ただし、応答にジョブの番号がある（ジョブはできている）ときと、送っている途中でジョブが取り消されたとき（`server-error-job-canceled`）は、印刷されたかもしれないので `true` にします。HTTP 200 以外の想定しない応答と、読めない応答でも、文書を付けて送っていれば `true` にします。
- LPR は、データファイルを送る段階の失敗だけが `true` です（それより前の確認での失敗は `false`）。Raw は、送り始めた後の失敗が `true` です。

スレッドに割り込まれたとき（`Thread.interrupt`）は、通信をやめて `CONNECTION_LOST`（Raw と LPR で接続の途中なら `UNREACHABLE`）にし、割り込みの印は残します。IPP は、送る前に割り込まれていれば何も送らず、`documentSent()` は `false` です。割り込まれたスレッドでは、理由だけを見て送り直さないでください。

## コマンドラインから試す

実機の確認用に、コマンド（`PrintCommand`）があります。依存がないので、クラスパスは `target/classes` だけです。

```sh
mvn -pl packages/print package
java -cp packages/print/target/classes dev.paperloom.print.PrintCommand <プリンタのURI> <ファイル> [指定]
java -cp packages/print/target/classes dev.paperloom.print.PrintCommand <プリンタのURI> --status
```

| 指定                                            | 内容                                                                                          |
| ----------------------------------------------- | --------------------------------------------------------------------------------------------- |
| `--status`                                      | 状態だけを問い合わせる（ファイルも、部数などの印刷の指定も書かない。待ち時間は書ける）        |
| `--format MIME`                                 | 文書の形式。省くと、拡張子が `.pdf` なら `application/pdf`、ほかは `application/octet-stream` |
| `--copies 部数`                                 | 部数                                                                                          |
| `--sides 値`                                    | `one-sided`・`two-sided-long-edge`・`two-sided-short-edge`                                    |
| `--color 値`                                    | `auto`・`color`・`monochrome`                                                                 |
| `--scaling 値`                                  | `none`・`fit`・`auto`                                                                         |
| `--media 名前`                                  | 用紙の名前（`--media-size`・`--media-source` とは一緒に指定できない）                         |
| `--media-size 幅x高さ`                          | 用紙の大きさ（mm。`210x297`）                                                                 |
| `--media-source 給紙口`                         | 給紙口                                                                                        |
| `--job-name 名前`・`--user-name 名前`           | ジョブの名前・利用者の名前                                                                    |
| `--strict`                                      | 守れない指定があるプリンタでは印刷しない                                                      |
| `--connect-timeout 秒`・`--response-timeout 秒` | 接続・応答の待ち時間（小数も書ける）                                                          |

終了コードは次のとおりです。

| コード | 意味                                                                                                                                         |
| ------ | -------------------------------------------------------------------------------------------------------------------------------------------- |
| 0      | 成功（送れた、または状態を表示した）                                                                                                         |
| 1      | 送れなかった・プリンタが断った（`PrintException`。理由を標準エラーに出す）                                                                   |
| 2      | 使い方の誤り（知らない指定、同じ指定の繰り返し、値の書き忘れ・誤り、URI の誤り、読めない・空・大きすぎるファイル、通常のファイルでないもの） |

```text
$ java -cp packages/print/target/classes dev.paperloom.print.PrintCommand ipp://192.168.1.20/ipp/print --status
プリンタ：ipp://192.168.1.20:631/ipp/print
状態：IDLE
状態の理由：なし
受け付け：はい
機種：（プリンタが答えた機種名）
印刷できる形式：application/pdf、image/jpeg、...

$ java -cp packages/print/target/classes dev.paperloom.print.PrintCommand ipp://192.168.1.20/ipp/print label.pdf --copies 2 --scaling none --media-size 70x40
送りました：ipp://192.168.1.20:631/ipp/print
ジョブ：12（状態：PENDING）
警告：プリンタは指定「media-col」を守れませんでした
```

文書を送り始めた後の失敗では、「印刷されたかもしれません」という警告を標準エラーに出します。

Windows で出力をファイルやパイプへ向けると、日本語が化けることがあります。そのときは `java` に `-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8` を付けてください。

## 送り先の決め方（セキュリティ）

- プリンタの URI は、アプリの設定やマスタから渡してください。帳票定義、印字データ、リクエストのパラメータの値で決めてはいけません。外から送り先を差し替えられると、サーバから社内のほかの機器へ通信させられます。
- ライブラリは、リダイレクト（HTTP 3xx）に従いません。プリンタの応答で、文書を別の送り先へ送らされないためです。
- JVM のプロキシの設定は使いません（プリンタは社内の LAN にあるので、プロキシを通すと届かないか、社外へ出ます）。
- IPP の応答の本文は 4 MiB までしか読みません。超えたら読むのをやめ、`INVALID_RESPONSE` にします。
- LPR のキューの名前とジョブ名・利用者名は、制御ファイルの命令を変えられないよう、文字を絞ります。送り先（`PrinterAddress`）は、`parse` を通さずに直接作っても同じ形だけを受け付けるので、ホストやキューの名前に改行などを混ぜて、別の送り先や命令に変えることはできません。
- プリンタが返した文字列（機種名・状態の理由・失敗の説明・無視した属性の名前）は、制御文字を空白に替え、255 文字で切ってから、結果と例外のメッセージに入れます。プリンタ（や、暗号化していない経路の途中）から、ログや端末に行や制御コードを紛れ込ませないためです。
- URI の誤りのメッセージには、ユーザ情報（パスワード）を書かず、長い入力は 200 文字で切ります。
- `ipp://`・`lpd://`・`socket://` は暗号化しません。文書の中身を経路で守る必要があるときは、`ipps://` を使ってください。
- 認証は扱いません。プリンタの側で、サーバのアドレスからの印刷を許してください。

## できないこと

| 項目                               | 扱い                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| ---------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| PDF を印刷できないプリンタへの変換 | このライブラリは変換を持ちません。ラベルプリンタの言語（SBPL・ZPL）のデータは、`paperloom-pdfbox` の `LabelPrinterData` で作り、`PrintDocument.FORMAT_RAW` で送ります。PWG Raster は作れません。IPP では、`status().supports(...)` で印刷できる形式を確かめます                                                                                                                                                                                         |
| 認証                               | IPP の HTTP 認証（401・403 は `REJECTED`）と、複合機の利用者コードは扱いません                                                                                                                                                                                                                                                                                                                                                                          |
| プリンタの探索                     | mDNS などで探しません。URI を設定で渡します                                                                                                                                                                                                                                                                                                                                                                                                             |
| 印刷が終わるまで待つ処理           | 受け取ったところで戻ります。結果が要るときは、`IppPrinter#job` で状態を問い合わせます                                                                                                                                                                                                                                                                                                                                                                   |
| ステープルなどの仕上げ             | 指定の項目にありません                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Raw の確認                         | 応答がないので、プリンタが文書を受け入れたか、印刷したか、紙切れなどで止まったかは分かりません。送り終えて接続を閉じたところで成功とします（プリンタが閉じなくても、全部を送り終えていれば成功です）。送り終えた後にプリンタが接続を強制的に切ったとき（RST）は、読まずに捨てたかもしれないので `CONNECTION_LOST` にします。文書の形式も伝えられません                                                                                                  |
| LPR の確認                         | プリンタが答えるのは受け取った（キューに入れた）ことまでで、印刷できたかは分かりません。状態の問い合わせもありません。文書の形式は伝えられず、プリンタが中身を見て判断します（データは「そのまま印刷する」`l` で送ります）。送信元のポートに特権ポート（721〜731）は使わないので、特権ポートからの接続だけを受け付ける設定の LPD では断られます（`REJECTED`）。ジョブのファイル名に入れるホスト名は、`paperloom-` に続く6文字（プロセスごとの乱数）です |
| IPP の複数の文書・ジョブの保留など | Print-Job・Get-Printer-Attributes・Get-Job-Attributes・Cancel-Job の4つの操作だけを送ります                                                                                                                                                                                                                                                                                                                                                             |

## 実機で確かめるときの目安

次は、実機で確かめるときの目安の一覧です。このライブラリは、テストの中の模擬のプリンタに対して確かめたもので、特定の機種で動くことは確かめていません。機種ごとに、次の順で確かめてください。

| 順  | 確かめること                       | 方法                                                                                                                       |
| --- | ---------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| 1   | プリンタで、使う送り方を有効にする | IPP・LPD・ポート 9100 の設定を、機器の管理画面で確かめる。認証なしで受け付けるか、サーバのアドレスから印刷できるかも見る   |
| 2   | IPP のパスを調べる                 | 機器の管理画面や説明書の IPP の URL を見る。`/ipp/print` で通らなければ（404）、機器が示すパスにする                       |
| 3   | PDF を印刷できるかを見る           | `--status` で、`印刷できる形式` に `application/pdf` が入っているか確かめる                                                |
| 4   | 1枚を印刷して、寸法を測る          | `--scaling none` を付けて送り、[プリンタの確認](../../docs/printer-check.md) の帳票で倍率と位置のずれを測る                |
| 5   | `sides`・`mediaSource` を試す      | 指定を付けて送り、指定どおりに出るか、`警告：プリンタは指定「…」を守れませんでした`（`ignoredAttributes`）が出ないかを見る |
| 6   | Raw・LPR は、現物で確かめる        | 状態が分からないので、送って紙が出るかを見る。止まっているときの失敗の出方（`TIMEOUT` など）も試す                         |

## 構成

| パッケージ・クラス                                                       | 役割                                                                                                   |
| ------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------ |
| `dev.paperloom.print.NetworkPrinter`                                     | 利用側が使うインタフェース。`of(uri)` で送り方を選ぶ                                                   |
| `IppPrinter`・`LprPrinter`・`RawPrinter`                                 | 3つの送り方の実装。`IppPrinter` だけが `job`・`cancel` を持つ                                          |
| `PrinterAddress`・`PrintProtocol`                                        | URI の読み取りと、送り先                                                                               |
| `PrintDocument`・`PrintOptions`・`PrintSettings`                         | 送る文書・印刷の指定・接続の設定                                                                       |
| `PrintReceipt`・`JobStatus`・`JobState`・`PrinterStatus`・`PrinterState` | 結果とプリンタ・ジョブの状態                                                                           |
| `PrintException`                                                         | 失敗の理由（`Reason`）と、文書を送り始めた後か（`documentSent`）                                       |
| `PrinterSocket`・`LprControlFile`                                        | Raw と LPR が使うソケット（すべての待ちに上限）と、LPR の制御ファイル                                  |
| `PrintCommand`・`PrintArguments`                                         | コマンドラインでの確認                                                                                 |
| `dev.paperloom.print.ipp`                                                | IPP の符号化（RFC 8010）・HTTP での送受信・属性の組み立て・応答の読み取り。内部用で、公開 API ではない |

## 確認

```sh
mvn -pl packages/print test
```

テストは、実機を使わず、テストの中に立てた模擬のプリンタ（IPP の HTTP サーバ、LPD と Raw のソケット）に送って確かめます。IPP の符号化は、RFC 8010 にならって手で組んだバイト列と突き合わせます。受信が止まる、応答が来ない、途中で切れる、応答が大きすぎる、といった失敗も模擬のプリンタで再現しています。

## ライセンス

MIT ライセンスです。第三者のコードは含みません（IPP の符号化と操作は、RFC と PWG の仕様から書いたものです）。
