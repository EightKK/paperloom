package dev.paperloom.print.ipp;

import dev.paperloom.print.PrintOptions;
import dev.paperloom.print.PrinterAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 操作ごとの要求の属性を組み立てる（RFC 8011 4.2・4.3、PWG 5100.x）。印刷の指定（{@link PrintOptions}）を IPP の属性に
 * 直すのは、ここだけ。
 */
public final class IppRequests {

  /** 名前（job-name・requesting-user-name）の上限。RFC 8011 5.1.3 の name は 255 オクテットまで。 */
  static final int MAX_NAME_OCTETS = 255;

  /** 文字列の文字コード。日本語のジョブ名を送るので utf-8（RFC 8011 でプリンタが必ず対応する文字コード）。 */
  private static final String CHARSET = "utf-8";

  /** 送る文字列の言語と、プリンタの説明（status-message）の言語。どのプリンタも対応する英語にする。 */
  private static final String NATURAL_LANGUAGE = "en";

  /** 用紙の大きさの単位。media-size は 1/100 mm の整数で送る（PWG 5100.7）。 */
  private static final int HUNDREDTHS_PER_MM = 100;

  /** IPP の keyword の形（RFC 8011 5.1.4。英小文字・数字・- _ .）。 */
  private static final Pattern KEYWORD = Pattern.compile("[a-z0-9._-]+");

  /** status() で問い合わせる属性。必要なものだけを頼み、応答を小さくする。 */
  private static final List<String> PRINTER_STATUS_ATTRIBUTES = List.of(
      "printer-state", "printer-state-reasons", "printer-is-accepting-jobs", "printer-make-and-model",
      "document-format-supported");

  /** job() で問い合わせる属性。 */
  private static final List<String> JOB_STATUS_ATTRIBUTES = List.of("job-id", "job-state", "job-state-reasons");

  private IppRequests() {}

  /** Print-Job。指定のない項目は送らず、プリンタの既定に任せる。 */
  public static List<IppGroup> printJob(PrinterAddress address, String documentFormat, PrintOptions options) {
    List<IppAttribute> operation = new ArrayList<>(target(address));
    operation.add(userName(options.userName()));
    operation.add(IppAttribute.of("job-name", IppValue.name(truncate(options.jobName(), MAX_NAME_OCTETS))));
    if (options.strict()) {
      operation.add(IppAttribute.of("ipp-attribute-fidelity", IppValue.bool(true)));
    }
    operation.add(IppAttribute.of("document-format", IppValue.mimeMediaType(documentFormat)));
    List<IppAttribute> job = jobAttributes(options);
    if (job.isEmpty()) {
      return List.of(new IppGroup(IppTag.OPERATION_ATTRIBUTES, operation));
    }
    return List.of(new IppGroup(IppTag.OPERATION_ATTRIBUTES, operation), new IppGroup(IppTag.JOB_ATTRIBUTES, job));
  }

  /** Get-Printer-Attributes。状態・理由・受け付け・機種・印刷できる形式を頼む。 */
  public static List<IppGroup> getPrinterAttributes(PrinterAddress address, String userName) {
    List<IppAttribute> operation = new ArrayList<>(target(address));
    operation.add(userName(userName));
    operation.add(requestedAttributes(PRINTER_STATUS_ATTRIBUTES));
    return List.of(new IppGroup(IppTag.OPERATION_ATTRIBUTES, operation));
  }

  /** Get-Job-Attributes。ジョブの番号・状態・理由を頼む。 */
  public static List<IppGroup> getJobAttributes(PrinterAddress address, String userName, int jobId) {
    List<IppAttribute> operation = jobTarget(address, userName, jobId);
    operation.add(requestedAttributes(JOB_STATUS_ATTRIBUTES));
    return List.of(new IppGroup(IppTag.OPERATION_ATTRIBUTES, operation));
  }

  /** Cancel-Job。 */
  public static List<IppGroup> cancelJob(PrinterAddress address, String userName, int jobId) {
    return List.of(new IppGroup(IppTag.OPERATION_ATTRIBUTES, jobTarget(address, userName, jobId)));
  }

  /** どの要求も、文字コード・言語・送り先の順で始める（RFC 8011 4.1.4・4.1.5）。 */
  private static List<IppAttribute> target(PrinterAddress address) {
    return List.of(
        IppAttribute.of("attributes-charset", IppValue.charset(CHARSET)),
        IppAttribute.of("attributes-natural-language", IppValue.naturalLanguage(NATURAL_LANGUAGE)),
        IppAttribute.of("printer-uri", IppValue.uri(address.uri())));
  }

  /** ジョブへの操作では、送り先の直後にジョブの番号を置く（RFC 8011 4.3.3 の target）。 */
  private static List<IppAttribute> jobTarget(PrinterAddress address, String userName, int jobId) {
    List<IppAttribute> operation = new ArrayList<>(target(address));
    operation.add(IppAttribute.of("job-id", IppValue.integer(jobId)));
    operation.add(userName(userName));
    return operation;
  }

  private static IppAttribute userName(String userName) {
    return IppAttribute.of("requesting-user-name", IppValue.name(truncate(userName, MAX_NAME_OCTETS)));
  }

  private static IppAttribute requestedAttributes(List<String> names) {
    return new IppAttribute("requested-attributes", names.stream().map(IppValue::keyword).toList());
  }

  /** ジョブの属性（PWG 5100.x の Job Template）。並びは送る順。 */
  private static List<IppAttribute> jobAttributes(PrintOptions options) {
    List<IppAttribute> job = new ArrayList<>();
    options.copies().ifPresent(copies -> job.add(IppAttribute.of("copies", IppValue.integer(copies))));
    options.sides().ifPresent(sides -> job.add(keyword("sides", sides.keyword())));
    options.colorMode().ifPresent(mode -> job.add(keyword("print-color-mode", mode.keyword())));
    options.scaling().ifPresent(scaling -> job.add(keyword("print-scaling", scaling.keyword())));
    options.mediaName().ifPresent(name -> job.add(keywordOrName("media", name)));
    mediaCol(options).ifPresent(job::add);
    return job;
  }

  /** 用紙の大きさと給紙口は、media-col のメンバーにまとめて送る（PWG 5100.7）。 */
  private static Optional<IppAttribute> mediaCol(PrintOptions options) {
    List<IppAttribute> members = new ArrayList<>();
    options.mediaSize().ifPresent(size -> members.add(IppAttribute.of("media-size", IppValue.collection(
        IppAttribute.of("x-dimension", IppValue.integer(hundredthsOfMm(size.widthMm()))),
        IppAttribute.of("y-dimension", IppValue.integer(hundredthsOfMm(size.heightMm())))))));
    options.mediaSource().ifPresent(source -> members.add(keywordOrName("media-source", source)));
    if (members.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(IppAttribute.of("media-col", new IppValue.Collection(members)));
  }

  private static int hundredthsOfMm(double mm) {
    return Math.toIntExact(Math.round(mm * HUNDREDTHS_PER_MM));
  }

  private static IppAttribute keyword(String name, String value) {
    return IppAttribute.of(name, IppValue.keyword(value));
  }

  /**
   * keyword か name のどちらでもよい属性（media・media-source は {@code type2 keyword | name}）。PrintOptions は大文字も
   * 受け付けるが、大文字を含む値は keyword の形ではないので、プリンタ独自の名前として name で送る。
   */
  private static IppAttribute keywordOrName(String name, String value) {
    return IppAttribute.of(name, KEYWORD.matcher(value).matches() ? IppValue.keyword(value) : IppValue.name(value));
  }

  /** UTF-8 で maxOctets バイトに収まるよう、文字の途中で切らずに後ろを落とす。 */
  static String truncate(String value, int maxOctets) {
    if (value.getBytes(StandardCharsets.UTF_8).length <= maxOctets) {
      return value;
    }
    StringBuilder kept = new StringBuilder();
    int octets = 0;
    for (int codePoint : value.codePoints().toArray()) {
      int length = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
      if (octets + length > maxOctets) {
        break;
      }
      kept.appendCodePoint(codePoint);
      octets += length;
    }
    return kept.toString();
  }
}
