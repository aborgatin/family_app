package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.LinkedHashMap;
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

  private static final Map<String, String> MESSAGES =
      Map.of(
          MEDICAL_SCOPE_REQUIRED,
          "Доступ к медкартам не выдан. Попросите Взрослого отключить ассистента в Настройках и"
              + " подключить снова, включив «Медкарты»",
          RATE_LIMITED,
          "Слишком много запросов к приложению. Подождите минуту и попробуйте снова.",
          GoalsOverview.DISABLED,
          "«Цели и сферы» выключены. Их можно включить в Настройках приложения.");

  private static final String OTHER = "Не получилось. Попробуйте ещё раз или откройте приложение.";

  private static final ObjectMapper json = new ObjectMapper();

  private ToolErrors() {}

  static McpSchema.CallToolResult result(String code, @Nullable Map<String, ?> params) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", code);
    body.put("params", Optional.ofNullable(params).orElse(Map.of()));
    body.put("message", MESSAGES.getOrDefault(code, OTHER));
    try {
      return McpSchema.CallToolResult.builder()
          .addTextContent(json.writeValueAsString(body))
          .isError(true)
          .build();
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
