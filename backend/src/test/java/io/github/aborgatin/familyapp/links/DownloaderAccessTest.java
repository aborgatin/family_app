package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import jakarta.servlet.http.Cookie;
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
 * Who may call the downloader's endpoints, and that its key opens nothing else (spec #235, ticket
 * #268); as {@link ShortcutAccessTest}. The context is {@link VideoDownloadsTest}'s.
 */
@SpringBootTest(
    properties = {
      "links.videos.max-size=5MB",
      "links.downloader.server-key=" + TestDownloader.KEY,
    })
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class, TestClock.Config.class})
@ExtendWith(OutputCaptureExtension.class)
class DownloaderAccessTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping endpoints;

  Browser anna;
  final UUID film = UUID.randomUUID();

  @BeforeEach
  void aLinkToDownload() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    UUID cinema = UUID.randomUUID();
    pushApplied(
        anna, folder(cinema, "Кино", "SHARED"), link(film, cinema, "https://youtu.be/film"));
  }

  @Test
  void onlyTheKeyTakesAJob() throws Exception {
    // Anna's session with its CSRF token, a Shortcut key, wrong keys, an empty one.
    anna.postJson(TestDownloader.JOBS, "{}")
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
        .andExpect(jsonPath("$.code").value("downloader_key.invalid"));
    String shortcutKey = ShortcutPhone.newKey(anna, "iPhone").key();
    for (String wrong :
        List.of(shortcutKey, TestDownloader.KEY + "x", TestDownloader.KEY.substring(1), "")) {
      TestDownloader.with(mvc, wrong)
          .send(MockMvcRequestBuilders.post(TestDownloader.JOBS))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("downloader_key.invalid"));
    }

    assertThat(TestDownloader.of(mvc).take()).containsEntry("address", "https://youtu.be/film");
  }

  /** As a stranger's, every answer the same: also from the Shortcut's endpoints and Assistants'. */
  @Test
  void withTheKeyEveryOtherEndpointAnswersAsToSomeoneNotLoggedIn() throws Exception {
    TestDownloader downloader = TestDownloader.of(mvc);
    String token = csrfToken();
    List<String> compared = new ArrayList<>();
    for (Endpoint endpoint : everyOtherEndpoint()) {
      MockHttpServletResponse anonymous =
          new TestDownloader(mvc, "nobody", downloader.ip())
              .send(endpoint.request(token))
              .andReturn()
              .getResponse();
      MockHttpServletResponse withKey =
          downloader.send(endpoint.request(token)).andReturn().getResponse();

      assertThat(withKey.getStatus()).as(endpoint.toString()).isEqualTo(anonymous.getStatus());
      assertThat(withKey.getContentAsString())
          .as(endpoint.toString())
          .isEqualTo(anonymous.getContentAsString());
      compared.add(endpoint.toString());
    }

    assertThat(compared)
        .contains(
            "POST /mcp",
            "GET /api/sync/pull",
            "POST /api/links/videos",
            "POST /api/links/videos/downloads",
            "GET /api/shortcut/folders")
        .hasSizeGreaterThan(30);
    for (String path : List.of("/api/sync/pull?since=0", "/api/shortcut/folders", "/mcp")) {
      downloader.send(MockMvcRequestBuilders.get(path)).andExpect(status().isUnauthorized());
    }
  }

  @Test
  void neitherTheKeyNorTheAddressIsLogged(CapturedOutput output) throws Exception {
    TestDownloader downloader = TestDownloader.of(mvc);
    String id = downloader.takeId();
    downloader.going(id, true);
    downloader.upload(id, new byte[10]);
    downloader.send(MockMvcRequestBuilders.get("/api/downloader/other"));

    assertThat(output).doesNotContain(TestDownloader.KEY).doesNotContain("youtu.be");
  }

  private String csrfToken() throws Exception {
    Browser stranger = new Browser(mvc);
    stranger.openApp();
    return stranger.cookie("XSRF-TOKEN");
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

  private List<Endpoint> everyOtherEndpoint() {
    List<Endpoint> found = new ArrayList<>();
    endpoints
        .getHandlerMethods()
        .forEach(
            (mapping, handler) -> {
              Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
              for (String pattern : mapping.getPatternValues()) {
                // Spring's error page is no endpoint: it answers the time.
                if (pattern.startsWith("/api/downloader/") || pattern.equals("/error")) {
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
    return found;
  }
}
