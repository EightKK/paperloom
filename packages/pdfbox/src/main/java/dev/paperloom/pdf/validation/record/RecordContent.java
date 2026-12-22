package dev.paperloom.pdf.validation.record;

import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.AssetPaths;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.pagination.RenderPage;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.validation.record.ContentTargets.BarcodeTarget;
import dev.paperloom.pdf.validation.record.ContentTargets.Source;
import dev.paperloom.pdf.validation.record.ContentTargets.TextTarget;
import dev.paperloom.pdf.validation.record.ContentTargets.TextUse;
import dev.paperloom.pdf.validation.rules.InputsRule;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 印字データの中身を、帳票定義の描き方に照らして確かめる（core の validation/record-content.ts と同じ規則・同じ順）。
 *
 * <ul>
 *   <li>data.barcode_invalid：バーコードにする値が、その種類のバーコードにできない（qrcode・datamatrix・pdf417 は確かめない）
 *   <li>data.unsupported_character：値を印字する文字（部品の書式・前後の文言を当てたもの）が、その部品の書体にない
 * </ul>
 *
 * どちらも警告。あわせて、画像（image の field）の値が画像の相対パスの形でなければ data.invalid_asset_path（エラー）。
 * 帳票定義から確かめる値の一覧（{@link ContentTargets}）を1回だけ作り、印字データの件数だけ使う。
 */
public final class RecordContent {

  /**
   * どんな文字でも受け付け、入りきらないときだけ描けないバーコード。値の検査は描画のとき（render.barcode_invalid）に
   * 任せる（core の CAPACITY_ONLY と同じ）。
   */
  private static final Set<String> CAPACITY_ONLY = Set.of("qrcode", "datamatrix", "pdf417");

  private final FormDefinition definition;
  private final ContentTargets targets;
  /** 帳票定義の formats。FormDefinition.formats() は呼ぶたびに作るので、印字データの値ごとに作らないよう1回だけ読む。 */
  private final Map<String, JsonObject> formats;

  public RecordContent(FormDefinition definition) {
    this.definition = definition;
    this.targets = new ContentTargets(definition.json());
    this.formats = definition.formats();
  }

  /** 1件の印字データについて、集計・画像・バーコード・文字の問題を、この順で返す。 */
  List<Issue> check(FormData data, String basePath) {
    List<Issue> issues = new ArrayList<>();
    checkSums(data, basePath, issues);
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
        checkCharacters(target.uses(), located, issues);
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
            : ValueFormatter.formatOnly(located.value(), target.format(), formats);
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

  /**
   * 印字する文字に、書体にない文字があるか。値そのものではなく、描画と同じ ValueFormatter で描き方ごとに文字にしたもの
   * （書式を当て、前後の文言を付け、値が空なら emptyText）を確かめる。map で書体にない文字に変わる値・数値の書式の記号・
   * 前後の文言の文字は印字されるので知らせ、map で別の文字に変わる値の文字は印字されないので知らせない。
   * 1つの値を描き方の違う部品で描いても、知らせるのは値ごとに1件（書体ごとの理由を並べる）。
   */
  private void checkCharacters(List<TextUse> uses, Located located, List<Issue> issues) {
    List<String> reasons = new ArrayList<>();
    missingCharactersByFont(uses, located.value()).forEach((font, missing) -> {
      if (!missing.isEmpty()) {
        reasons.add(FontCoverage.describe(font, List.copyOf(missing)));
      }
    });
    if (!reasons.isEmpty()) {
      issues.add(
          Issue.warning(
              "data.unsupported_character",
              located.path(),
              String.join("。", reasons)
                  + "。ブラウザでは端末にある別の書体で描き、Java の PDF では読み込んだ他の書体にあればその字形で描き、なければ描きません（幅だけ空けます）。見た目が変わるか文字が欠けるので、字形の近い文字に置き換えるか、その文字のある書体を選んでください。書式（map など）・prefix・suffix・emptyText から出た文字なら、帳票定義を直してください"));
    }
  }

  /** 描き方ごとに印字する文字のうち、書体にない文字。書体ごとにまとめる（書体の出てきた順、文字は重複なし）。 */
  private Map<String, Set<String>> missingCharactersByFont(List<TextUse> uses, Object value) {
    Map<String, Set<String>> missingByFont = new LinkedHashMap<>();
    for (TextUse use : uses) {
      missingByFont
          .computeIfAbsent(use.font(), font -> new LinkedHashSet<>())
          .addAll(FontCoverage.unsupportedCharacters(use.font(), use.printed(value, formats)));
    }
    return missingByFont;
  }

  /** 安全な範囲を超えうる値があるときだけ、描画と同じ明細条件・ページ境界で集計を確かめる。 */
  private void checkSums(FormData data, String basePath, List<Issue> issues) {
    if (targets.sums().isEmpty() || data.lists().values().stream().noneMatch(rows ->
        rows.stream().anyMatch(row -> row.values().stream().anyMatch(value ->
            value instanceof Number n && Math.abs(n.doubleValue()) * rows.size() >= InputsRule.SAFE_NUMBER_LIMIT)))) {
      return;
    }
    List<RenderPage> pages = Paginator.paginate(definition, List.of(data), 0);
    for (String field : targets.sums()) {
      for (RenderPage page : pages) {
        Object value = ValueResolver.resolve(field, page.scope());
        if (value instanceof Number n && Math.abs(n.doubleValue()) > InputsRule.SAFE_NUMBER_LIMIT) {
          issues.add(Issue.error("data.out_of_range", basePath + "/lists", "「" + field + "」の集計結果が安全な数値の範囲を超えます"));
          break;
        }
      }
    }
  }
}
