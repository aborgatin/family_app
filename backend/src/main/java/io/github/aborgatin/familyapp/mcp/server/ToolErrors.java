package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * A tool error as the Assistant reads it (spec #167 "Tools"): the app's error code and params, and
 * a short Russian message the Assistant can pass on to the Member. Every error code the mcp module
 * sends is declared here, its one registry ({@code scripts/check-error-codes.sh} rejects a bare
 * code string elsewhere in the module). The message is the tool's own for a code where the
 * Assistant needs more than the app says ({@link #MESSAGES}: which tool gives the right id, what to
 * ask the Member), else the web app's ({@link WebErrorMessages}), else {@link #OTHER}.
 */
@Component
public final class ToolErrors {

  /** The consent page's Assistant for a {@code client_id} no Assistant registered. */
  public static final String ASSISTANT_CLIENT_NOT_FOUND = "assistant_client.not_found";

  /** A Medical tool called without its scope (spec #167 "Tools"). */
  static final String MEDICAL_SCOPE_REQUIRED = "medical.scope_required";

  /** Over the Member's tool calls a minute (spec #167 "Limits"); the app's status would be 429. */
  static final String RATE_LIMITED = "mcp.rate_limited";

  /** A request the tool's arguments fail ({@code params.errors}): the app's own code. */
  static final String VALIDATION_FAILED = "validation.failed";

  /** {@code update_item} of an Item that is not there (spec #167 "Tools" Write). */
  static final String ITEM_NOT_FOUND = "item.not_found";

  /** A List that is not there, or that the Member doesn't see: the app's own code. */
  static final String LIST_NOT_FOUND = "list.not_found";

  /** {@code create_list} for a Child who is not there: the app's own code. */
  static final String LIST_CHILD_NOT_FOUND = "list.child_not_found";

  /** {@code set_child_field} of a Child field that is not there: the app's own code. */
  static final String CHILD_FIELD_NOT_FOUND = "child_field.not_found";

  /** {@code set_goal_value} of a Goal whose Progress kind is not Number. */
  static final String GOAL_NOT_NUMBER = "goal.not_number";

  /** A Check-in of a day the app doesn't take: the {@code check_in} table's own code. */
  static final String DAY_OUT_OF_RANGE = "check_in.day_out_of_range";

  /** A Medical card or record the Member doesn't see: the app's own code. */
  static final String MEDICAL_NOT_FOUND = "medical.not_found";

  /**
   * {@code log_dose} naming no Medicine, or several, of the Family's list (ticket #179): {@code
   * params.medicines} lists them all with their ids.
   */
  static final String MEDICINE_NOT_FOUND = "medical.medicine_not_found";

  /**
   * {@code undo_import} of an import the Member doesn't have through this Assistant (tickets #180,
   * #254). It may have been of anything, so the message names no Medical cards.
   */
  static final String IMPORT_NOT_FOUND = "assistant_import.not_found";

  /** {@code undo_import} of an import whose records are all older than 7 days (ticket #180). */
  static final String IMPORT_EXPIRED = "assistant_import.expired";

  /** A Document's PDF that PDFBox can't open: broken, or locked with a password. */
  static final String DOCUMENT_UNREADABLE = "document.unreadable";

  /** An upload of a type an Assistant may not upload: the app's own code. */
  static final String DOCUMENT_UNSUPPORTED_TYPE = "document.unsupported_type";

  /** An upload over the app's 20 MB: the app's own code. */
  static final String DOCUMENT_TOO_LARGE = "document.too_large";

  /** An Idea that is not there, or deleted (ticket #197). */
  static final String IDEA_NOT_FOUND = "idea.not_found";

  /** {@code comment_idea} asking the author on the Member's own Idea: the app's own code. */
  static final String IDEA_QUESTION_FROM_AUTHOR = "idea.question_from_author";

  /** A Folder that is not there, or that the Member doesn't see: the app's own code. */
  static final String FOLDER_NOT_FOUND = "folder.not_found";

  /** A Link that is not there, or in a Folder the Member doesn't see (ticket #265). */
  static final String LINK_NOT_FOUND = "link.not_found";

  /** An address that is not http or https ({@code params.address}): the app's own code. */
  static final String LINK_ADDRESS_INVALID = "link.address_invalid";

  /** A Recipe that is not there, or deleted (ticket #254): the app's own code. */
  static final String RECIPE_NOT_FOUND = "recipe.not_found";

  /** A cover of a type that is no JPEG or PNG: the app's own code. */
  static final String COVER_UNSUPPORTED_TYPE = "recipe.cover_unsupported_type";

  /** A cover over the app's 20 MB: the app's own code. */
  static final String COVER_TOO_LARGE = "recipe.cover_too_large";

  /** A Course that is not there, or the other Member's own (ticket #340): the app's own code. */
  static final String COURSE_NOT_FOUND = "lessons.not_found";

  /** {@code change_lesson} of a Lesson the Course doesn't have ({@code params.lessonId}). */
  static final String LESSON_NOT_FOUND = "lessons.lesson_not_found";

  /** {@code add_lesson} to a finished Course ({@code params.courseId}). */
  static final String COURSE_FINISHED = "lessons.course_finished";

  /** A used, expired or unknown upload URL ({@code 410}): the PUT's answer, not a tool's. */
  static final String UPLOAD_GONE = "assistant_upload.gone";

  private static final Map<String, String> MESSAGES =
      Map.ofEntries(
          Map.entry(
              MEDICINE_NOT_FOUND,
              "Такого лекарства нет в списке «Лекарства» или подходит несколько. Выберите одно из"
                  + " params.medicines и передайте его medicineId; новое лекарство добавляют в"
                  + " Настройках приложения."),
          Map.entry(
              MEDICAL_NOT_FOUND,
              "Такой медкарты или записи нет, или она вам не видна: медкарта другого Взрослого"
                  + " недоступна. person — \"me\" или id ребёнка из get_family."),
          Map.entry(
              DOCUMENT_UNSUPPORTED_TYPE,
              "Загрузить можно только PDF, JPEG или PNG. Другой формат сначала сохраните как PDF."),
          Map.entry(
              IMPORT_NOT_FOUND,
              "Такого импорта нет: отменить можно только импорт этого же Взрослого, сделанный"
                  + " через этого же ассистента. Проверьте importId."),
          Map.entry(
              IMPORT_EXPIRED,
              "Прошло больше 7 дней: этот импорт уже не отменить. Добавленное можно удалить в"
                  + " приложении."),
          Map.entry(
              DOCUMENT_UNREADABLE,
              "PDF не открывается: он повреждён или защищён паролем. Откройте его в приложении."),
          Map.entry(
              ITEM_NOT_FOUND,
              "Такой задачи или товара нет: возможно, его удалили. Найдите его через search_items."),
          Map.entry(
              LIST_NOT_FOUND, "Такого списка нет или он вам не виден. Возьмите id из list_lists."),
          Map.entry(
              MEDICAL_SCOPE_REQUIRED,
              "Доступ к медкартам не выдан. Попросите Взрослого отключить ассистента в Настройках и"
                  + " подключить снова, включив «Медкарты»"),
          Map.entry(
              RATE_LIMITED,
              "Слишком много запросов к приложению. Подождите минуту и попробуйте снова."),
          Map.entry(
              GoalsOverview.DISABLED,
              "«Цели и сферы» выключены. Их можно включить в Настройках приложения."),
          Map.entry(
              GOAL_NOT_NUMBER,
              "У этой цели нет числа: её прогресс считается иначе. Число можно записать только цели"
                  + " с прогрессом «Число»."),
          Map.entry(
              IDEA_NOT_FOUND, "Такой идеи нет: возможно, её удалили. Возьмите id из list_ideas."),
          Map.entry(
              FOLDER_NOT_FOUND,
              "Такой папки нет или она вам не видна. Возьмите id из list_folders."),
          Map.entry(
              LINK_NOT_FOUND,
              "Такой ссылки нет или она вам не видна. Найдите её через search_links."),
          Map.entry(
              LINK_ADDRESS_INVALID,
              "Адрес из params.address не подходит: нужен адрес сайта, который начинается с"
                  + " http:// или https://. Ничего не сохранено."),
          Map.entry(
              RECIPE_NOT_FOUND,
              "Такого рецепта нет: возможно, его удалили. Возьмите id из list_recipes."),
          Map.entry(
              COURSE_NOT_FOUND,
              "Такого занятия нет или оно вам не видно. Возьмите id из list_courses."),
          Map.entry(
              LESSON_NOT_FOUND,
              "Такого урока у занятия нет. Возьмите id урока из nextLessons или history в"
                  + " get_course: изменить можно ближайшие уроки и прошедшие."),
          Map.entry(
              COURSE_FINISHED,
              "Занятие завершено: урок в него не добавить. Возобновить занятие можно в"
                  + " приложении."),
          Map.entry(
              IDEA_QUESTION_FROM_AUTHOR,
              "Это ваша идея: вопрос к автору задать себе нельзя. Напишите обычный комментарий,"
                  + " без ask_author."),
          Map.entry(DAY_OUT_OF_RANGE, "Отметить привычку можно не позже завтрашнего дня."));

  /** For a code the web app has no message for, or only its generic one. */
  private static final String OTHER = "Не получилось. Попробуйте ещё раз или откройте приложение.";

  private final JsonText text;
  private final WebErrorMessages web;

  ToolErrors(JsonText text, ObjectMapper json) {
    this.text = text;
    this.web = WebErrorMessages.fromClasspath(json);
  }

  McpSchema.CallToolResult result(String code, @Nullable Map<String, ?> params) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", code);
    Map<String, ?> given = Optional.<Map<String, ?>>ofNullable(params).orElse(Map.of());
    body.put("params", given);
    body.put(
        "message",
        Optional.ofNullable(MESSAGES.get(code)).or(() -> web.message(code, given)).orElse(OTHER));
    return McpSchema.CallToolResult.builder().content(List.of(text.of(body))).isError(true).build();
  }
}
