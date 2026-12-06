package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.Map;

/**
 * 部品に表示する文字と、バーコードにする値を決める。vue の values/component-text.ts と同じ規則。
 * 描画（text・barcode・透かし・表のセル）が、値の取り出し方と書式の当て方をここにそろえる。
 */
public final class ComponentText {

  private ComponentText() {}

  /** text 部品の文字。固定の文言（text）には書式や前後の文言を付けない。 */
  public static String textOf(JsonObject component, RenderScope scope, Map<String, JsonObject> formats) {
    if (component.has("text")) {
      return component.string("text");
    }
    if (!component.has("field")) {
      return "";
    }
    return ValueFormatter.format(ValueResolver.resolve(component.string("field"), scope), component, formats);
  }

  /**
   * 書式を当てない文字。固定の文言（text）か、field の値をそのまま文字にしたもの（値がなければ空）。
   * barcode 部品の値（vue の barcodeValueOf）と、透かしの文字（vue の WatermarkLayer）に使う。
   */
  public static String unformattedTextOf(JsonObject component, RenderScope scope) {
    if (component.has("text")) {
      return component.string("text");
    }
    Object value = component.has("field") ? ValueResolver.resolve(component.string("field"), scope) : null;
    return ScalarValues.toStringOrEmpty(value);
  }

  /**
   * 表の列に描くバーコードの値。format だけを当て、prefix・suffix・emptyText は付けない。
   * 値が空なら空文字を返す（その行にはバーコードを描かない）。
   */
  public static String cellBarcodeValueOf(JsonObject column, Map<String, Object> row, Map<String, JsonObject> formats) {
    return ValueFormatter.formatOnly(ValueResolver.rowValue(row, column.string("field")), column.raw("format"), formats);
  }

  /** 表のセルの文字。列の段（上段＝列そのもの、下段＝lower）の書式と前後の文言を当てる。 */
  public static String cellTextOf(JsonObject cell, Map<String, Object> row, Map<String, JsonObject> formats) {
    return ValueFormatter.format(ValueResolver.rowValue(row, cell.string("field")), cell, formats);
  }
}
