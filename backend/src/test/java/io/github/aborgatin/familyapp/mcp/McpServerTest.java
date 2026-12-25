package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.SyncRequests.bootstrapAnna;
import static io.github.aborgatin.familyapp.SyncRequests.loginBoris;
import static io.github.aborgatin.familyapp.mcp.Assistants.CLAUDE_AI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.family.PasswordResets;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.github.aborgatin.familyapp.mcp.Assistants.Tokens;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The {@code /mcp} endpoint (spec #167 "Transport", "Tools", Testing 1; ticket #171): bearer tokens
 * only, a 401 that points to the protected resource's metadata, and {@code whoami} called through
 * the MCP Java SDK's client, as an Assistant calls it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpServerTest {

  private static final String RESOURCE_METADATA =
      "Bearer resource_metadata=\"https://localhost/.well-known/oauth-protected-resource\"";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired PasswordResets passwordResets;
  @LocalServerPort int port;

  Browser anna;
  McpClients clients;
  McpSyncClient client;

  @BeforeEach
  void annaWithBorisAndMasha() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = bootstrapAnna(mvc);
    loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "child",
            UUID.randomUUID(),
            "{\"name\":\"Маша\",\"color\":\"teal\",\"birthday\":null}"));
  }

  @AfterEach
  void closeClient() {
    clients.close();
    if (client != null) {
      client.closeGracefully();
    }
  }

  @Test
  void whoamiNamesTheMemberTodayAndTheFamily() throws Exception {
    client = clients.initialized(connect(Attempt.of(registerClaude(), CLAUDE_AI)).accessToken());

    String whoami = text(client.callTool(new McpSchema.CallToolRequest("whoami", Map.of())));

    assertThat(JsonPath.<String>read(whoami, "$.member.name")).isEqualTo("Анна");
    assertThat(JsonPath.<String>read(whoami, "$.today")).isEqualTo("2026-12-20");
    assertThat(JsonPath.<List<String>>read(whoami, "$.family.members[*].name"))
        .containsExactly("Анна", "Борис");
    assertThat(JsonPath.<List<String>>read(whoami, "$.family.children[*].name"))
        .containsExactly("Маша");
    assertThat(JsonPath.<Boolean>read(whoami, "$.goalsEnabled")).isFalse();
    assertThat(JsonPath.<List<String>>read(whoami, "$.medicalPermissions")).isEmpty();

    anna.putJson("/api/goals/switch", "{\"enabled\":true}").andExpect(status().isOk());
    String later = text(client.callTool(new McpSchema.CallToolRequest("whoami", Map.of())));
    assertThat(JsonPath.<Boolean>read(later, "$.goalsEnabled")).isTrue();
  }

  @Test
  void initializeSendsTheServerInstructions() throws Exception {
    client =
        McpClients.client(port, connect(Attempt.of(registerClaude(), CLAUDE_AI)).accessToken());

    McpSchema.InitializeResult initialized = client.initialize();

    assertThat(initialized.instructions())
        .startsWith("Family app «Семья». You act as the signed-in Member and see what they see.")
        .contains(
            "Create Goals and Habits only when the Member asked for them; Life areas can't be"
                + " created or changed here, use their ids from get_goals_overview.")
        .contains(
            "To move links out of a todo list, show the Member the plan first, then add_links, and"
                + " mark the items done only if the Member asks.")
        .contains(
            "Before writing more than a few medical records or Recipes, run each with dryRun",
            "Documents and Recipes' covers upload in two steps",
            "so they need a shell with network access to this app's domain")
        .contains("«Занятия» (Courses)", "if two match, ask")
        .endsWith("Give the url of what you created.");
    assertThat(initialized.instructions().getBytes(StandardCharsets.UTF_8))
        .as("Claude Code cuts server instructions at 2 KB")
        .hasSizeLessThanOrEqualTo(2048);
  }

  @Test
  void toolsAreListedByTheTokensScopes() throws Exception {
    client = clients.initialized(connect(Attempt.of(registerClaude(), CLAUDE_AI)).accessToken());

    assertThat(client.listTools().tools())
        .extracting(McpSchema.Tool::name)
        .containsExactlyInAnyOrder(
            "whoami",
            "get_family",
            "list_lists",
            "get_list",
            "get_upcoming",
            "search_items",
            "get_goals_overview",
            "get_month_review",
            "create_list",
            "add_items",
            "update_item",
            "set_child_field",
            "check_in",
            "rate_month",
            "set_goal_value",
            "save_review_answers",
            "create_goal",
            "update_goal",
            "create_habit",
            "update_habit",
            "list_ideas",
            "get_idea",
            "add_idea",
            "comment_idea",
            "set_idea_status",
            "list_folders",
            "get_folder",
            "search_links",
            "create_folder",
            "add_links",
            "update_link",
            "list_recipes",
            "get_recipe",
            "create_recipe",
            "update_recipe",
            "add_recipe_to_shopping",
            "start_cover_upload",
            "list_courses",
            "get_course",
            "record_payment",
            "change_lesson",
            "add_lesson",
            "undo_import");
  }

  @Test
  void aTokenWithoutFamilyIs403AskingForIt() throws Exception {
    Attempt withoutFamily =
        new Attempt(
            registerClaude(),
            CLAUDE_AI,
            Assistants.Pkce.create(),
            "offline_access",
            Assistants.RESOURCE);
    String consentUrl = Assistants.redirect(anna.get(withoutFamily.authorizeUrl("s")));
    String code =
        Assistants.query(
                Assistants.redirect(Assistants.consent(anna, consentUrl, "offline_access")))
            .get("code")
            .get(0);

    mcpPost(Assistants.exchange(mvc, withoutFamily, code).accessToken())
        .andExpect(status().isForbidden())
        .andExpect(
            header()
                .string(
                    "WWW-Authenticate",
                    "Bearer error=\"insufficient_scope\", scope=\"family\", resource_metadata="
                        + "\"https://localhost/.well-known/oauth-protected-resource\""));
  }

  @Test
  void noTokenIs401PointingToTheResourceMetadataNeverARedirect() throws Exception {
    mcpPost(null)
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", RESOURCE_METADATA));
  }

  @Test
  void anUnknownTokenIs401() throws Exception {
    mcpPost("not-a-token")
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", RESOURCE_METADATA));
  }

  @Test
  void aTokenForAnotherResourceIs401() throws Exception {
    Tokens tokens =
        connect(
            Attempt.of(registerClaude(), CLAUDE_AI).forResource("https://other.example.com/mcp"));

    mcpPost(tokens.accessToken())
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", RESOURCE_METADATA));
  }

  @Test
  void aTokenForThisResourceIsAccepted() throws Exception {
    mcpPost(connect(Attempt.of(registerClaude(), CLAUDE_AI)).accessToken())
        .andExpect(status().isOk());
  }

  @Test
  void aDeletedMembersTokenIsRefused() throws Exception {
    Tokens tokens = connect(Attempt.of(registerClaude(), CLAUDE_AI));
    jdbc.update("UPDATE member SET deleted = TRUE WHERE email = 'anna@example.com'");

    mcpPost(tokens.accessToken()).andExpect(status().isUnauthorized());
  }

  @Test
  void passwordResetEndsEveryConnectionOfTheMember() throws Exception {
    Attempt claude = Attempt.of(registerClaude(), CLAUDE_AI);
    Tokens tokens = connect(claude);
    Tokens second = connect(Attempt.of(registerClaude(), CLAUDE_AI));

    String url = passwordResets.createForEmail("anna@example.com").orElseThrow().url();
    Browser phone = new Browser(mvc);
    phone.openApp();
    phone
        .postJson(
            "/api/password-resets/by-token/"
                + url.substring(url.lastIndexOf('/') + 1)
                + "/complete",
            "{\"newPassword\":\"brand-new-secret\"}")
        .andExpect(status().isOk());

    mcpPost(tokens.accessToken()).andExpect(status().isUnauthorized());
    mcpPost(second.accessToken()).andExpect(status().isUnauthorized());
    new Browser(mvc)
        .postForm("/oauth2/token", claude.refresh(tokens.refreshToken()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void logoutKeepsTheConnections() throws Exception {
    Tokens tokens = connect(Attempt.of(registerClaude(), CLAUDE_AI));

    anna.post("/api/auth/logout").andExpect(status().isNoContent());

    mcpPost(tokens.accessToken()).andExpect(status().isOk());
  }

  @Test
  void aSessionCookieIsNoWayIn() throws Exception {
    assertThatThrownBy(
            () -> {
              client = McpClients.client(port, null);
              client.initialize();
            })
        .isInstanceOf(RuntimeException.class);
    anna.postJson("/mcp", initialize()).andExpect(status().isUnauthorized());
  }

  private String registerClaude() throws Exception {
    return Assistants.register(mvc, "claudeai", CLAUDE_AI);
  }

  private Tokens connect(Attempt attempt) throws Exception {
    return Assistants.connect(mvc, anna, attempt);
  }

  private ResultActions mcpPost(String accessToken) throws Exception {
    var request =
        MockMvcRequestBuilders.post("/mcp")
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
            .content(initialize());
    if (accessToken != null) {
      request.header("Authorization", "Bearer " + accessToken);
    }
    return mvc.perform(request);
  }

  private static String initialize() {
    return """
        {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
         "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
        """;
  }

  private static String text(McpSchema.CallToolResult result) {
    assertThat(result.isError()).isNotEqualTo(true);
    return ((McpSchema.TextContent) result.content().get(0)).text();
  }
}
