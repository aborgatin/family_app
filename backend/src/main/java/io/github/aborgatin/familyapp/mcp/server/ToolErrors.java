package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;

/**
 * A tool error as the Assistant reads it (spec #167 "Tools"): the app's error code and params, and
 * a short Russian message the Assistant can pass on to the Member. A tool that can answer a new
 * code adds its message to {@link #MESSAGES}; a code without one gets {@link #OTHER}.
 */
final class ToolErrors {

  /** A Medical tool called without its scope (spec #167 "Tools"). */
  static final String MEDICAL_SCOPE_REQUIRED = "medical.scope_required";

  /** Over the Member's tool calls a minute (spec #167 "Limits"); the app's status would be 429. */
  static final String RATE_LIMITED = "mcp.rate_limited";

  /** {@code update_item} of an Item that is not there (spec #167 "Tools" Write). */
  static final String ITEM_NOT_FOUND = "item.not_found";

  /** A List that is not there, or that the Member doesn't see: the app's own code. */
  static final String LIST_NOT_FOUND = "list.not_found";

  /** A Document's PDF that PDFBox can't open: broken, or locked with a password. */
  static final String DOCUMENT_UNREADABLE = "document.unreadable";

  /**
   * {@code log_dose} naming no Medicine, or several, of the Family's list (ticket #179): {@code
   * params.medicines} lists them all with their ids.
   */
  static final String MEDICINE_NOT_FOUND = "medical.medicine_not_found";

  /** {@code undo_import} of an import whose records are all older than 7 days (ticket #180). */
  static final String IMPORT_EXPIRED = "medical.import_expired";

  /** A dose or Temperature for a Condition, which takes Note events only ({@code medical}). */
  static final String CONDITION_TAKES_NOTES_ONLY = "illness.condition_takes_notes_only";

  private static final Map<String, String> MESSAGES =
      Map.ofEntries(
          Map.entry(
              MEDICINE_NOT_FOUND,
              "Такого лекарства нет в списке «Лекарства» или подходит несколько. Выберите одно из"
                  + " params.medicines и передайте его medicineId; новое лекарство добавляют в"
                  + " Настройках приложения."),
          Map.entry(
              CONDITION_TAKES_NOTES_ONLY,
              "В наблюдение можно добавлять только заметки. Приём и температуру записывайте в"
                  + " болезнь."),
          Map.entry(
              "medical.not_found",
              "Такой медкарты или записи нет, или она вам не видна: медкарта другого Взрослого"
                  + " недоступна. person — \"me\" или id ребёнка из get_family."),
          Map.entry(
              "document.file_missing",
              "Файл документа недоступен в хранилище. Его можно загрузить заново в приложении."),
          Map.entry(
              "document.too_large", "Файл больше 20 МБ: такой документ приложение не примет."),
          Map.entry(
              "document.unsupported_type",
              "Загрузить можно только PDF, JPEG или PNG. Другой формат сначала сохраните как PDF."),
          Map.entry(
              IMPORT_EXPIRED,
              "Прошло больше 7 дней: этот импорт уже не отменить. Записи можно удалить в"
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
              GoalWrites.GOAL_NOT_NUMBER,
              "У этой цели нет числа: её прогресс считается иначе. Число можно записать только цели"
                  + " с прогрессом «Число»."),
          Map.entry(
              GoalWrites.MONTH_OUT_OF_RANGE,
              "Можно записать только текущий месяц или только что закончившийся."),
          Map.entry(
              GoalWrites.DAY_OUT_OF_RANGE,
              "Отметить привычку можно только за прошедший день или сегодня."));

  private static final String OTHER = "Не получилось. Попробуйте ещё раз или откройте приложение.";

  private ToolErrors() {}

  static McpSchema.CallToolResult result(String code, @Nullable Map<String, ?> params) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", code);
    body.put("params", Optional.ofNullable(params).orElse(Map.of()));
    body.put("message", MESSAGES.getOrDefault(code, OTHER));
    return McpSchema.CallToolResult.builder()
        .content(List.of(JsonText.of(body)))
        .isError(true)
        .build();
  }
}
