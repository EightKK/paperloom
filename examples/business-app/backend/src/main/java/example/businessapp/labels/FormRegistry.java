package example.businessapp.labels;

import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * ラベルの帳票定義の置き場。フォルダの *.json をすべて読み、帳票の id と版で引けるようにする。
 * ファイルを足すだけで新しいラベルを使えるようになる（読み直しは {@link LabelIssuer#replaceSetup}）。
 */
public final class FormRegistry {

  /** 読み込んだ帳票定義。 */
  public record Entry(String id, int version, Path file, FormDefinition definition) {}

  private final Map<String, TreeMap<Integer, Entry>> forms;
  private final List<String> loadProblems;

  private FormRegistry(Map<String, TreeMap<Integer, Entry>> forms, List<String> loadProblems) {
    this.forms = forms;
    this.loadProblems = List.copyOf(loadProblems);
  }

  /** フォルダの帳票定義をすべて読む。読めないファイルは loadProblems に入れ、ほかのファイルは使う。 */
  public static FormRegistry scan(Path directory) {
    Map<String, TreeMap<Integer, Entry>> forms = new TreeMap<>();
    List<String> problems = new ArrayList<>();
    try (Stream<Path> files = Files.list(directory)) {
      for (Path file : files.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
        try {
          FormDefinition definition = DefinitionLoader.load(file);
          Entry entry = new Entry(definition.id(), definition.version(), file, definition);
          Entry previous = forms.computeIfAbsent(entry.id(), id -> new TreeMap<>()).put(entry.version(), entry);
          if (previous != null) {
            problems.add(file.getFileName() + ": 帳票「" + entry.id() + "」の第" + entry.version() + "版が、"
                + previous.file().getFileName() + " と重なっています");
          }
        } catch (RuntimeException error) {
          problems.add(file.getFileName() + ": 読み込めません（" + error.getMessage() + "）");
        }
      }
    } catch (IOException error) {
      throw new UncheckedIOException("帳票定義のフォルダを読めません: " + directory, error);
    }
    return new FormRegistry(forms, problems);
  }

  /** 帳票定義。version が null なら最も新しい版。 */
  public Optional<Entry> find(String id, Integer version) {
    TreeMap<Integer, Entry> versions = forms.get(id);
    if (versions == null || versions.isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(version == null ? versions.lastEntry().getValue() : versions.get(version));
  }

  public Collection<Entry> entries() {
    return forms.values().stream().flatMap(versions -> versions.values().stream()).toList();
  }

  public List<String> loadProblems() {
    return loadProblems;
  }
}
