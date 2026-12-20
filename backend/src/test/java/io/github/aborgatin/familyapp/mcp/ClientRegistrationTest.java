package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.SyncRequests.bootstrapAnna;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Open client registration (RFC 7591) from the fixed redirect table (spec #167 "Auth"; ticket
 * #171). Which Assistant a client belongs to shows on the consent screen's API.
 */
class ClientRegistrationTest {

  @Nested
  @SpringBootTest
  @AutoConfigureMockMvc
  @Import(PostgresTestcontainer.class)
  @ExtendWith(OutputCaptureExtension.class)
  class ByTheRedirectTable {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    Browser anna;

    @BeforeEach
    void annaIsLoggedIn() throws Exception {
      FreshInstallation.reset(jdbc);
      anna = bootstrapAnna(mvc);
    }

    @Test
    void claudeAiRegistersAsAPublicPkceClientOfClaude(CapturedOutput log) throws Exception {
      String clientId =
          Assistants.clientId(
              new Browser(mvc)
                  .postJson(
                      "/oauth2/register",
                      registration("claudeai", "https://claude.ai/api/mcp/auth_callback"))
                  .andExpect(status().isCreated())
                  .andExpect(jsonPath("$.client_id", notNullValue()))
                  .andExpect(jsonPath("$.client_id_issued_at", notNullValue()))
                  .andExpect(jsonPath("$.client_name").value("claudeai"))
                  .andExpect(
                      jsonPath(
                          "$.redirect_uris", contains("https://claude.ai/api/mcp/auth_callback")))
                  .andExpect(jsonPath("$.token_endpoint_auth_method").value("none"))
                  .andExpect(
                      jsonPath("$.grant_types", contains("authorization_code", "refresh_token")))
                  .andExpect(jsonPath("$.response_types", contains("code")))
                  .andExpect(jsonPath("$.scope").value("family medical offline_access")));

      expectAssistant(clientId, "CLAUDE", false);
      assertThat(log.getAll()).contains("client_name=\"claudeai\"");
    }

    @Test
    void bothChatGptRedirectsAreChatGpt() throws Exception {
      expectAssistant(
          register("ChatGPT", "https://chatgpt.com/connector_platform_oauth_redirect"),
          "CHATGPT",
          false);
      expectAssistant(
          register("ChatGPT", "https://chatgpt.com/connector/oauth/abc_DEF-123"), "CHATGPT", false);
    }

    @Test
    void aLoopbackClientIsTheAssistantItsNameSays() throws Exception {
      expectAssistant(
          register("Claude Code (family)", "http://localhost:53124/callback"), "CLAUDE", true);
      expectAssistant(register("Codex", "http://127.0.0.1:61000/callback"), "CHATGPT", true);
    }

    @Test
    void aLoopbackClientNamingNeitherIsRefused() throws Exception {
      new Browser(mvc)
          .postJson("/oauth2/register", registration("Cursor", "http://localhost:4000/callback"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error").value("invalid_client_metadata"));
    }

    @Test
    void aRedirectOutsideTheTableIsRefused() throws Exception {
      for (String redirect :
          new String[] {
            "https://claude.ai/api/mcp/other",
            "https://claude.ai.example.com/api/mcp/auth_callback",
            "https://chatgpt.com/connector/oauth/",
            "http://localhost:4000/elsewhere",
            "https://localhost:4000/callback",
            "http://192.168.1.2:4000/callback",
            // MCP Inspector: only in the dev profile.
            "http://localhost:6274/oauth/callback"
          }) {
        new Browser(mvc)
            .postJson("/oauth2/register", registration("Claude", redirect))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
      }
      new Browser(mvc)
          .postJson("/oauth2/register", "{\"client_name\":\"Claude\"}")
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
    }

    @Test
    void onlyAPublicClientMayRegister() throws Exception {
      // The metadata lists "none" alone (#182): a client asking for a secret is refused.
      for (String method : new String[] {"client_secret_basic", "client_secret_post"}) {
        new Browser(mvc)
            .postJson(
                "/oauth2/register",
                """
                {"client_name":"claudeai","redirect_uris":["https://claude.ai/api/mcp/auth_callback"],
                 "token_endpoint_auth_method":"%s"}
                """
                    .formatted(method))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid_client_metadata"));
      }
      new Browser(mvc)
          .postJson(
              "/oauth2/register",
              """
              {"client_name":"claudeai","redirect_uris":["https://claude.ai/api/mcp/auth_callback"],
               "token_endpoint_auth_method":"none"}
              """)
          .andExpect(status().isCreated());
    }

    @Test
    void redirectsOfTwoAssistantsAreRefused() throws Exception {
      new Browser(mvc)
          .postJson(
              "/oauth2/register",
              """
              {"client_name":"Claude","redirect_uris":["https://claude.ai/api/mcp/auth_callback",
               "https://chatgpt.com/connector_platform_oauth_redirect"]}
              """)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
    }

    private String register(String name, String redirect) throws Exception {
      return Assistants.register(mvc, name, redirect);
    }

    private void expectAssistant(String clientId, String assistant, boolean loopback)
        throws Exception {
      anna.get("/api/assistants/clients/" + clientId)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.assistant").value(assistant))
          .andExpect(jsonPath("$.loopback").value(loopback))
          .andExpect(jsonPath("$.otherMembers").isEmpty());
    }
  }

  @Nested
  @SpringBootTest
  @AutoConfigureMockMvc
  @Import(PostgresTestcontainer.class)
  @ActiveProfiles("dev")
  class InTheDevProfile {

    @Autowired MockMvc mvc;

    @Test
    void mcpInspectorMayRegister() throws Exception {
      for (String redirect :
          new String[] {
            "http://localhost:6274/oauth/callback", "http://localhost:6274/oauth/callback/debug"
          }) {
        new Browser(mvc)
            .postJson("/oauth2/register", registration("MCP Inspector", redirect))
            .andExpect(status().isCreated());
      }
    }
  }

  @Nested
  @SpringBootTest(
      properties = {
        "ASSISTANTS_REGISTRATION_LIMIT_PER_IP=2",
        "ASSISTANTS_REGISTRATION_LIMIT_WINDOW=1h"
      })
  @AutoConfigureMockMvc
  @Import(PostgresTestcontainer.class)
  class Limited {

    @Autowired MockMvc mvc;

    @Test
    void registrationsAreLimitedPerIp() throws Exception {
      String ip = Browser.newDeviceIp();
      for (int i = 0; i < 2; i++) {
        new Browser(mvc, ip)
            .postJson(
                "/oauth2/register",
                registration("claudeai", "https://claude.ai/api/mcp/auth_callback"))
            .andExpect(status().isCreated());
      }
      new Browser(mvc, ip)
          .postJson(
              "/oauth2/register",
              registration("claudeai", "https://claude.ai/api/mcp/auth_callback"))
          .andExpect(status().isTooManyRequests())
          .andExpect(header().string("Retry-After", notNullValue()));

      new Browser(mvc)
          .postJson(
              "/oauth2/register",
              registration("claudeai", "https://claude.ai/api/mcp/auth_callback"))
          .andExpect(status().isCreated());
    }
  }

  static String registration(String name, String redirect) {
    return """
        {"client_name":"%s","redirect_uris":["%s"],"grant_types":["authorization_code",
         "refresh_token"],"response_types":["code"],"token_endpoint_auth_method":"none"}
        """
        .formatted(name, redirect);
  }
}
