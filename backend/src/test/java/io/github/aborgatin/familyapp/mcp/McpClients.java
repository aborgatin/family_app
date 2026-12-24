package io.github.aborgatin.familyapp.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An Assistant's MCP clients for the {@code mcp} tests: the MCP Java SDK's client against {@code
 * /mcp} on the test's port, with the bearer token of a Member's connection, and the JSON text of a
 * tool's answer. A test makes one in its {@code @BeforeEach} and closes it in its
 * {@code @AfterEach}, which closes every client it connected.
 */
final class McpClients implements AutoCloseable {

  private final MockMvc mvc;
  private final int port;
  private final List<McpSyncClient> open = new ArrayList<>();

  McpClients(MockMvc mvc, int port) {
    this.mvc = mvc;
    this.port = port;
  }

  /** claude.ai connected as the Member logged in on {@code member}, without «Медкарты». */
  McpSyncClient assistantOf(Browser member) throws Exception {
    String clientId = Assistants.register(mvc, "claudeai", Assistants.CLAUDE_AI);
    return initialized(
        Assistants.connect(mvc, member, Attempt.of(clientId, Assistants.CLAUDE_AI)).accessToken());
  }

  /**
   * claude.ai connected as the Member logged in on {@code member}, who allowed «Медкарты» «Чтение»
   * and «Запись».
   */
  McpSyncClient writingMedicalOf(Browser member) throws Exception {
    return writingMedicalOf(member, "claudeai", Assistants.CLAUDE_AI);
  }

  /**
   * The Assistant of {@code redirect} (registered as {@code name}) connected as the Member logged
   * in on {@code member}, who allowed «Медкарты» «Чтение» and «Запись».
   */
  McpSyncClient writingMedicalOf(Browser member, String name, String redirect) throws Exception {
    return connectedAs(
        member,
        name,
        redirect,
        "family medical medical_write offline_access",
        "family",
        "medical",
        "medical_write",
        "offline_access");
  }

  /**
   * claude.ai asking for {@code asking} (space-separated scopes), connected by the Member logged in
   * on {@code member}, whose consent screen allowed {@code granted}.
   */
  McpSyncClient connected(Browser member, String asking, String... granted) throws Exception {
    return connectedAs(member, "claudeai", Assistants.CLAUDE_AI, asking, granted);
  }

  private McpSyncClient connectedAs(
      Browser member, String name, String redirect, String asking, String... granted)
      throws Exception {
    String clientId = Assistants.register(mvc, name, redirect);
    Assistants.Tokens tokens =
        Assistants.connect(mvc, member, Attempt.of(clientId, redirect).asking(asking), granted);
    return initialized(tokens.accessToken());
  }

  /** A client that sends this access token ({@code null}: none), initialized and closed later. */
  McpSyncClient initialized(String accessToken) {
    McpSyncClient client = client(port, accessToken);
    open.add(client);
    client.initialize();
    return client;
  }

  @Override
  public void close() {
    open.forEach(McpSyncClient::closeGracefully);
    open.clear();
  }

  /** Turns the Member's «Цели и сферы» switch on or off, as Settings does. */
  static void switchGoals(Browser member, boolean on) throws Exception {
    member
        .putJson("/api/goals/switch", "{\"enabled\":%s}".formatted(on))
        .andExpect(status().isOk());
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

  /** Sends the file to the upload URL, as {@code curl -T} does. */
  static HttpResponse<String> put(int port, String uploadUrl, byte[] file) throws Exception {
    return send(port, uploadUrl, "PUT", file);
  }

  /** Sends the body to the upload URL, which names the app's issuer: here, the test's port. */
  static HttpResponse<String> send(int port, String uploadUrl, String method, byte[] body)
      throws Exception {
    return HttpClient.newHttpClient()
        .send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + URI.create(uploadUrl).getRawPath()))
                .timeout(Duration.ofSeconds(30))
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body))
                .build(),
            HttpResponse.BodyHandlers.ofString());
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

  /** The error code of the tool's call, which must be an error. */
  static String code(McpSyncClient client, String tool, Map<String, Object> arguments) {
    return JsonPath.read(error(client, tool, arguments), "$.code");
  }

  /** The Member's Assistant actions log, newest first: each row's summary. */
  static List<String> summaries(Browser member) throws Exception {
    return actions(member, "summary");
  }

  /** {@link #summaries}, but another field of each row, such as {@code url}. */
  static List<String> actions(Browser member, String field) throws Exception {
    String page =
        member
            .get("/api/assistants/actions")
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(page, "$.actions[*]." + field);
  }

  static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().get(0)).text();
  }
}
