package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.LinkOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.family.PasswordResets;
import io.github.aborgatin.familyapp.links.ShortcutPhone.NewKey;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * What a Shortcut key opens and what it doesn't (spec #235, ticket #266): the Shortcut's endpoints
 * take only a key, and a key opens nothing else. An Assistant's token there: {@code
 * mcp.AssistantTokenOnShortcutTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
@ExtendWith(OutputCaptureExtension.class)
class ShortcutAccessTest {

  private static final String REFUSED =
      "Ключ не подходит или отозван. Создайте новый в настройках «Семьи».";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired PasswordResets passwordResets;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping endpoints;

  Browser anna;

  @BeforeEach
  void member() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @Test
  void aRevokedKeyIsRefusedFromTheNextCall() throws Exception {
    NewKey lost = ShortcutPhone.newKey(anna, "iPhone");
    ShortcutPhone phone = ShortcutPhone.with(mvc, lost.key());
    ShortcutPhone other = ShortcutPhone.of(mvc, anna);
    phone.folders().andExpect(status().isOk());

    anna.delete("/api/shortcut-keys/" + lost.id()).andExpect(status().isNoContent());

    phone
        .folders()
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("shortcut_key.invalid"))
        .andExpect(jsonPath("$.message").value(REFUSED));
    phone.save("https://example.com", "Моё").andExpect(status().isUnauthorized());
    assertThat(SyncRequests.changes(anna, "link")).isEmpty();
    other.folders().andExpect(status().isOk());
  }

  @Test
  void theListOfKeysSaysWhenOneWasLastUsed() throws Exception {
    ShortcutPhone phone = ShortcutPhone.of(mvc, anna);
    clock.set(Instant.parse("2026-12-22T18:20:00Z"));

    phone.folders();

    anna.get("/api/shortcut-keys")
        .andExpect(jsonPath("$[0].createdAt").value("2026-12-22T09:00:00Z"))
        .andExpect(jsonPath("$[0].lastUsedAt").value("2026-12-22T18:20:00Z"));
  }

  @Test
  void aPasswordResetEndsTheMembersKeysOnly() throws Exception {
    ShortcutPhone annas = ShortcutPhone.of(mvc, anna);
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(boris, LinkOperations.folder(UUID.randomUUID(), "Кино", "SHARED"));
    ShortcutPhone boriss = ShortcutPhone.of(mvc, boris);

    String reset = passwordResets.createForEmail("anna@example.com").orElseThrow().url();
    Browser again = new Browser(mvc);
    again.openApp();
    again
        .postJson(
            "/api/password-resets/by-token/"
                + reset.substring(reset.lastIndexOf('/') + 1)
                + "/complete",
            "{\"newPassword\":\"brand-new-secret\"}")
        .andExpect(status().isOk());

    annas.folders().andExpect(status().isUnauthorized());
    boriss.folders().andExpect(status().isOk());
  }

  @Test
  void aRemovedMembersKeyIsRefused() throws Exception {
    ShortcutPhone phone = ShortcutPhone.of(mvc, anna);
    jdbc.update("UPDATE member SET deleted = TRUE");

    phone
        .folders()
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("shortcut_key.invalid"));
  }

  @Test
  void theShortcutsEndpointsTakeNothingButAKey() throws Exception {
    ShortcutPhone.of(mvc, anna).folders().andExpect(status().isOk());

    // Anna's session, as her browser sends it, CSRF token and all.
    anna.get(ShortcutPhone.FOLDERS)
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
        .andExpect(jsonPath("$.code").value("shortcut_key.invalid"))
        .andExpect(jsonPath("$.message").value(REFUSED));
    anna.postJson(ShortcutPhone.LINKS, "{\"shared\":\"https://example.com\",\"folder\":\"Моё\"}")
        .andExpect(status().isUnauthorized());
    assertThat(SyncRequests.changes(anna, "link")).isEmpty();
  }

  /**
   * Every endpoint the app has, asked with a working key and without anything: the answers are the
   * same. Both carry a CSRF token, so that no write is refused for the lack of one.
   */
  @Test
  void withAKeyEveryOtherEndpointAnswersAsToSomeoneNotLoggedIn() throws Exception {
    ShortcutPhone phone = ShortcutPhone.of(mvc, anna);
    String token = csrfToken();
    List<String> compared = new ArrayList<>();

    for (Endpoint endpoint : everyOtherEndpoint()) {
      MockHttpServletResponse anonymous =
          mvc.perform(
                  endpoint
                      .request(token)
                      .with(
                          request -> {
                            request.setRemoteAddr(phone.ip());
                            return request;
                          }))
              .andReturn()
              .getResponse();
      MockHttpServletResponse withKey =
          phone.send(endpoint.request(token)).andReturn().getResponse();

      assertThat(withKey.getStatus()).as(endpoint.toString()).isEqualTo(anonymous.getStatus());
      assertThat(withKey.getContentAsString())
          .as(endpoint.toString())
          .isEqualTo(anonymous.getContentAsString());
      compared.add(endpoint.toString());
    }

    assertThat(compared)
        .contains(
            "GET /mcp",
            "POST /mcp",
            "GET /api/auth/session",
            "GET /api/sync/pull",
            "POST /api/sync/push",
            "GET /api/shortcut-keys",
            "POST /api/shortcut-keys",
            "POST /api/documents")
        .hasSizeGreaterThan(30);
    // And the ones that matter most, by what they answer.
    phone.send(MockMvcRequestBuilders.get("/api/sync/pull?since=0")).andExpect(status().is(401));
    phone.send(MockMvcRequestBuilders.get("/api/shortcut-keys")).andExpect(status().is(401));
    phone.send(MockMvcRequestBuilders.post("/mcp")).andExpect(status().is(401));
  }

  @Test
  void theKeyIsNeverLogged(CapturedOutput output) throws Exception {
    ShortcutPhone phone = ShortcutPhone.of(mvc, anna);
    phone.folders();
    phone.save("nothing", "Моё");
    phone.send(MockMvcRequestBuilders.get("/api/shortcut/other"));
    anna.get("/api/shortcut-keys");

    assertThat(output).doesNotContain(phone.key());
  }

  @Test
  void aKeyIsCountedByTheMinute() throws Exception {
    ShortcutPhone phone = ShortcutPhone.of(mvc, anna);
    ShortcutPhone other = ShortcutPhone.of(mvc, anna);
    for (int i = 0; i < 30; i++) {
      phone.folders().andExpect(status().isOk());
    }
    clock.set(clock.instant().plusSeconds(20));

    phone
        .folders()
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "40"))
        .andExpect(jsonPath("$.code").value("shortcut.rate_limited"))
        .andExpect(
            jsonPath("$.message")
                .value("Слишком много запросов. Подождите минуту и попробуйте ещё раз."));
    other.folders().andExpect(status().isOk());

    clock.set(clock.instant().plusSeconds(40));
    phone.folders().andExpect(status().isOk());
  }

  @Test
  void wrongKeysAreCountedByAddress() throws Exception {
    ShortcutPhone guessing = ShortcutPhone.with(mvc, "guess");
    for (int i = 0; i < 20; i++) {
      guessing.folders().andExpect(status().isUnauthorized());
    }

    // The next is refused before its key is looked at, so not even the right one tells.
    ShortcutPhone right = ShortcutPhone.of(mvc, anna);
    new ShortcutPhone(mvc, right.key(), guessing.ip())
        .folders()
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("shortcut.rate_limited"));
    right.folders().andExpect(status().isOk());

    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    guessing.folders().andExpect(status().isUnauthorized());
  }

  private String csrfToken() throws Exception {
    Browser nobody = new Browser(mvc);
    nobody.openApp();
    return nobody.cookie("XSRF-TOKEN");
  }

  private record Endpoint(HttpMethod method, String path) {

    MockHttpServletRequestBuilder request(String csrfToken) {
      return MockMvcRequestBuilders.request(method, path)
          .contentType(MediaType.APPLICATION_JSON)
          .content("{}")
          .cookie(new Cookie("XSRF-TOKEN", csrfToken))
          .header("X-XSRF-TOKEN", csrfToken);
    }

    @Override
    public String toString() {
      return method + " " + path;
    }
  }

  /**
   * The app's endpoints but the Shortcut's own, their path variables filled in; and {@code /mcp}.
   */
  private List<Endpoint> everyOtherEndpoint() {
    List<Endpoint> found = new ArrayList<>();
    endpoints
        .getHandlerMethods()
        .forEach(
            (mapping, handler) -> {
              Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
              for (String pattern : mapping.getPatternValues()) {
                // Spring's error page is no endpoint: it answers the time.
                if (pattern.startsWith("/api/shortcut/") || pattern.equals("/error")) {
                  continue;
                }
                String path =
                    pattern.replaceAll("\\{[^}]+}", "00000000-0000-4000-8000-000000000000");
                for (RequestMethod method :
                    methods.isEmpty() ? Set.of(RequestMethod.GET, RequestMethod.POST) : methods) {
                  found.add(new Endpoint(method.asHttpMethod(), path));
                }
              }
            });
    found.add(new Endpoint(HttpMethod.GET, "/mcp"));
    found.add(new Endpoint(HttpMethod.POST, "/mcp"));
    found.add(new Endpoint(HttpMethod.GET, "/actuator/info"));
    return found;
  }
}
