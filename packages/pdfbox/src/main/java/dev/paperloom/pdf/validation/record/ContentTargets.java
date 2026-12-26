package dev.paperloom.pdf.validation.record;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.rules.ComponentVisit;
import dev.paperloom.pdf.values.FieldReference;
import dev.paperloom.pdf.values.ValueFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 印字データの中身を確かめる対象（{@link RecordContent}）を、帳票定義から集める（core の validation/content-targets.ts
 * と同じ）。どの値を画像のパス・バーコード・文字として描くかは帳票定義だけで決まるので、印字データが何件でも1回だけ集める。
 * どの一覧も、部品の出てきた順に並ぶ。
 */
final class ContentTargets {

  /** 値を印字する文字にする項目。text 部品と表の段（上段・下段）が持つ。 */
  private static final List<String> VALUE_TEXT_KEYS = List.of("format", "prefix", "suffix", "emptyText");

  /** 値の在りか。list が null なら帳票の values の項目。 */
  record Source(String list, String field) {
    String key() {
      return list == null ? "values/" + field : "lists/" + list + "/" + field;
    }
  }

  /** バーコードにする値と、その描き方。表の列のバーコードは format だけを当てる（barcode 部品は null）。 */
  record BarcodeTarget(Source source, String symbology, String errorCorrection, Object format) {}

  /**
   * 値を文字として描く1つの描き方（core の TextUse）。同じ値でも、部品ごとに書体も書式も違うことがあり、印字する文字は
   * 描き方ごとに決まる（map の書式で別の文字に変わる、prefix・suffix が付く、など）。
   *
   * @param options 値を印字する文字にする指定（format・prefix・suffix・emptyText のうち書いたもの）。透かしは書式を
   *     使わず値をそのまま描くので空
   */
  record TextUse(String font, Map<String, Object> options) {

    /** 描画と同じ規則で、値を印字する文字にする（書式を当て、前後の文言を付け、値が空なら emptyText）。 */
    String printed(Object value, Map<String, JsonObject> formats) {
      return ValueFormatter.format(value, JsonObject.of(options), formats);
    }
  }

  /** 文字として描く値と、その描き方（同じ書体・書式のものは1つにまとめ、部品の出てきた順）。 */
  record TextTarget(Source source, List<TextUse> uses) {}

  /** 画像のパスを持つ、values の項目（image の field）と一覧の行の項目（表の列の image）。 */
  private final List<Source> images = new ArrayList<>();
  private final List<BarcodeTarget> barcodes = new ArrayList<>();
  /** 値の在りかごとの、その値の描き方。 */
  private final Map<String, TextTarget> texts = new LinkedHashMap<>();

  private final Set<String> sums = new LinkedHashSet<>();

  Set<String> sums() {
    return sums;
  }

  private void addSum(JsonObject component) {
    if (!component.has("field")) return;
    String field = component.string("field");
    FieldReference parsed = FieldReference.parse(field);
    if (parsed != null && parsed.field() != null) sums.add(field);
  }

  ContentTargets(JsonObject root) {
    String formFont = root.string("font", Defaults.FONT);
    for (ComponentVisit visit : ComponentVisit.walk(root)) {
      JsonObject component = visit.component();
      addSum(component);
      switch (visit.type()) {
        case "text" -> {
          Source source = valueSource(component);
          if (source != null) {
            addText(source, component.string("font", formFont), component);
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
      addSum(watermark);
      Source source = valueSource(watermark);
      if (source != null) {
        // 透かしは書式を使わず、値をそのまま描く（ComponentText.unformattedTextOf と同じ）。
        addText(source, watermark.string("font", formFont), JsonObject.empty());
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
    String font = table.string("font", formFont);
    for (JsonObject column : table.objects("columns")) {
      Source source = new Source(table.string("source"), column.string("field"));
      if (column.has("barcode")) {
        JsonObject spec = column.object("barcode");
        barcodes.add(new BarcodeTarget(source, spec.string("symbology"), spec.string("errorCorrection", Defaults.QR_ERROR_CORRECTION), column.raw("format")));
      } else if (column.has("image")) {
        // 画像の列は、値を画像のパスとして確かめる（image 部品の field と同じ）。
        images.add(source);
      } else {
        addText(source, font, column);
      }
      // 下段（2段の明細）はいつも文字で描き、下段の書式と前後の文言を当てる。
      if (column.has("lower")) {
        JsonObject lower = column.object("lower");
        addText(new Source(table.string("source"), lower.string("field")), font, lower);
      }
    }
    if (table.has("group")) {
      JsonObject header = table.object("group").object("header");
      addText(new Source(table.string("source"), header.string("field")), font, header);
    }
    for (JsonObject style : table.objects("rowStyles")) {
      for (JsonObject cell : style.objects("mergedCells")) {
        addText(new Source(table.string("source"), cell.string("field")), font, cell);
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

  /**
   * 値の描き方を足す。同じ描き方を何度も書式に通さないよう、1つにまとめる（同じ値を見出しと本文の両方に描く、など）。
   *
   * @param owner 値を文字にする指定を持つもの（text 部品・表の段）。format・prefix・suffix・emptyText だけを使う
   */
  private void addText(Source source, String font, JsonObject owner) {
    Map<String, Object> options = new LinkedHashMap<>();
    for (String key : VALUE_TEXT_KEYS) {
      if (owner.has(key)) {
        options.put(key, owner.raw(key));
      }
    }
    TextUse use = new TextUse(font, options);
    List<TextUse> uses = texts.computeIfAbsent(source.key(), key -> new TextTarget(source, new ArrayList<>())).uses();
    if (!uses.contains(use)) {
      uses.add(use);
    }
  }
}
