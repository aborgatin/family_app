package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.SyncRequests.bootstrapAnna;
import static io.github.aborgatin.familyapp.SyncRequests.loginBoris;
import static io.github.aborgatin.familyapp.mcp.Assistants.CLAUDE_AI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.github.aborgatin.familyapp.mcp.Assistants.Tokens;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Settings «Ассистенты» (spec #167 "Settings «Ассистенты»", ticket #172): the MCP address, the
 * Member's connected Assistants with their last call, and «Отключить», which ends one Assistant's
 * access at once on all its devices.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class AssistantConnectionsTest {

  static final String CHATGPT = "https://chatgpt.com/connector_platform_oauth_redirect";
  static final String CLAUDE_CODE = "http://localhost:53682/callback";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  Instant start;

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    // Near the real time: Spring checks a token's expiry against it.
    start = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    clock.set(start);
    anna = bootstrapAnna(mvc);
    boris = loginBoris(mvc, jdbc);
  }

  @Test
  void withoutConnectionsTheSectionHasOnlyTheAddress() throws Exception {
    anna.get("/api/assistants")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.address").value("https://localhost/mcp"))
        .andExpect(jsonPath("$.connections").isEmpty());
  }

  @Test
  void aConnectedAssistantShowsItsLastCall() throws Exception {
    Tokens tokens = connect(anna, CLAUDE_AI);

    clock.set(start.plus(Duration.ofMinutes(5)));
    mcpPost(tokens.accessToken()).andExpect(status().isOk());

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections.length()").value(1))
        .andExpect(jsonPath("$.connections[0].assistant").value("CLAUDE"))
        .andExpect(
            jsonPath("$.connections[0].lastCall")
                .value(start.plus(Duration.ofMinutes(5)).toString()));
  }

  @Test
  void everyClientOfAnAssistantIsOneRowWithTheLatestCall() throws Exception {
    Tokens claudeAi = connect(anna, CLAUDE_AI);
    Tokens claudeCode = connect(anna, "Claude Code", CLAUDE_CODE);
    connect(anna, CHATGPT);

    clock.set(start.plus(Duration.ofMinutes(5)));
    mcpPost(claudeCode.accessToken()).andExpect(status().isOk());
    clock.set(start.plus(Duration.ofMinutes(9)));
    mcpPost(claudeAi.accessToken()).andExpect(status().isOk());
    clock.set(start.plus(Duration.ofMinutes(12)));
    mcpPost(claudeCode.accessToken()).andExpect(status().isOk());

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections.length()").value(2))
        .andExpect(jsonPath("$.connections[0].assistant").value("CHATGPT"))
        .andExpect(jsonPath("$.connections[0].lastCall").isEmpty())
        .andExpect(jsonPath("$.connections[1].assistant").value("CLAUDE"))
        .andExpect(
            jsonPath("$.connections[1].lastCall")
                .value(start.plus(Duration.ofMinutes(12)).toString()));
  }

  @Test
  void disconnectEndsThatAssistantOnAllItsDevicesAndKeepsTheOthers() throws Exception {
    Attempt claudeAi = attempt(CLAUDE_AI, "claudeai");
    Tokens claudeAiTokens = Assistants.connect(mvc, anna, claudeAi);
    Tokens claudeCode = connect(anna, "Claude Code", CLAUDE_CODE);
    Tokens chatGpt = connect(anna, CHATGPT);

    anna.delete("/api/assistants/connections/CLAUDE").andExpect(status().isNoContent());

    mcpPost(claudeAiTokens.accessToken()).andExpect(status().isUnauthorized());
    mcpPost(claudeCode.accessToken()).andExpect(status().isUnauthorized());
    new Browser(mvc)
        .postForm("/oauth2/token", claudeAi.refresh(claudeAiTokens.refreshToken()))
        .andExpect(status().isBadRequest());
    mcpPost(chatGpt.accessToken()).andExpect(status().isOk());
    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections.length()").value(1))
        .andExpect(jsonPath("$.connections[0].assistant").value("CHATGPT"));
  }

  @Test
  void connectingAgainAfterADisconnectAsksForConsentAgain() throws Exception {
    Attempt claudeAi = attempt(CLAUDE_AI, "claudeai");
    Assistants.connect(mvc, anna, claudeAi);

    anna.delete("/api/assistants/connections/CLAUDE").andExpect(status().isNoContent());

    String again = Assistants.redirect(anna.get(claudeAi.authorizeUrl("s2").normalize()));
    assertThat(again).contains("/oauth/consent");
  }

  @Test
  void aMemberSeesAndEndsOnlyTheirOwnConnections() throws Exception {
    Tokens annas = connect(anna, CLAUDE_AI);
    Tokens boriss = connect(boris, CLAUDE_AI);
    connect(boris, CHATGPT);

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections.length()").value(1))
        .andExpect(jsonPath("$.connections[0].assistant").value("CLAUDE"));

    anna.delete("/api/assistants/connections/CLAUDE").andExpect(status().isNoContent());

    mcpPost(annas.accessToken()).andExpect(status().isUnauthorized());
    mcpPost(boriss.accessToken()).andExpect(status().isOk());
    boris.get("/api/assistants").andExpect(jsonPath("$.connections.length()").value(2));
  }

  @Test
  void anAssistantWithMedicalReadOnOneOfItsClientsShowsIt() throws Exception {
    String medical = "family medical offline_access";
    Assistants.connect(
        mvc,
        anna,
        attempt(CLAUDE_AI, "claudeai").asking(medical),
        "family",
        "medical",
        "offline_access");
    Assistants.connect(
        mvc, anna, attempt(CLAUDE_CODE, "Claude Code").asking(medical), "family", "offline_access");
    Assistants.connect(
        mvc, anna, attempt(CHATGPT, "chatgpt").asking(medical), "family", "offline_access");

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections[0].assistant").value("CHATGPT"))
        .andExpect(jsonPath("$.connections[0].medical").isEmpty())
        .andExpect(jsonPath("$.connections[1].assistant").value("CLAUDE"))
        .andExpect(jsonPath("$.connections[1].medical", contains("read")));
  }

  @Test
  void anAssistantWithMedicalWriteShowsReadAndWrite() throws Exception {
    Assistants.connect(
        mvc,
        anna,
        attempt(CLAUDE_AI, "claudeai").asking("family medical medical_write offline_access"),
        "family",
        "medical",
        "medical_write",
        "offline_access");

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections[0].medical", contains("read", "write")));
  }

  @Test
  void writeShowsOnlyWhenOneAuthorizationGrantsItWithRead() throws Exception {
    String every = "family medical medical_write offline_access";
    Assistants.connect(
        mvc,
        anna,
        attempt(CLAUDE_AI, "claudeai").asking(every),
        "family",
        "medical",
        "offline_access");
    Assistants.connect(
        mvc,
        anna,
        attempt(CLAUDE_CODE, "Claude Code").asking(every),
        "family",
        "medical_write",
        "offline_access");

    anna.get("/api/assistants")
        .andExpect(jsonPath("$.connections[0].assistant").value("CLAUDE"))
        .andExpect(jsonPath("$.connections[0].medical", contains("read")));
  }

  @Test
  void aConnectionWhoseTokensHaveExpiredIsNoLongerListed() throws Exception {
    connect(anna, CLAUDE_AI);

    clock.set(start.plus(Duration.ofDays(89)));
    anna.get("/api/assistants").andExpect(jsonPath("$.connections.length()").value(1));
    clock.set(start.plus(Duration.ofDays(91)));
    anna.get("/api/assistants").andExpect(jsonPath("$.connections").isEmpty());
  }

  private Attempt attempt(String redirect, String clientName) throws Exception {
    return Attempt.of(Assistants.register(mvc, clientName, redirect), redirect);
  }

  private Tokens connect(Browser member, String redirect) throws Exception {
    return connect(member, "client", redirect);
  }

  private Tokens connect(Browser member, String clientName, String redirect) throws Exception {
    String clientId = Assistants.register(mvc, clientName, redirect);
    return Assistants.connect(mvc, member, Attempt.of(clientId, redirect));
  }

  private ResultActions mcpPost(String accessToken) throws Exception {
    return mvc.perform(
        MockMvcRequestBuilders.post("/mcp")
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
            .header("Authorization", "Bearer " + accessToken)
            .content(
                """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                 "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
                """));
  }
}
