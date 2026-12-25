package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.goals.HabitPeriod;
import io.github.aborgatin.familyapp.ideas.IdeaStatus;
import io.github.aborgatin.familyapp.lists.ListKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

  /** {@code create_illness}, {@code create_condition}: on a Child's card, with their name. */
  static String illnessCreated(boolean condition, String name, @Nullable String childName) {
    return "Создал %s «%s»".formatted(condition ? "наблюдение" : "болезнь", name)
        + onCard(childName);
  }

  /** {@code log_dose}. */
  static String dose(String medicineName, String amount, @Nullable String childName) {
    return "Записал приём «%s»: %s".formatted(medicineName, amount) + onCard(childName);
  }

  /** {@code log_temperature}: «Записал температуру 38,5 °C — Маша». */
  static String temperature(BigDecimal value, @Nullable String childName) {
    return "Записал температуру %s".formatted(temperatureText(value)) + onCard(childName);
  }

  /** {@code add_note}: the note's text in the Illness or Condition. */
  static String noteEvent(String text, String illnessName, @Nullable String childName) {
    return "Добавил заметку «%s» в «%s»".formatted(text, illnessName) + onCard(childName);
  }

  /** An uploaded Document outside an import: «Загрузил документ «Анализ крови» — Маша». */
  static String uploaded(String title, @Nullable String childName) {
    return "Загрузил документ «%s»".formatted(title) + onCard(childName);
  }

  /** {@code undo_import}: «Отмена импорта: удалено 45, оставлено 2». */
  static String undone(int deleted, int kept) {
    return "Отмена импорта: удалено %d, оставлено %d".formatted(deleted, kept);
  }

  /**
   * An Assistant import, by its records' counts: «Импорт: 1 наблюдение, 23 заметки». Kinds in a
   * fixed order: Illnesses, Conditions, doses, Temperatures, Note events, Documents (#180: «…, 23
   * документа»), Recipes (#254: «Импорт: 12 рецептов»).
   */
  static String imported(Map<String, Integer> counts) {
    List<String> parts = new ArrayList<>();
    IMPORT_NOUNS.forEach(
        (kind, forms) -> {
          Integer count = counts.get(kind);
          if (count != null && count > 0) {
            parts.add(count + " " + plural(count, forms[0], forms[1], forms[2]));
          }
        });
    return "Импорт: " + String.join(", ", parts);
  }

  /**
   * The name of an Illness a dose or Temperature starts, as the web app names it ({@code
   * medical.newIllnessName}): «Болезнь 2 декабря 2026», after the event's day.
   */
  static String newIllnessName(LocalDate day) {
    return "Болезнь %d %s %d"
        .formatted(day.getDayOfMonth(), MONTHS_OF[day.getMonthValue() - 1], day.getYear());
  }

  /** What an import's records are counted as, by their kind, in the order the summary has them. */
  private static final Map<String, String[]> IMPORT_NOUNS = new LinkedHashMap<>();

  static {
    IMPORT_NOUNS.put(MedicalRecordKind.ILLNESS.code(), forms("болезнь", "болезни", "болезней"));
    IMPORT_NOUNS.put(
        MedicalRecordKind.CONDITION.code(), forms("наблюдение", "наблюдения", "наблюдений"));
    IMPORT_NOUNS.put(MedicalRecordKind.MEDICINE_DOSE.code(), forms("приём", "приёма", "приёмов"));
    IMPORT_NOUNS.put(
        MedicalRecordKind.TEMPERATURE.code(), forms("температура", "температуры", "температур"));
    IMPORT_NOUNS.put(MedicalRecordKind.NOTE.code(), forms("заметка", "заметки", "заметок"));
    IMPORT_NOUNS.put(
        MedicalRecordKind.DOCUMENT.code(), forms("документ", "документа", "документов"));
    IMPORT_NOUNS.put(RecipeWrites.KIND, forms("рецепт", "рецепта", "рецептов"));
  }

  private static String[] forms(String one, String few, String many) {
    return new String[] {one, few, many};
  }

  /** «38,5 °C», as the app writes a Temperature. */
  static String temperatureText(BigDecimal value) {
    return value.toPlainString().replace('.', ',') + " °C";
  }

  /** « — Маша» after a write on a Child's card or Course; nothing on the Member's own. */
  private static String onCard(@Nullable String childName) {
    return childName == null ? "" : " — " + childName;
  }

  /** {@code check_in}: the Habit and the day, «Отметил «Бег» за 10 декабря». */
  static String checkedIn(String habitName, LocalDate day) {
    return "Отметил «%s» за %s".formatted(habitName, dayText(day));
  }

  /** «10 декабря». */
  private static String dayText(LocalDate day) {
    return "%d %s".formatted(day.getDayOfMonth(), MONTHS_OF[day.getMonthValue() - 1]);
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

  /** {@code create_goal}: «Создал цель «80 силовых» (2027) и её список задач». */
  static String goalCreated(String goalName, int year) {
    return "Создал цель «%s» (%d) и её список задач".formatted(goalName, year);
  }

  /** {@code update_goal}: «Изменил цель «Вес»». */
  static String goalChanged(String goalName) {
    return "Изменил цель «%s»".formatted(goalName);
  }

  /** {@code update_goal} to ACHIEVED: «Отметил цель «Марафон» достигнутой». */
  static String goalAchieved(String goalName) {
    return "Отметил цель «%s» достигнутой".formatted(goalName);
  }

  /** {@code create_habit}: «Создал привычку «Зал», 2 раза в неделю». */
  static String habitCreated(String habitName, HabitPeriod period, int times) {
    String per =
        switch (period) {
          case DAY -> "в день";
          case WEEK -> "в неделю";
          case MONTH -> "в месяц";
        };
    return "Создал привычку «%s», %d %s %s"
        .formatted(habitName, times, plural(times, "раз", "раза", "раз"), per);
  }

  /** {@code update_habit}: «Изменил привычку «Зал»». */
  static String habitChanged(String habitName) {
    return "Изменил привычку «%s»".formatted(habitName);
  }

  /** {@code update_habit} stopping or resuming it: «Остановил привычку «Anki»». */
  static String habitStopped(boolean stopped, String habitName) {
    return "%s привычку «%s»".formatted(stopped ? "Остановил" : "Возобновил", habitName);
  }

  /** {@code add_idea}: «Добавил идею «Подарки»». */
  static String ideaAdded(String title) {
    return "Добавил идею «%s»".formatted(title);
  }

  /**
   * {@code comment_idea}: «Написал в идею «Подарки»», a Question to the author «Спросил автора идеи
   * «Подарки»».
   */
  static String ideaCommented(String title, boolean asksAuthor) {
    return (asksAuthor ? "Спросил автора идеи «%s»" : "Написал в идею «%s»").formatted(title);
  }

  /**
   * {@code set_idea_status}: what it set of the Idea, its status ({@code null}: unchanged) and its
   * issue link: «Перевёл идею «Подарки» в «Обсуждаем»», «Отказался от идеи «Подарки»», «Добавил
   * ссылку на issue к идее «Подарки»», or the status then «, добавил ссылку на issue».
   */
  static String ideaStatusSet(String title, @Nullable IdeaStatus status, boolean linked) {
    if (status == null) {
      return "Добавил ссылку на issue к идее «%s»".formatted(title);
    }
    String moved =
        status == IdeaStatus.DECLINED
            ? "Отказался от идеи «%s»".formatted(title)
            : "Перевёл идею «%s» в «%s»".formatted(title, statusName(status));
    return linked ? moved + ", добавил ссылку на issue" : moved;
  }

  /** {@code create_folder}: «Создал папку «Кино»». */
  static String folderCreated(String folderName) {
    return "Создал папку «%s»".formatted(folderName);
  }

  /**
   * {@code add_links}: one Link by its name, several by their count: «Добавил 12 ссылок в «Кино», 2
   * пропустил».
   */
  static String linksAdded(String firstName, int count, int skipped, String folderName) {
    String what =
        count == 1
            ? "ссылку «%s»".formatted(firstName)
            : count + " " + plural(count, "ссылку", "ссылки", "ссылок");
    String summary = "Добавил %s в «%s»".formatted(what, folderName);
    return skipped == 0 ? summary : summary + ", %d пропустил".formatted(skipped);
  }

  /**
   * {@code update_link}: «Изменил ссылку «Дюна»», moved to {@code movedTo} ({@code null}: not
   * moved) «Перенёс ссылку «Дюна» в «Кино»», or both «Изменил ссылку «Дюна» и перенёс в «Кино»».
   */
  static String linkUpdated(String linkName, @Nullable String movedTo, boolean alsoChanged) {
    if (movedTo == null) {
      return "Изменил ссылку «%s»".formatted(linkName);
    }
    return (alsoChanged ? "Изменил ссылку «%s» и перенёс в «%s»" : "Перенёс ссылку «%s» в «%s»")
        .formatted(linkName, movedTo);
  }

  /** {@code create_recipe}: «Добавил рецепт «Борщ»». */
  static String recipeCreated(String name) {
    return "Добавил рецепт «%s»".formatted(name);
  }

  /** {@code update_recipe}: «Изменил рецепт «Борщ»». */
  static String recipeChanged(String name) {
    return "Изменил рецепт «%s»".formatted(name);
  }

  /** {@code update_recipe} only moving it between the tabs. */
  static String recipeMoved(String name, boolean favourite) {
    return (favourite ? "Перенёс рецепт «%s» в «Избранные»" : "Вернул рецепт «%s» в «Сохранённые»")
        .formatted(name);
  }

  /**
   * {@code add_recipe_to_shopping}: «Добавил 5 товаров рецепта «Борщ» в «Супермаркет», 1
   * пропустил», or that they were all there already.
   */
  static String recipeToShopping(String recipeName, int added, int skipped, String listName) {
    if (added == 0) {
      return "Отметил, что товары в «%s» нужны и для рецепта «%s»".formatted(listName, recipeName);
    }
    String summary =
        "Добавил %d %s рецепта «%s» в «%s»"
            .formatted(added, noun(ListKind.SHOPPING, added), recipeName, listName);
    return skipped == 0 ? summary : summary + ", %d пропустил".formatted(skipped);
  }

  /** A Recipe's cover uploaded outside an import: «Загрузил фото рецепта «Борщ»». */
  static String coverUploaded(String recipeName) {
    return "Загрузил фото рецепта «%s»".formatted(recipeName);
  }

  /** {@code record_payment}: «Записал оплату «Плавание»: 8 уроков — Маша». */
  static String paymentRecorded(String courseName, int lessons, @Nullable String childName) {
    return "Записал оплату «%s»: %d %s%s"
        .formatted(
            courseName, lessons, plural(lessons, "урок", "урока", "уроков"), onCard(childName));
  }

  /**
   * {@code change_lesson} cancelling it: «Отменил урок «Плавание» 29 декабря — Маша», with the paid
   * one used up all the same «…29 декабря, списав его — Маша».
   */
  static String lessonCancelled(
      String courseName, LocalDate day, boolean stillCounts, @Nullable String childName) {
    return "Отменил урок «%s» %s%s%s"
        .formatted(courseName, dayText(day), stillCounts ? ", списав его" : "", onCard(childName));
  }

  /** {@code change_lesson} moving it: «Перенёс урок «Плавание» с 25 декабря на 29 декабря». */
  static String lessonMoved(
      String courseName, LocalDate from, LocalDate to, @Nullable String childName) {
    return "Перенёс урок «%s» с %s на %s%s"
        .formatted(courseName, dayText(from), dayText(to), onCard(childName));
  }

  /** {@code change_lesson} undoing a cancellation or a move: «Вернул урок «Плавание» 1 января». */
  static String lessonRestored(String courseName, LocalDate day, @Nullable String childName) {
    return "Вернул урок «%s» %s%s".formatted(courseName, dayText(day), onCard(childName));
  }

  /** {@code add_lesson}: «Добавил урок «Плавание» 30 декабря — Маша». */
  static String lessonAdded(String courseName, LocalDate day, @Nullable String childName) {
    return "Добавил урок «%s» %s%s".formatted(courseName, dayText(day), onCard(childName));
  }

  /** The Idea status as the app names it. */
  private static String statusName(IdeaStatus status) {
    return switch (status) {
      case NEW -> "Новая";
      case DISCUSSING -> "Обсуждаем";
      case IN_PROGRESS -> "В работе";
      case DONE -> "Готово";
      case DECLINED -> "Не будем";
    };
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
