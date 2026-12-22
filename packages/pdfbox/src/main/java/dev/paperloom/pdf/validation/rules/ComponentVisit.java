package dev.paperloom.pdf.validation.rules;

import dev.paperloom.pdf.json.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 部品1つと、その置き場所。置き場所は page（single・fixedRows・labelSheet の body）・box・stack・row。
 * core の definition/walk-components.ts と同じたどり方（親から子の順）。
 *
 * @param parent 親の部品。body のときは null
 */
public record ComponentVisit(JsonObject component, String path, String placement, JsonObject parent) {

  static final String BODY_PATH = "/body";

  public String type() {
    return component.string("type");
  }

  /** body から順に、すべての部品を親から子の順でたどる。 */
  public static List<ComponentVisit> walk(JsonObject definition) {
    List<ComponentVisit> visits = new ArrayList<>();
    String placement = "flow".equals(definition.object("pagination").string("mode")) ? "stack" : "page";
    collect(definition.object("body"), BODY_PATH, placement, null, visits);
    return visits;
  }

  private static void collect(
      JsonObject component, String path, String placement, JsonObject parent, List<ComponentVisit> visits) {
    visits.add(new ComponentVisit(component, path, placement, parent));
    String type = component.string("type");
    if (!type.equals("box") && !type.equals("stack") && !type.equals("row")) {
      return;
    }
    List<JsonObject> children = component.objects("children");
    for (int index = 0; index < children.size(); index++) {
      collect(children.get(index), path + "/children/" + index, type, component, visits);
    }
  }
}
