package io.github.aborgatin.familyapp.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Map;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An Assistant's MCP client for the {@code mcp} tests: the MCP Java SDK's client against {@code
 * /mcp} on the test's port, with the bearer token of a Member's connection, and the JSON text of a
 * tool's answer.
 */
final class McpClients {

  private McpClients() {}

  /** Connects claude.ai as the Member logged in on {@code member} and initializes its client. */
  static McpSyncClient claudeOf(MockMvc mvc, Browser member, int port) throws Exception {
    String clientId = Assistants.register(mvc, "claudeai", Assistants.CLAUDE_AI);
    Assistants.Tokens tokens =
        Assistants.connect(mvc, member, Attempt.of(clientId, Assistants.CLAUDE_AI));
    McpSyncClient client = client(port, tokens.accessToken());
    client.initialize();
    return client;
  }

  /** A client that sends this access token, not initialized yet; {@code null} sends none. */
  static McpSyncClient client(int port, String accessToken) {
    HttpClientStreamableHttpTransport transport =
        HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
            .endpoint("/mcp")
            .customizeRequest(
                request -> {
                  if (accessToken != null) {
                    request.header("Authorization", "Bearer " + accessToken);
                  }
                })
            .build();
    return McpClient.sync(transport).build();
  }

  /** Calls the tool and returns its answer's JSON text, which must not be an error. */
  static String call(McpSyncClient client, String tool, Map<String, Object> arguments) {
    McpSchema.CallToolResult result =
        client.callTool(new McpSchema.CallToolRequest(tool, arguments));
    assertThat(result.isError()).as(text(result)).isNotEqualTo(true);
    return text(result);
  }

  /**
   * Calls the tool and returns its error's JSON text ({@code code}, {@code params}, {@code
   * message}).
   */
  static String error(McpSyncClient client, String tool, Map<String, Object> arguments) {
    McpSchema.CallToolResult result =
        client.callTool(new McpSchema.CallToolRequest(tool, arguments));
    assertThat(result.isError()).as(text(result)).isTrue();
    return text(result);
  }

  static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().get(0)).text();
  }
}
