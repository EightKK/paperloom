package dev.paperloom.pdf.json;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON を読み込み、Map・List・String・Number・Boolean・null の組み合わせにする。
 * Jackson を使うのはこのクラスだけにする（Jackson 3 に移るときは import を変えるだけで済む）。
 *
 * <p>値は Jackson の ObjectMapper で Object として読んだときと同じ形にする（整数は Integer・Long・BigInteger、
 * 小数は Double、オブジェクトは項目の順を保つ LinkedHashMap）。ObjectMapper は入れ子を再帰でたどり、
 * Jackson は入れ子の深さにも上限（既定 1000 段）を持つので、深い入れ子の JSON は読み込みの例外になる。
 * ブラウザの JSON.parse は読めて、帳票定義の検証が入れ子の深さの誤り（schema.invalid）として返すので、
 * 同じ結果にするため、ここでは再帰を使わずに組み立て、深さの上限を外す（深さは検証で確かめる）。
 */
public final class Json {

  /** 入れ子の深さの上限を外した読み込み。文字列の長さなどのほかの上限は Jackson の既定のまま。 */
  private static final JsonFactory FACTORY =
      JsonFactory.builder()
          .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(Integer.MAX_VALUE).build())
          .build();

  private Json() {}

  /** JSON の文字列を読み込む。 */
  public static Object parse(String text) {
    try (JsonParser parser = FACTORY.createParser(text)) {
      return readDocument(parser);
    } catch (IOException error) {
      throw new IllegalArgumentException("JSON を読み込めません: " + error.getMessage(), error);
    }
  }

  /** JSON のファイルを読み込む。 */
  public static Object read(Path file) {
    try (InputStream input = Files.newInputStream(file);
        JsonParser parser = FACTORY.createParser(input)) {
      return readDocument(parser);
    } catch (IOException error) {
      throw new UncheckedIOException("JSON を読み込めません: " + file, error);
    }
  }

  /** JSON のオブジェクトとして読み込む。 */
  public static JsonObject parseObject(String text) {
    return JsonObject.of(parse(text));
  }

  /**
   * jar に同梱した JSON（スキーマ・GS1 の AI の表・書体の字形の表）を読み込む。
   *
   * @param owner 同梱のファイルと同じパッケージのクラス（resource はそのパッケージからの相対パス）
   * @throws IllegalStateException 同梱のファイルがないとき（作り方の誤りなので、検証の問題ではなく例外にする）
   */
  public static Object readResource(Class<?> owner, String resource) {
    try (InputStream input = owner.getResourceAsStream(resource)) {
      if (input == null) {
        throw new IllegalStateException(
            "同梱のファイル " + owner.getPackageName().replace('.', '/') + "/" + resource + " がありません");
      }
      return parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /**
   * 1つの値を読み、後ろに空白でないものが残っていれば誤りにする（ブラウザの JSON.parse と同じ）。
   * 先頭の値だけを読むと、つなげた印字データの後ろの件を黙って捨てて、足りない PDF を作ってしまう。
   */
  private static Object readDocument(JsonParser parser) throws IOException {
    if (parser.nextToken() == null) {
      throw new JsonParseException(parser, "JSON の値がありません");
    }
    Object value = readValue(parser);
    if (parser.nextToken() != null) {
      throw new JsonParseException(parser, "JSON の値の後ろに、別の値が続いています");
    }
    return value;
  }

  /** 今の字句から始まる値を1つ読む。開いているオブジェクトと配列は、再帰の代わりに積んでおく。 */
  private static Object readValue(JsonParser parser) throws IOException {
    Deque<Object> open = new ArrayDeque<>();
    Builder builder = new Builder();
    JsonToken token = parser.currentToken();
    while (true) {
      switch (token) {
        case START_OBJECT -> open.push(builder.add(new LinkedHashMap<String, Object>(), open));
        case START_ARRAY -> open.push(builder.add(new ArrayList<Object>(), open));
        case END_OBJECT, END_ARRAY -> open.pop();
        case FIELD_NAME -> builder.name = parser.currentName();
        case VALUE_STRING -> builder.add(parser.getText(), open);
        case VALUE_NUMBER_INT -> builder.add(parser.getNumberValue(), open);
        case VALUE_NUMBER_FLOAT -> builder.add(parser.getDoubleValue(), open);
        case VALUE_TRUE -> builder.add(Boolean.TRUE, open);
        case VALUE_FALSE -> builder.add(Boolean.FALSE, open);
        case VALUE_NULL -> builder.add(null, open);
        default -> throw new JsonParseException(parser, "JSON として読めない字句です: " + token);
      }
      if (open.isEmpty()) {
        return builder.root;
      }
      token = parser.nextToken();
      if (token == null) {
        throw new JsonParseException(parser, "JSON が途中で終わっています");
      }
    }
  }

  /** 読んだ値を、開いているオブジェクトか配列（なければ全体の値）に加える。 */
  private static final class Builder {

    private Object root;
    /** 直前に読んだオブジェクトの項目の名前。次に読む値がその項目の値になる。 */
    private String name;

    @SuppressWarnings("unchecked")
    <T> T add(T value, Deque<Object> open) {
      Object parent = open.peek();
      if (parent == null) {
        root = value;
      } else if (parent instanceof Map<?, ?> map) {
        // 同じ名前が2回あれば後の値にする（JSON.parse と同じ）。
        ((Map<String, Object>) map).put(name, value);
      } else {
        ((List<Object>) parent).add(value);
      }
      return value;
    }
  }
}
