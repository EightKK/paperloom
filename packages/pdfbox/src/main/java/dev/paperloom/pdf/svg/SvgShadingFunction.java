package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;

/**
 * グラデーションの色の区切りを、PDF の陰影（shading）が使う関数にする。区切りの間を直線でつなぐ関数（Type 2）を、
 * 0〜1 の範囲で継ぎ合わせる（Type 3）。
 */
final class SvgShadingFunction {

  private SvgShadingFunction() {}

  /** 色の区切りを、0〜1 をつなぐ関数（Type 3 の継ぎ合わせ）にする。 */
  static COSDictionary of(List<double[]> stops) {
    List<double[]> points = new ArrayList<>(stops);
    if (points.get(0)[0] > 0) {
      double[] first = points.get(0).clone();
      first[0] = 0;
      points.add(0, first);
    }
    if (points.get(points.size() - 1)[0] < 1) {
      double[] last = points.get(points.size() - 1).clone();
      last[0] = 1;
      points.add(last);
    }
    if (points.size() == 1) {
      double[] only = points.get(0).clone();
      only[0] = 1;
      points.add(only);
    }
    COSArray functions = new COSArray();
    COSArray bounds = new COSArray();
    COSArray encode = new COSArray();
    for (int index = 0; index + 1 < points.size(); index++) {
      functions.add(exponential(points.get(index), points.get(index + 1)));
      if (index > 0) {
        bounds.add(new COSFloat((float) points.get(index)[0]));
      }
      encode.add(COSInteger.ZERO);
      encode.add(COSInteger.ONE);
    }
    COSDictionary function = new COSDictionary();
    function.setInt(COSName.FUNCTION_TYPE, 3);
    function.setItem(COSName.DOMAIN, range(0, 1));
    function.setItem(COSName.FUNCTIONS, functions);
    function.setItem(COSName.BOUNDS, bounds);
    function.setItem(COSName.ENCODE, encode);
    return function;
  }

  private static COSDictionary exponential(double[] from, double[] to) {
    COSDictionary function = new COSDictionary();
    function.setInt(COSName.FUNCTION_TYPE, 2);
    function.setItem(COSName.DOMAIN, range(0, 1));
    COSArray c0 = new COSArray();
    COSArray c1 = new COSArray();
    for (int index = 1; index < 4; index++) {
      c0.add(new COSFloat((float) from[index]));
      c1.add(new COSFloat((float) to[index]));
    }
    function.setItem(COSName.C0, c0);
    function.setItem(COSName.C1, c1);
    function.setInt(COSName.N, 1);
    return function;
  }

  private static COSArray range(int from, int to) {
    COSArray array = new COSArray();
    array.add(COSInteger.get(from));
    array.add(COSInteger.get(to));
    return array;
  }
}
