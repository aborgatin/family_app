package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.lists.ListKind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The Russian sentences of the Assistant actions log (spec #167 "UI and Copy": «Добавил 12 товаров
 * в «Mercadona», 2 пропустил»). The verb is always masculine, whichever Assistant it is; the web
 * app shows the sentence as it is, after the Assistant's name.
 */
final class Summaries {

  /** The months, as named alone: «декабрь». */
  private static final String[] MONTHS = {
    "январь",
    "февраль",
    "март",
    "апрель",
    "май",
    "июнь",
    "июль",
    "август",
    "сентябрь",
    "октябрь",
    "ноябрь",
    "декабрь"
  };

  /** The months after a day or «итоги»: «10 декабря». */
  private static final String[] MONTHS_OF = {
    "января",
    "февраля",
    "марта",
    "апреля",
    "мая",
    "июня",
    "июля",
    "августа",
    "сентября",
    "октября",
    "ноября",
    "декабря"
  };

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

  /** {@code check_in}: the Habit and the day, «Отметил «Бег» за 10 декабря». */
  static String checkedIn(String habitName, LocalDate day) {
    return "Отметил «%s» за %d %s"
        .formatted(habitName, day.getDayOfMonth(), MONTHS_OF[day.getMonthValue() - 1]);
  }

  /** {@code rate_month}: the month and each rating, «Оценил декабрь: Спорт 8, Деньги 5». */
  static String rated(YearMonth month, List<String> ratings) {
    return "Оценил %s: %s".formatted(MONTHS[month.getMonthValue() - 1], String.join(", ", ratings));
  }

  /** {@code set_goal_value}: the Goal and its value, with its unit, «Записал «Марафон»: 42 км». */
  static String goalValue(String goalName, String value) {
    return "Записал «%s»: %s".formatted(goalName, value);
  }

  /** {@code save_review_answers}: «Записал итоги декабря». */
  static String reviewAnswers(YearMonth month) {
    return "Записал итоги %s".formatted(MONTHS_OF[month.getMonthValue() - 1]);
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
