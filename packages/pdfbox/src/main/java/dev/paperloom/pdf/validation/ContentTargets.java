package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.FieldReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 印字データの中身を確かめる対象（{@link RecordContent}）を、帳票定義から集める（core の validation/content-targets.ts
 * と同じ）。どの値を画像のパス・バーコード・文字として描くかは帳票定義だけで決まるので、印字データが何件でも1回だけ集める。
 * どの一覧も、部品の出てきた順に並ぶ。
 */
final class ContentTargets {

  /** 値の在りか。list が null なら帳票の values の項目。 */
  record Source(String list, String field) {
    String key() {
      return list == null ? "values/" + field : "lists/" + list + "/" + field;
    }
  }

  /** バーコードにする値と、その描き方。表の列のバーコードは format だけを当てる（barcode 部品は null）。 */
  record BarcodeTarget(Source source, String symbology, String errorCorrection, Object format) {}

  /** 文字として描く値と、その書体（重複なし、部品の出てきた順）。 */
  record TextTarget(Source source, List<String> fonts) {}

  /** 画像のパスを持つ values の項目（image の field）。 */
  private final List<Source> images = new ArrayList<>();
  private final List<BarcodeTarget> barcodes = new ArrayList<>();
  /** 値の在りかごとの、その値を描く書体。 */
  private final Map<String, TextTarget> texts = new LinkedHashMap<>();

  ContentTargets(JsonObject root) {
    String formFont = root.string("font", Defaults.FONT);
    for (ComponentVisit visit : ComponentVisit.walk(root)) {
      JsonObject component = visit.component();
      switch (visit.type()) {
        case "text" -> {
          Source source = valueSource(component);
          if (source != null) {
            addText(source, component.string("font", formFont));
          }
        }
        case "image" -> {
          Source source = valueSource(component);
          if (source != null) {
            images.add(source);
          }
        }
        case "barcode" -> {
          Source source = valueSource(component);
          if (source != null) {
            barcodes.add(new BarcodeTarget(source, component.string("symbology"), component.string("errorCorrection", Defaults.QR_ERROR_CORRECTION), null));
          }
        }
        case "table", "fixedTable" -> columns(component, formFont);
        default -> {
          // 印字データの値を描かない部品。
        }
      }
    }
    if (root.has("watermark")) {
      JsonObject watermark = root.object("watermark");
      Source source = valueSource(watermark);
      if (source != null) {
        addText(source, watermark.string("font", formFont));
      }
    }
  }

  List<Source> images() {
    return images;
  }

  List<BarcodeTarget> barcodes() {
    return barcodes;
  }

  List<TextTarget> texts() {
    return List.copyOf(texts.values());
  }

  private void columns(JsonObject table, String formFont) {
    for (JsonObject column : table.objects("columns")) {
      Source source = new Source(table.string("source"), column.string("field"));
      if (column.has("barcode")) {
        JsonObject spec = column.object("barcode");
        barcodes.add(new BarcodeTarget(source, spec.string("symbology"), spec.string("errorCorrection", Defaults.QR_ERROR_CORRECTION), column.raw("format")));
      } else {
        addText(source, table.string("font", formFont));
      }
      // 下段（2段の明細）はいつも文字で描く。
      if (column.has("lower")) {
        addText(new Source(table.string("source"), column.object("lower").string("field")), table.string("font", formFont));
      }
    }
  }

  /** field が帳票の values の項目を指すときだけ、値の在りかにする（$page などは印字データの値ではない）。 */
  private static Source valueSource(JsonObject component) {
    if (!component.has("field")) {
      return null;
    }
    FieldReference reference = FieldReference.parse(component.string("field"));
    return reference != null && reference.kind() == FieldReference.Kind.VALUE ? new Source(null, reference.name()) : null;
  }

  private void addText(Source source, String font) {
    List<String> fonts = texts.computeIfAbsent(source.key(), key -> new TextTarget(source, new ArrayList<>())).fonts();
    if (!fonts.contains(font)) {
      fonts.add(font);
    }
  }
}
