package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.AssetPaths;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.FieldReference;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 印字データの中身を、帳票定義の描き方に照らして確かめる（core の validation/record-content.ts と同じ規則・同じ順）。
 *
 * <ul>
 *   <li>data.barcode_invalid：バーコードにする値が、その種類のバーコードにできない（qrcode・datamatrix・pdf417 は確かめない）
 *   <li>data.unsupported_character：値の文字が、その値を描く部品の書体にない
 * </ul>
 *
 * どちらも警告。あわせて、画像（image の field）の値が画像の相対パスの形でなければ data.invalid_asset_path（エラー）。
 * 帳票定義から確かめる値の一覧を1回だけ作り、印字データの件数だけ使う。
 */
final class RecordContent {

  /** 値の在りか。list が null なら帳票の values の項目。 */
  private record Source(String list, String field) {
    String key() {
      return list == null ? "values/" + field : "lists/" + list + "/" + field;
    }
  }

  private record BarcodeTarget(Source source, String symbology, String errorCorrection, Object format) {}

  /**
   * どんな文字でも受け付け、入りきらないときだけ描けないバーコード。値の検査は描画のとき（render.barcode_invalid）に
   * 任せる（core の CAPACITY_ONLY と同じ）。
   */
  private static final Set<String> CAPACITY_ONLY = Set.of("qrcode", "datamatrix", "pdf417");

  private final FormDefinition definition;
  /** 画像のパスを持つ values の項目（image の field）。 */
  private final List<Source> images = new ArrayList<>();
  private final List<BarcodeTarget> barcodes = new ArrayList<>();
  /** 値の在りかごとの、その値を描く書体（部品の出てきた順）。 */
  private final Map<String, List<String>> textFonts = new LinkedHashMap<>();
  private final Map<String, Source> textSources = new LinkedHashMap<>();

  RecordContent(FormDefinition definition) {
    this.definition = definition;
    JsonObject root = definition.json();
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
    textSources.putIfAbsent(source.key(), source);
    List<String> fonts = textFonts.computeIfAbsent(source.key(), key -> new ArrayList<>());
    if (!fonts.contains(font)) {
      fonts.add(font);
    }
  }

  /** 1件の印字データについて、画像・バーコード・文字の問題を、この順で返す。 */
  List<Issue> check(FormData data, String basePath) {
    List<Issue> issues = new ArrayList<>();
    for (Source source : images) {
      for (Located located : valuesAt(source, data, basePath)) {
        checkImagePath(located, issues);
      }
    }
    for (BarcodeTarget target : barcodes) {
      for (Located located : valuesAt(target.source(), data, basePath)) {
        checkBarcode(target, located, issues);
      }
    }
    for (Map.Entry<String, Source> entry : textSources.entrySet()) {
      for (Located located : valuesAt(entry.getValue(), data, basePath)) {
        checkCharacters(textFonts.get(entry.getKey()), located, issues);
      }
    }
    return issues;
  }

  private record Located(Object value, String path) {}

  private static List<Located> valuesAt(Source source, FormData data, String basePath) {
    if (source.list() == null) {
      return List.of(new Located(data.values().get(source.field()), basePath + "/values/" + source.field()));
    }
    List<Map<String, Object>> rows = data.lists().getOrDefault(source.list(), List.of());
    List<Located> located = new ArrayList<>();
    for (int index = 0; index < rows.size(); index++) {
      located.add(
          new Located(rows.get(index).get(source.field()), basePath + "/lists/" + source.list() + "/" + index + "/" + source.field()));
    }
    return located;
  }

  /** 画像のパスの形。空なら描かないので確かめない。文字列でない値は型の検証（data.type_mismatch）に任せる。 */
  private static void checkImagePath(Located located, List<Issue> issues) {
    if (located.value() instanceof String path && !path.isEmpty() && !AssetPaths.isAssetPath(path)) {
      issues.add(
          Issue.error(
              "data.invalid_asset_path",
              located.path(),
              "画像「" + path + "」：png・jpg・webp・svg の相対パスで指定してください（.. や URL は使えません）"));
    }
  }

  /** 描画と同じ値：barcode 部品は値をそのまま文字に、表の列は format だけを当てる。 */
  private void checkBarcode(BarcodeTarget target, Located located, List<Issue> issues) {
    String text =
        target.source().list() == null
            ? ScalarValues.toStringOrEmpty(located.value())
            : ValueFormatter.formatOnly(located.value(), target.format(), definition.formats());
    if (text.isEmpty() || CAPACITY_ONLY.contains(target.symbology())) {
      return;
    }
    try {
      Barcodes.encode(target.symbology(), text, target.errorCorrection());
    } catch (BarcodeException error) {
      issues.add(
          Issue.warning(
              "data.barcode_invalid",
              located.path(),
              "バーコードにできない値です（" + error.getMessage() + "）。バーコードの種類：" + target.symbology()));
    }
  }

  private static void checkCharacters(List<String> fonts, Located located, List<Issue> issues) {
    if (!(located.value() instanceof String text)) {
      return;
    }
    List<String> reasons = new ArrayList<>();
    for (String font : fonts) {
      List<String> missing = FontCoverage.unsupportedCharacters(font, text);
      if (!missing.isEmpty()) {
        reasons.add(FontCoverage.describe(font, missing));
      }
    }
    if (!reasons.isEmpty()) {
      issues.add(
          Issue.warning(
              "data.unsupported_character",
              located.path(),
              String.join("。", reasons)
                  + "。ブラウザでは端末にある別の書体で描き、Java の PDF では読み込んだ他の書体にあればその字形で描き、なければ描きません（幅だけ空けます）。見た目が変わるか文字が欠けるので、字形の近い文字に置き換えるか、その文字のある書体を選んでください"));
    }
  }
}
