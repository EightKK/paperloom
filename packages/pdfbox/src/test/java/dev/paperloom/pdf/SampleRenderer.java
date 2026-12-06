package dev.paperloom.pdf;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontLibrary;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 帳票の一覧（catalog.json）にある帳票の、すべての版と試し刷りのデータを PDF にする。
 * 一覧の形は Paperloom の帳票の一覧（forms・versions・datasets）。
 *
 * <pre>
 * java -cp （クラスパス） dev.paperloom.pdf.SampleRenderer フォントのフォルダ 帳票のフォルダ 出力のフォルダ [代わりのフォント.ttf]
 * </pre>
 *
 * 出力のファイル名は「帳票の id-v版-データの id.pdf」。
 */
public final class SampleRenderer {

  private SampleRenderer() {}

  public static void main(String[] arguments) throws Exception {
    Path fonts = Path.of(arguments[0]);
    Path forms = Path.of(arguments[1]);
    Path output = Path.of(arguments[2]);
    Files.createDirectories(output);
    FontLibrary library = FontLibrary.fromDirectory(fonts);
    if (arguments.length > 3) {
      library = library.withFallback(Path.of(arguments[3]));
    }
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(library).assetDirectory(forms).build();
    JsonObject catalog = JsonObject.of(Json.read(forms.resolve("catalog.json")));
    for (JsonObject form : catalog.objects("forms")) {
      for (JsonObject version : form.objects("versions")) {
        for (JsonObject dataset : form.objects("datasets")) {
          String name = form.string("id") + "-v" + version.integer("version", 1) + "-" + dataset.string("id");
          long started = System.nanoTime();
          byte[] pdf =
              renderer.render(
                  DefinitionLoader.load(forms.resolve(version.string("file"))),
                  FormData.listFromFile(forms.resolve(dataset.string("file"))));
          Files.write(output.resolve(name + ".pdf"), pdf);
          long millis = (System.nanoTime() - started) / 1_000_000;
          System.out.printf("%-48s %6d ms %8d バイト  %s%n", name, millis, pdf.length, form.string("title"));
        }
      }
    }
  }
}
