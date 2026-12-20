package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Members;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.WebMvcStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * The MCP server's tools (spec #167 "Tools") and its scoped transport. Spring AI builds the
 * stateless server from these beans and the properties under {@code spring.ai.mcp.server} (the
 * name, the server instructions). Results are JSON text; errors are {@link ToolErrors}.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class Tools {

  private static final ObjectMapper json = new ObjectMapper();
  private static final McpSchema.JsonSchema NO_ARGUMENTS =
      new McpSchema.JsonSchema("object", Map.of(), List.of(), false, null, null);

  private static final Map<String, Object> KIND =
      Map.of(
          "type",
          "string",
          "enum",
          List.of("shopping", "todo", "wish"),
          "description",
          "Only lists of this kind.");

  /** Wraps the transport Spring AI made for {@code /mcp}; the server is built on this one. */
  @Bean
  @Primary
  McpStatelessServerTransport scopedMcpTransport(
      WebMvcStatelessServerTransport transport, ToolCallLimits limits, Members members) {
    return new ScopedTransport(transport, limits, members);
  }

  @Bean
  List<SyncToolSpecification> familyTools(Whoami whoami, FamilyRead family, ListReads lists) {
    return List.of(
        tool(
            McpSchema.Tool.builder()
                .name("whoami")
                .title("Who am I")
                .description(
                    "The signed-in Member (whom you act as), today's date in the app (YYYY-MM-DD),"
                        + " the family's Members and Children by name, whether «Цели и сферы»"
                        + " (Goals) is on, and the Medical permissions of this connection. Call it"
                        + " first.")
                .inputSchema(NO_ARGUMENTS)
                .annotations(
                    new McpSchema.ToolAnnotations("Who am I", true, false, true, false, null))
                .build(),
            arguments -> whoami.answer()),
        tool(
            read(
                "get_family",
                "Family",
                "The family: adults (the Members) and children with birthday (YYYY-MM-DD), age,"
                    + " color, avatar and their latest profile field values (shoe size, allergies"
                    + " and the like), each child with the url of their page.",
                NO_ARGUMENTS),
            arguments -> family.answer()),
        tool(
            read(
                "list_lists",
                "Lists",
                "The lists the Member sees: id, name, kind (shopping, todo, wish), visibility"
                    + " (private, shared), the child of a child's list, how many items are open"
                    + " and done, and the url. Goal lists are not here (see get_upcoming).",
                schema(Map.of("kind", KIND))),
            lists::listLists),
        tool(
            read(
                "get_list",
                "List",
                "One list with its items: name, description, due date (YYYY-MM-DD) and time"
                    + " (HH:mm), assignee, repeat, done (by whom, date and time) and url. A"
                    + " shopping list's items are grouped by category in store order; «Без"
                    + " категории» holds those without one. Done items only with includeDone.",
                schema(
                    Map.of(
                        "listId",
                        Map.of("type", "string", "format", "uuid"),
                        "includeDone",
                        Map.of("type", "boolean", "default", false)),
                    List.of("listId"))),
            lists::getList),
        tool(
            read(
                "get_upcoming",
                "Upcoming",
                "Open todo items with a due date up to today + days (default 7), overdue ones"
                    + " included and marked, across all lists the Member sees, soonest first."
                    + " Items of the Member's Goal lists are here while «Цели и сферы» is on,"
                    + " marked with the Goal's name. Today is the app's day (see whoami).",
                schema(
                    Map.of(
                        "days",
                        Map.of("type", "integer", "minimum", 0, "maximum", 366, "default", 7)))),
            lists::getUpcoming),
        tool(
            read(
                "search_items",
                "Search items",
                "Items whose name or description contains the text, ignoring case, across all"
                    + " lists the Member sees, each with its list and, when done, by whom and when."
                    + " Open items first. Use it before adding items, to find duplicates.",
                schema(
                    Map.of(
                        "text",
                        Map.of("type", "string"),
                        "kind",
                        KIND,
                        "includeDone",
                        Map.of("type", "boolean", "default", true),
                        "limit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 200, "default", 30)),
                    List.of("text"))),
            lists::searchItems));
  }

  /** An object schema with these optional properties. */
  private static McpSchema.JsonSchema schema(Map<String, Object> properties) {
    return schema(properties, List.of());
  }

  private static McpSchema.JsonSchema schema(
      Map<String, Object> properties, List<String> required) {
    return new McpSchema.JsonSchema("object", properties, required, false, null, null);
  }

  /** A read-only tool's definition: it changes nothing, so a retry is safe. */
  private static McpSchema.Tool read(
      String name, String title, String description, McpSchema.JsonSchema input) {
    return McpSchema.Tool.builder()
        .name(name)
        .title(title)
        .description(description)
        .inputSchema(input)
        .annotations(new McpSchema.ToolAnnotations(title, true, false, true, false, null))
        .build();
  }

  private static SyncToolSpecification tool(
      McpSchema.Tool tool, Function<ToolArguments, Object> answer) {
    ToolScopes.checked(tool.name());
    return SyncToolSpecification.builder()
        .tool(tool)
        .callHandler((context, request) -> result(answer, new ToolArguments(request.arguments())))
        .build();
  }

  private static McpSchema.CallToolResult result(
      Function<ToolArguments, Object> answer, ToolArguments arguments) {
    try {
      return McpSchema.CallToolResult.builder()
          .addTextContent(json.writeValueAsString(answer.apply(arguments)))
          .build();
    } catch (ApiException e) {
      return ToolErrors.result(e.error().code(), e.error().params());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
