package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * With a home downloader set up (spec #235, ticket #269), what the server's couldn't get waits for
 * it. Without one: {@link VideoDownloadsTest}.
 */
@SpringBootTest(
    properties = {
      "links.videos.max-size=5MB",
      "links.downloader.server-key=" + TestDownloader.KEY,
      "links.downloader.home-key=" + TestDownloader.HOME_KEY,
    })
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class, TestClock.Config.class})
class HomeDownloaderTest {

  private static final String FILM = "https://youtu.be/film";
  private static final String WAITING = "WAITING_FOR_HOME";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryLargeFileStore files;
  @Autowired TestClock clock;
  @Autowired VideoDownloads downloads;

  Browser anna;
  TestDownloader server;
  TestDownloader home;
  final UUID cinema = UUID.randomUUID();
  final UUID film = UUID.randomUUID();

  @BeforeEach
  void aSavedLink() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    server = TestDownloader.of(mvc);
    home = TestDownloader.atHome(mvc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"), link(film, cinema, FILM));
  }

  @AfterEach
  void nothingHooked() {
    files.reset();
  }

  @Test
  void whatTheServerIsRefusedIsFinishedAtHome() throws Exception {
    assertThat(home.take()).isNull(); // The server's tries first.
    String refused = server.takeId();
    server.going(refused, true);
    server.result(refused, "FAILED").andExpect(status().isNoContent());

    assertThat(state()).isEqualTo(WAITING);
    assertThat(server.take()).isNull();
    Map<String, Object> job = home.take();
    assertThat(job).containsEntry("address", FILM).containsEntry("maxSeconds", 600);
    String id = (String) job.get("id");
    home.going(id, false).andExpect(status().isNoContent());
    assertThat(state()).isEqualTo(WAITING);
    home.going(id, true).andExpect(status().isNoContent());
    assertThat(state()).isEqualTo("DOWNLOADING");
    home.upload(id, VideoFiles.H264).andExpect(status().isNoContent());

    assertThat(state()).isNull();
    assertThat(fields().get("videoId")).isNotNull();
    assertThat(home.take()).isNull();
  }

  @Test
  void refusedByBothItHasFailedAndTryingAgainStartsFromTheServer() throws Exception {
    server.result(server.takeId(), "FAILED");
    home.result(home.takeId(), "FAILED").andExpect(status().isNoContent());

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.take()).isNull();
    assertThat(server.take()).isNull();

    ask();
    assertThat(state()).isEqualTo("CHECKING");
    assertThat(home.take()).isNull();
    server.result(server.takeId(), "FAILED");
    assertThat(home.take()).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"TOO_LARGE", "NOT_VIDEO", "LONG"})
  void whatIsKnownOfTheVideoIsFinalAndNotSentHome(String result) throws Exception {
    server.result(server.takeId(), result);

    assertThat(state()).isEqualTo(result);
    assertThat(home.take()).isNull();
  }

  @Test
  void aLongOneGoesHomeOnlyOnceAskedFor() throws Exception {
    server.result(server.takeId(), "LONG");
    ask();
    server.result(server.takeId(), "FAILED");

    assertThat(home.take()).containsEntry("maxSeconds", null);
  }

  /** The server didn't learn how long it is; asked for, it starts from the server again. */
  @Test
  void oneFoundLongAtHomeWaitsToBeAskedForToo() throws Exception {
    server.result(server.takeId(), "FAILED");
    home.result(home.takeId(), "LONG");

    assertThat(state()).isEqualTo("LONG");
    ask();
    assertThat(home.take()).isNull();
    assertThat(server.take()).containsEntry("maxSeconds", null);
  }

  @Test
  void askingWhileItWaitsForHomeChangesNothing() throws Exception {
    server.result(server.takeId(), "FAILED");

    ask();

    assertThat(state()).isEqualTo(WAITING);
    assertThat(server.take()).isNull();
    assertThat(home.take()).isNotNull();
  }

  @Test
  void whatTheServerLostThreeTimesWaitsForHomeToo() throws Exception {
    for (int i = 0; i < 3; i++) {
      server.takeId();
      clock.later(Duration.ofMinutes(10));
    }

    assertThat(server.take()).isNull();
    assertThat(state()).isEqualTo(WAITING);
    assertThat(home.take()).isNotNull();
  }

  // No connection to the site

  @Test
  void aSiteNotReachedFromHomeIsTriedAgainThereAfterAWhile() throws Exception {
    server.result(server.takeId(), "FAILED");
    String cutOff = home.takeId();
    home.going(cutOff, true);
    home.result(cutOff, "NO_CONNECTION").andExpect(status().isNoContent());

    assertThat(state()).isEqualTo(WAITING);
    home.going(cutOff, true).andExpect(status().isGone());
    assertThat(home.take()).isNull(); // Not at once: the downloader asks every few seconds.
    clock.later(Duration.ofMinutes(10).minusSeconds(1));
    assertThat(home.take()).isNull();
    clock.later(Duration.ofSeconds(1));
    assertThat(server.take()).isNull();
    home.upload(home.takeId(), VideoFiles.H264).andExpect(status().isNoContent());
    assertThat(fields().get("videoId")).isNotNull();
  }

  @Test
  void aSiteNeverReachedFromHomeHasFailedAfterTwentyTries() throws Exception {
    server.result(server.takeId(), "FAILED");
    for (int tried = 1; tried <= 20; tried++) {
      assertThat(state()).isEqualTo(WAITING);
      home.result(home.takeId(), "NO_CONNECTION");
      assertThat(home.take()).isNull();
      clock.later(Duration.ofMinutes(10L * tried)); // Each wait is longer.
    }

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.take()).isNull();
  }

  @Test
  void aSiteNotReachedFromHomeWaitsNoLongerThanSevenDays() throws Exception {
    server.result(server.takeId(), "FAILED");
    home.result(home.takeId(), "NO_CONNECTION");
    clock.later(Duration.ofDays(7));

    downloads.endLost();

    assertThat(state()).isEqualTo("FAILED");
  }

  @Test
  void whatTheServerReachedInNoneOfThreeTriesGoesHome() throws Exception {
    for (int tried = 1; tried <= 3; tried++) {
      assertThat(home.take()).isNull();
      server.result(server.takeId(), "NO_CONNECTION");
      assertThat(server.take()).isNull();
      if (tried < 3) {
        assertThat(state()).isNotEqualTo(WAITING);
        clock.later(Duration.ofMinutes(10L * tried));
      }
    }

    assertThat(state()).isEqualTo(WAITING);
    assertThat(home.take()).isNotNull(); // The server's wait is not home's.
  }

  // The Mac asleep

  @Test
  void aJobTheMacFellAsleepOverWaitsForHomeAgainAndIsFinishedLater() throws Exception {
    server.result(server.takeId(), "FAILED");
    // More often than the server may lose one: a laptop is closed many times.
    for (int i = 0; i < 5; i++) {
      String lost = home.takeId();
      home.going(lost, true);
      assertThat(state()).isEqualTo("DOWNLOADING");
      clock.later(Duration.ofHours(20));
      downloads.endLost(); // What the app does by itself every few minutes.
      assertThat(state()).isEqualTo(WAITING);
      home.going(lost, true).andExpect(status().isGone());
      home.result(lost, "FAILED").andExpect(status().isNoContent());
      assertThat(state()).isEqualTo(WAITING);
    }
    assertThat(server.take()).isNull();

    home.upload(home.takeId(), VideoFiles.H264).andExpect(status().isNoContent());
    assertThat(fields().get("videoId")).isNotNull();
  }

  @Test
  void twoWeeksAsleepBreakNothing() throws Exception {
    server.result(server.takeId(), "FAILED");
    String old = home.takeId();
    home.going(old, true);
    clock.later(Duration.ofDays(14));
    downloads.endLost();
    assertThat(state()).isEqualTo("FAILED");

    home.going(old, true).andExpect(status().isGone());
    home.upload(old, VideoFiles.H264).andExpect(status().isGone());
    home.result(old, "NOT_VIDEO").andExpect(status().isNoContent());
    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.take()).isNull();
  }

  @Test
  void whatNobodyAtHomeTookForSevenDaysHasFailed() throws Exception {
    clock.later(Duration.ofDays(3)); // Not waiting for home yet.
    server.result(server.takeId(), "FAILED");
    clock.later(Duration.ofDays(7).minusSeconds(1));
    downloads.endLost();
    assertThat(state()).isEqualTo(WAITING);
    clock.later(Duration.ofSeconds(1));

    downloads.endLost();

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.take()).isNull();
  }

  /** Taken on the seventh day and lost: the seven days are those in which nobody takes it. */
  @Test
  void whatTheMacTookLateHasSevenDaysMore() throws Exception {
    server.result(server.takeId(), "FAILED");
    clock.later(Duration.ofDays(6));
    home.takeId();
    clock.later(Duration.ofDays(7).minusSeconds(1));
    downloads.endLost();
    assertThat(state()).isEqualTo(WAITING);
    clock.later(Duration.ofSeconds(1));
    downloads.endLost();
    assertThat(state()).isEqualTo("FAILED");
  }

  // What changes while it waits

  @Test
  void aLinkDeletedWhileItWaitsOrIsDownloadedAtHomeLeavesNothing() throws Exception {
    server.result(server.takeId(), "FAILED");
    String homes = home.takeId();
    pushApplied(anna, SyncRequests.delete("link", film));

    home.going(homes, true).andExpect(status().isGone());
    home.upload(homes, VideoFiles.H264).andExpect(status().isGone());
    assertThat(home.take()).isNull();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM video_download", Integer.class)).isZero();
  }

  @Test
  void anotherAddressWhileItWaitsStartsFromTheServer() throws Exception {
    server.result(server.takeId(), "FAILED");
    String homes = home.takeId();
    pushApplied(anna, link(film, cinema, "https://vimeo.com/2"));

    assertThat(state()).isNull();
    home.upload(homes, VideoFiles.H264).andExpect(status().isGone());
    home.result(homes, "FAILED");
    assertThat(home.take()).isNull();
    assertThat(server.take()).containsEntry("address", "https://vimeo.com/2");
  }

  // Each with its own key

  @Test
  void neitherDownloaderCanSpeakForTheOthersJob() throws Exception {
    String servers = server.takeId();
    home.going(servers, true).andExpect(status().isGone());
    home.upload(servers, VideoFiles.H264).andExpect(status().isGone());
    home.result(servers, "NOT_VIDEO");
    assertThat(state()).isNull();

    server.result(servers, "FAILED");
    String homes = home.takeId();
    server.going(homes, true).andExpect(status().isGone());
    server.upload(homes, VideoFiles.H264).andExpect(status().isGone());
    server.result(homes, "NOT_VIDEO");
    assertThat(state()).isEqualTo(WAITING);
  }

  @Test
  void theHomeKeyOpensNothingElse() throws Exception {
    for (String path : new String[] {"/api/sync/pull?since=0", "/api/shortcut/folders", "/mcp"}) {
      home.send(MockMvcRequestBuilders.get(path)).andExpect(status().isUnauthorized());
    }
  }

  /** A slow line at home takes hours for an upload. */
  @Test
  void anUploadFromHomeDoesNotHoldUpTheServers() throws Exception {
    server.result(server.takeId(), "FAILED");
    String homes = home.takeId();
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://vimeo.com/2"));
    String servers = server.takeId();
    AtomicBoolean uploaded = new AtomicBoolean();
    files.onceWhileWriting(
        () -> {
          server.upload(servers, VideoFiles.H264).andExpect(status().isNoContent());
          uploaded.set(true);
        });

    home.upload(homes, VideoFiles.H264).andExpect(status().isNoContent());

    assertThat(uploaded).isTrue();
  }

  private void ask() throws Exception {
    anna.postJson("/api/links/videos/downloads", "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isNoContent());
  }

  private Map<String, Object> fields() throws Exception {
    return SyncRequests.fields(anna, "link", film);
  }

  private Object state() throws Exception {
    return fields().get("videoState");
  }
}
