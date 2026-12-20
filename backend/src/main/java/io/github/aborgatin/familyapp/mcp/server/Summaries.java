package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.lists.ListKind;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The Russian sentences of the Assistant actions log (spec #167 "UI and Copy": «Добавил 12 товаров
 * в «Mercadona», 2 пропустил»). The verb is always masculine, whichever Assistant it is; the web
 * app shows the sentence as it is, after the Assistant's name.
 */
final class Summaries {

  private Summaries() {}

  /** {@code create_list}. */
  static String created(String listName) {
    return "Создал список «%s»".formatted(listName);
  }

  /** {@code add_items}: one Item by its name, several by their count; skipped ones counted. */
  static String added(ListKind kind, List<String> names, int skipped, String listName) {
    String what =
        names.size() == 1
            ? "«%s»".formatted(names.get(0))
            : names.size() + " " + noun(kind, names.size());
    String summary = "Добавил %s в «%s»".formatted(what, listName);
    return skipped == 0 ? summary : summary + ", %d пропустил".formatted(skipped);
  }

  /** {@code update_item}: marked Done, open again, or changed otherwise. */
  static String updated(@Nullable Boolean done, String itemName, String listName) {
    String verb =
        Boolean.TRUE.equals(done)
            ? "Отметил"
            : Boolean.FALSE.equals(done) ? "Снял отметку с" : "Изменил";
    return "%s «%s» в «%s»".formatted(verb, itemName, listName);
  }

  /** {@code set_child_field}: the field and the new value, or that it was cleared. */
  static String childField(String fieldName, String value, String childName) {
    return value.isEmpty()
        ? "Очистил «%s»: %s".formatted(fieldName, childName)
        : "Записал «%s»: %s — %s".formatted(fieldName, value, childName);
  }

  /** What a List of this kind holds, in the accusative after a count: 1 товар, 2 задачи… */
  private static String noun(ListKind kind, int count) {
    return switch (kind) {
      case SHOPPING -> plural(count, "товар", "товара", "товаров");
      case TODO -> plural(count, "задачу", "задачи", "задач");
      case WISH -> plural(count, "желание", "желания", "желаний");
    };
  }

  /** The Russian plural form for {@code count}: one (1, 21…), few (2–4, 22–24…), many. */
  static String plural(int count, String one, String few, String many) {
    int lastTwo = count % 100;
    int last = count % 10;
    if (lastTwo >= 11 && lastTwo <= 14) {
      return many;
    }
    if (last == 1) {
      return one;
    }
    return last >= 2 && last <= 4 ? few : many;
  }
}
