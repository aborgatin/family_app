package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.links.downloader.DownloaderKeys;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Without a key the downloader is off (ticket #268): no jobs, no states, nothing to ask for. This
 * is how every other test's app runs too.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class DownloaderOffTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void anEmptyFamily() {
    FreshInstallation.reset(jdbc);
  }

  @Test
  void withoutAKeyThereAreNoJobsNoStatesAndNothingToAskFor() throws Exception {
    var anna = SyncRequests.bootstrapAnna(mvc);
    UUID cinema = UUID.randomUUID();
    UUID film = UUID.randomUUID();
    pushApplied(
        anna, folder(cinema, "Кино", "SHARED"), link(film, cinema, "https://youtu.be/film"));

    anna.get("/api/links/videos").andExpect(jsonPath("$.downloads").value(false));
    anna.postJson("/api/links/videos/downloads", "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("link.downloads_off"));
    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("videoState", null);
    // No key opens it, a blank one neither.
    for (String key : new String[] {"", " ", TestDownloader.KEY}) {
      TestDownloader.with(mvc, key)
          .send(MockMvcRequestBuilders.post(TestDownloader.JOBS))
          .andExpect(status().isUnauthorized());
    }
    assertThat(jdbc.queryForObject("SELECT count(*) FROM video_download", Integer.class)).isZero();
  }

  /** Links saved before the downloader was set up wait for «Скачать»; a restart forgets no job. */
  @Test
  void setUpLaterItLeavesTheOldLinksAloneAndARestartKeepsItsJobs() throws Exception {
    var postgres = PostgresTestcontainer.newDatabase();
    String key = "--links.downloader.server-key=" + TestDownloader.KEY;
    HttpDevice anna = new HttpDevice();
    UUID cinema = UUID.randomUUID();
    try (var app = HttpDevice.startApp(postgres)) {
      anna.at(app);
      anna.send("GET", "/api/auth/session", null);
      anna.send(
          "POST",
          "/api/auth/bootstrap",
          """
          {"email":"anna@example.com","password":"secret123","displayName":"Анна",
           "grammaticalGender":"FEMININE"}
          """);
      push(anna, folder(cinema, "Кино", "SHARED"), saved(cinema, "https://youtu.be/old"));
    }
    try (var app = HttpDevice.startApp(postgres, List.of(key))) {
      anna.at(app);
      assertThat(
              JsonPath.<Boolean>read(
                  anna.send("GET", "/api/links/videos", null).body(), "$.downloads"))
          .isTrue();
      push(anna, saved(cinema, "https://youtu.be/new"), saved(cinema, "https://youtu.be/newer"));
      assertThat(jobAddress(app)).isEqualTo("https://youtu.be/new");
    }
    try (var app = HttpDevice.startApp(postgres, List.of(key))) {
      anna.at(app);
      assertThat(jobAddress(app)).isEqualTo("https://youtu.be/newer");
      assertThat(jobAddress(app)).isNull();
    }
  }

  @Test
  void aKeyTooShortToBeSafeStopsTheAppNamingIt() {
    assertThatThrownBy(() -> new DownloaderKeys("change-me", ""))
        .hasMessageContaining("DOWNLOADER_SERVER_KEY")
        .hasMessageNotContaining("change-me");
  }

  @Test
  void theHomeKeyIsCheckedAsTheServersAndIsAnother() {
    assertThatThrownBy(() -> new DownloaderKeys(TestDownloader.KEY, "change-me"))
        .hasMessageContaining("DOWNLOADER_HOME_KEY")
        .hasMessageNotContaining("change-me");
    assertThatThrownBy(() -> new DownloaderKeys(TestDownloader.KEY, TestDownloader.KEY))
        .hasMessageContaining("DOWNLOADER_HOME_KEY")
        .hasMessageNotContaining(TestDownloader.KEY);
  }

  /** The server's always tries first, so a home key alone turns nothing on. */
  @Test
  void aHomeKeyAloneIsOff() {
    DownloaderKeys keys = new DownloaderKeys("", TestDownloader.HOME_KEY);
    assertThat(keys.enabled()).isFalse();
    assertThat(keys.home()).isFalse();
  }

  private static String saved(UUID folder, String address) {
    return link(UUID.randomUUID(), folder, address);
  }

  private static void push(HttpDevice device, String... operations) throws Exception {
    device.send("GET", "/api/auth/session", null);
    String body =
        device
            .send(
                "POST", "/api/sync/push", "{\"operations\":[" + String.join(",", operations) + "]}")
            .body();
    assertThat(body).contains("applied").doesNotContain("rejected").doesNotContain("ignored");
  }

  private static String jobAddress(ConfigurableApplicationContext app) throws Exception {
    String port = app.getEnvironment().getProperty("local.server.port");
    HttpRequest take =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + TestDownloader.JOBS))
            .header("Authorization", "Bearer " + TestDownloader.KEY)
            .POST(BodyPublishers.noBody())
            .build();
    String body = HttpClient.newHttpClient().send(take, BodyHandlers.ofString()).body();
    return body.isEmpty() ? null : JsonPath.read(body, "$.address");
  }
}
