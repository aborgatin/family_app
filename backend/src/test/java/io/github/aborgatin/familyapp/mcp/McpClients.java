package io.github.aborgatin.familyapp.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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

  /**
   * Connects claude.ai as the Member logged in on {@code member}, who allowed «Медкарты» «Чтение»
   * and «Запись», and initializes its client.
   */
  static McpSyncClient claudeWritingMedicalOf(MockMvc mvc, Browser member, int port)
      throws Exception {
    return writingMedicalOf(mvc, member, port, "claudeai", Assistants.CLAUDE_AI);
  }

  /**
   * Connects the Assistant of {@code redirect} (registered as {@code name}) as the Member logged in
   * on {@code member}, who allowed «Медкарты» «Чтение» and «Запись», and initializes its client.
   */
  static McpSyncClient writingMedicalOf(
      MockMvc mvc, Browser member, int port, String name, String redirect) throws Exception {
    String clientId = Assistants.register(mvc, name, redirect);
    Assistants.Tokens tokens =
        Assistants.connect(
            mvc,
            member,
            Attempt.of(clientId, redirect).asking("family medical medical_write offline_access"),
            "family",
            "medical",
            "medical_write",
            "offline_access");
    McpSyncClient client = client(port, tokens.accessToken());
    client.initialize();
    return client;
  }

  /** The access token of claude.ai connected as the Member logged in on {@code member}. */
  static String claudeTokenOf(MockMvc mvc, Browser member) throws Exception {
    String clientId = Assistants.register(mvc, "claudeai", Assistants.CLAUDE_AI);
    return Assistants.connect(mvc, member, Attempt.of(clientId, Assistants.CLAUDE_AI))
        .accessToken();
  }

  /**
   * Calls the tool with these arguments (JSON) by a plain JSON-RPC request, as an Assistant's
   * client does, and returns its answer's JSON text, which must not be an error. The SDK's client
   * leaves out arguments that are {@code null}; real Assistants send them.
   */
  static String callRaw(int port, String accessToken, String tool, String arguments)
      throws Exception {
    HttpResponse<String> response =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(
                        HttpRequest.BodyPublishers.ofString(
                            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\","
                                + "\"params\":{\"name\":\"%s\",\"arguments\":%s}}"
                                    .formatted(tool, arguments)))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(JsonPath.<Object>read(response.body(), "$.result.isError"))
        .as(response.body())
        .isNotEqualTo(true);
    return JsonPath.read(response.body(), "$.result.content[0].text");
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
