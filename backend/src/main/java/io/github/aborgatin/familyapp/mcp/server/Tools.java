package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiException;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.WebMvcStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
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

  /** Wraps the transport Spring AI made for {@code /mcp}; the server is built on this one. */
  @Bean
  @Primary
  McpStatelessServerTransport scopedMcpTransport(WebMvcStatelessServerTransport transport) {
    return new ScopedTransport(transport);
  }

  @Bean
  List<SyncToolSpecification> familyTools(Whoami whoami) {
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
            whoami::answer));
  }

  private static SyncToolSpecification tool(McpSchema.Tool tool, Supplier<Object> answer) {
    ToolScopes.checked(tool.name());
    return SyncToolSpecification.builder()
        .tool(tool)
        .callHandler((context, request) -> result(answer))
        .build();
  }

  private static McpSchema.CallToolResult result(Supplier<Object> answer) {
    try {
      return McpSchema.CallToolResult.builder()
          .addTextContent(json.writeValueAsString(answer.get()))
          .build();
    } catch (ApiException e) {
      return ToolErrors.result(e.error().code(), e.error().params());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
