package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.SyncRequests.bootstrapAnna;
import static io.github.aborgatin.familyapp.mcp.Assistants.CLAUDE_AI;
import static io.github.aborgatin.familyapp.mcp.Assistants.ISSUER;
import static io.github.aborgatin.familyapp.mcp.Assistants.consent;
import static io.github.aborgatin.familyapp.mcp.Assistants.query;
import static io.github.aborgatin.familyapp.mcp.Assistants.redirect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.github.aborgatin.familyapp.mcp.Assistants.Tokens;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An Assistant connecting as a Member (spec #167 "Auth", Testing 1; ticket #171): authorize with
 * the Member's session or after login, consent, PKCE, the code exchange with {@code iss}, refresh
 * rotation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class OAuthFlowTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void freshInstallation() throws Exception {
    FreshInstallation.reset(jdbc);
    bootstrapAnna(mvc);
  }

  @Test
  void authorizeWithoutASessionSendsToLoginAndLoginContinuesToTheSavedRequest() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    URI authorize = claude.authorizeUrl("abc");
    Browser inAppBrowser = new Browser(mvc);

    assertThat(redirect(inAppBrowser.get(authorize)))
        .isEqualTo("http://localhost/login?continue=oauth");

    inAppBrowser.openApp();
    logInAsAnna(inAppBrowser);
    inAppBrowser
        .get("/api/assistants/oauth-continue")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value(authorize.toString()));
    // Handed over once.
    inAppBrowser.get("/api/assistants/oauth-continue").andExpect(status().isNoContent());

    String consentUrl = redirect(inAppBrowser.get(authorize));
    assertThat(consentUrl).startsWith("http://localhost/oauth/consent?");
    assertThat(query(consentUrl).get("client_id")).containsExactly(claude.clientId());
  }

  @Test
  void nothingToContinueWithoutASavedRequest() throws Exception {
    Browser phone = new Browser(mvc);
    phone.openApp();
    logInAsAnna(phone);

    phone.get("/api/assistants/oauth-continue").andExpect(status().isNoContent());
  }

  @Test
  void consentGivesACodeWithIssAndPkceExchangesItForOpaqueTokens() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Browser anna = loggedInAnna();

    String consentUrl = redirect(anna.get(claude.authorizeUrl("state-1")));
    assertThat(query(consentUrl).get("scope").get(0).split(" "))
        .containsExactlyInAnyOrder("family", "offline_access");
    String callback = redirect(consent(anna, consentUrl, "family", "offline_access"));

    assertThat(callback).startsWith(CLAUDE_AI + "?");
    Map<String, List<String>> answer = query(callback);
    assertThat(answer.get("state")).containsExactly("state-1");
    assertThat(answer.get("iss")).containsExactly(ISSUER);

    String body =
        new Browser(mvc)
            .postForm("/oauth2/token", claude.exchange(answer.get("code").get(0)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token_type").value("Bearer"))
            .andExpect(jsonPath("$.expires_in", allOf(greaterThan(3500), lessThanOrEqualTo(3600))))
            .andExpect(jsonPath("$.refresh_token").isString())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String accessToken = JsonPath.read(body, "$.access_token");
    // Opaque: a reference, not a JWT.
    assertThat(accessToken).doesNotContain(".");
  }

  @Test
  void aWrongVerifierGetsNoTokens() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Browser anna = loggedInAnna();
    String callback =
        redirect(
            consent(
                anna, redirect(anna.get(claude.authorizeUrl("s"))), "family", "offline_access"));

    Attempt other = new Attempt(claude.clientId(), CLAUDE_AI, Assistants.Pkce.create(), "", "");
    new Browser(mvc)
        .postForm("/oauth2/token", other.exchange(query(callback).get("code").get(0)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));
  }

  @Test
  void authorizeWithoutPkceIsRefusedWithIss() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    URI withoutChallenge =
        URI.create(
            claude
                .authorizeUrl("s")
                .toString()
                .replaceAll("&code_challenge=[^&]*", "")
                .replace("&code_challenge_method=S256", ""));

    Map<String, List<String>> answer = query(redirect(loggedInAnna().get(withoutChallenge)));

    assertThat(answer.get("error")).containsExactly("invalid_request");
    assertThat(answer.get("iss")).containsExactly(ISSUER);
  }

  @Test
  void cancelOnTheConsentScreenIsAccessDeniedWithIss() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Browser anna = loggedInAnna();

    Map<String, List<String>> answer =
        query(redirect(consent(anna, redirect(anna.get(claude.authorizeUrl("s9"))))));

    assertThat(answer.get("error")).containsExactly("access_denied");
    assertThat(answer.get("state")).containsExactly("s9");
    assertThat(answer.get("iss")).containsExactly(ISSUER);
  }

  @Test
  void theSameClientWithTheSameScopesIsNotAskedAgain() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Browser anna = loggedInAnna();
    Assistants.connect(mvc, anna, claude);

    String callback = redirect(anna.get(claude.authorizeUrl("again")));

    assertThat(callback).startsWith(CLAUDE_AI + "?");
    assertThat(query(callback).get("code")).hasSize(1);
  }

  @Test
  void otherScopesThanLastTimeAskForConsentAgain() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Browser anna = loggedInAnna();
    Assistants.connect(mvc, anna, claude);

    String again =
        redirect(anna.get(claude.asking("family medical offline_access").authorizeUrl("more")));

    assertThat(again).contains("/oauth/consent?");
    assertThat(query(again).get("scope").get(0).split(" "))
        .containsExactlyInAnyOrder("family", "medical", "offline_access");
  }

  @Test
  void aClientRegisteredBeforeMedicalCanAskForItAndGetsTheSwitch() throws Exception {
    String clientId = Assistants.register(mvc, "claudeai", CLAUDE_AI);
    jdbc.update(
        "UPDATE oauth2_registered_client SET scopes = 'family,offline_access' WHERE client_id = ?",
        clientId);
    Attempt claude = Attempt.of(clientId, CLAUDE_AI).asking("family medical offline_access");
    Browser anna = loggedInAnna();

    String consentUrl = redirect(anna.get(claude.authorizeUrl("old")));

    assertThat(consentUrl).startsWith("http://localhost/oauth/consent?");
    assertThat(query(consentUrl).get("scope").get(0).split(" ")).contains("medical");
    String callback = redirect(consent(anna, consentUrl, "family", "medical", "offline_access"));
    assertThat(query(callback).get("code")).hasSize(1);
  }

  @Test
  void aRefreshTokenRotatesOnEveryUseAndAUsedOneIsInvalidGrant() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Tokens first = Assistants.connect(mvc, loggedInAnna(), claude);

    String body =
        new Browser(mvc)
            .postForm("/oauth2/token", claude.refresh(first.refreshToken()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String second = JsonPath.read(body, "$.refresh_token");
    assertThat(second).isNotEqualTo(first.refreshToken());
    assertThat((String) JsonPath.read(body, "$.access_token")).isNotEqualTo(first.accessToken());

    new Browser(mvc)
        .postForm("/oauth2/token", claude.refresh(first.refreshToken()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));
    new Browser(mvc).postForm("/oauth2/token", claude.refresh(second)).andExpect(status().isOk());
  }

  @Test
  void aPublicClientRevokesItsRefreshTokenWithItsClientIdAlone() throws Exception {
    // The metadata advertises revocation with "none" (#182): it must work without a secret.
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Tokens tokens = Assistants.connect(mvc, loggedInAnna(), claude);

    new Browser(mvc)
        .postForm(
            "/oauth2/revoke",
            Map.of(
                "token", List.of(tokens.refreshToken()),
                "token_type_hint", List.of("refresh_token"),
                "client_id", List.of(claude.clientId())))
        .andExpect(status().isOk());

    new Browser(mvc)
        .postForm("/oauth2/token", claude.refresh(tokens.refreshToken()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));
  }

  @Test
  void aRefreshOfAnotherClientIsRefused() throws Exception {
    Attempt claude = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);
    Tokens tokens = Assistants.connect(mvc, loggedInAnna(), claude);
    Attempt other = Attempt.of(Assistants.register(mvc, "claudeai", CLAUDE_AI), CLAUDE_AI);

    new Browser(mvc)
        .postForm("/oauth2/token", other.refresh(tokens.refreshToken()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_grant"));
  }

  @Test
  void aLoopbackClientComesBackOnAnyPort() throws Exception {
    // Claude Code and Codex listen on a new port each run (RFC 8252 §7.3).
    for (String host : List.of("localhost", "127.0.0.1")) {
      String clientId =
          Assistants.register(mvc, "Claude Code", "http://" + host + ":53124/callback");
      Attempt claudeCode = Attempt.of(clientId, "http://" + host + ":40001/callback");

      Tokens tokens = Assistants.connect(mvc, loggedInAnna(), claudeCode);

      assertThat(tokens.accessToken()).isNotBlank();
    }
  }

  @Test
  void aLoopbackClientOnAnotherPortMustKeepItsHostAndPath() throws Exception {
    String clientId = Assistants.register(mvc, "Claude Code", "http://localhost:53124/callback");
    Browser anna = loggedInAnna();

    for (String elsewhere :
        List.of(
            "http://localhost:40001/elsewhere",
            "http://127.0.0.1:40001/callback",
            "https://localhost:40001/callback",
            "http://localhost:40001/callback?next=x",
            "http://evil.example:53124/callback")) {
      anna.get(Attempt.of(clientId, elsewhere).authorizeUrl("s"))
          .andExpect(status().isBadRequest());
    }
  }

  @Test
  void aWebClientMustComeBackToExactlyItsRedirect() throws Exception {
    Attempt claude =
        Attempt.of(
            Assistants.register(mvc, "claudeai", CLAUDE_AI),
            "https://claude.ai:8443/api/mcp/auth_callback");

    loggedInAnna().get(claude.authorizeUrl("s")).andExpect(status().isBadRequest());
  }

  private Browser loggedInAnna() throws Exception {
    Browser anna = new Browser(mvc);
    anna.openApp();
    logInAsAnna(anna);
    return anna;
  }

  private static void logInAsAnna(Browser device) throws Exception {
    device
        .postJson("/api/auth/login", "{\"email\":\"anna@example.com\",\"password\":\"secret123\"}")
        .andExpect(status().isOk());
  }
}
