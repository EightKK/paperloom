package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.AssetPaths;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.validation.ContentTargets.BarcodeTarget;
import dev.paperloom.pdf.validation.ContentTargets.Source;
import dev.paperloom.pdf.validation.ContentTargets.TextTarget;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueFormatter;
import java.util.ArrayList;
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
 * 帳票定義から確かめる値の一覧（{@link ContentTargets}）を1回だけ作り、印字データの件数だけ使う。
 */
final class RecordContent {

  /**
   * どんな文字でも受け付け、入りきらないときだけ描けないバーコード。値の検査は描画のとき（render.barcode_invalid）に
   * 任せる（core の CAPACITY_ONLY と同じ）。
   */
  private static final Set<String> CAPACITY_ONLY = Set.of("qrcode", "datamatrix", "pdf417");

  private final FormDefinition definition;
  private final ContentTargets targets;

  RecordContent(FormDefinition definition) {
    this.definition = definition;
    this.targets = new ContentTargets(definition.json());
  }

  /** 1件の印字データについて、画像・バーコード・文字の問題を、この順で返す。 */
  List<Issue> check(FormData data, String basePath) {
    List<Issue> issues = new ArrayList<>();
    for (Source source : targets.images()) {
      for (Located located : valuesAt(source, data, basePath)) {
        checkImagePath(located, issues);
      }
    }
    for (BarcodeTarget target : targets.barcodes()) {
      for (Located located : valuesAt(target.source(), data, basePath)) {
        checkBarcode(target, located, issues);
      }
    }
    for (TextTarget target : targets.texts()) {
      for (Located located : valuesAt(target.source(), data, basePath)) {
        checkCharacters(target.fonts(), located, issues);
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
