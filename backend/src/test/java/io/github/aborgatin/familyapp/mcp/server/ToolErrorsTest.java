package io.github.aborgatin.familyapp.mcp.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What a tool error tells the Assistant (spec #167 "Tools"): the app's error code and params plus a
 * short Russian message it can pass on to the Member. No tool of ticket #171 can fail yet, so this
 * reads the error result itself; later tickets test their codes through the MCP client.
 */
class ToolErrorsTest {

  private final ToolErrors errors =
      new ToolErrors(new JsonText(new ObjectMapper()), new ObjectMapper());

  @Test
  void anErrorCarriesTheCodeTheParamsAndARussianMessage() {
    McpSchema.CallToolResult result =
        errors.result("medical.scope_required", Map.of("scope", "medical"));

    assertThat(result.isError()).isTrue();
    String body = ((McpSchema.TextContent) result.content().get(0)).text();
    assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("medical.scope_required");
    assertThat(JsonPath.<String>read(body, "$.params.scope")).isEqualTo("medical");
    assertThat(JsonPath.<String>read(body, "$.message"))
        .isEqualTo(
            "Доступ к медкартам не выдан. Попросите Взрослого отключить ассистента в Настройках"
                + " и подключить снова, включив «Медкарты»");
  }

  @Test
  void aCodeWithoutAToolMessageGetsTheWebAppsMessage() {
    McpSchema.CallToolResult result = errors.result("list.owner_only", null);

    String body = ((McpSchema.TextContent) result.content().get(0)).text();
    assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("list.owner_only");
    assertThat(JsonPath.<Map<String, Object>>read(body, "$.params")).isEmpty();
    assertThat(JsonPath.<String>read(body, "$.message"))
        .isEqualTo("Не удалось сохранить: это может сделать только владелец списка");
  }

  @Test
  void aCodeTheWebAppDoesNotKnowGetsTheGenericMessage() {
    String body =
        ((McpSchema.TextContent) errors.result("sync.table_unknown", null).content().get(0)).text();

    assertThat(JsonPath.<String>read(body, "$.message"))
        .isEqualTo("Не получилось. Попробуйте ещё раз или откройте приложение.");
  }
}
