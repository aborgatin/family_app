package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The downloader's jobs (spec #235, ticket #268): a saved Link becomes one, and what the downloader
 * says of it shows on the Link. Who may call: {@link DownloaderAccessTest}.
 */
@SpringBootTest(
    properties = {
      "links.videos.max-size=5MB",
      "links.downloader.server-key=" + TestDownloader.KEY,
    })
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class, TestClock.Config.class})
@RecordApplicationEvents
class VideoDownloadsTest {

  private static final String DOWNLOADS = "/api/links/videos/downloads";
  private static final String FILM = "https://youtu.be/film";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryLargeFileStore files;
  @Autowired TestClock clock;
  @Autowired ApplicationEvents events;
  @Autowired Writes writes;
  @Autowired VideoDownloads downloads;
  @Autowired TransactionTemplate transaction;

  Browser anna;
  Browser boris;
  TestDownloader downloader;
  final UUID cinema = UUID.randomUUID();
  final UUID film = UUID.randomUUID();

  @BeforeEach
  void aFolder() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    downloader = TestDownloader.of(mvc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @AfterEach
  void nothingHooked() {
    files.reset();
  }

  // A job and its results

  @Test
  void aSavedLinkIsDownloadedAndKeptAsAnUploadedVideoIs() throws Exception {
    pushApplied(anna, link(film, cinema, FILM));
    long before = events.stream(LinkAdded.class).count();

    Map<String, Object> job = downloader.take();
    // The address and the limits, nothing about the Member, the Folder, the title or the note.
    assertThat(job)
        .containsOnlyKeys("id", "address", "maxSeconds", "maxBytes")
        .containsEntry("address", FILM)
        .containsEntry("maxSeconds", 600)
        .containsEntry("maxBytes", 5 * 1024 * 1024);
    String id = (String) job.get("id");
    assertThat(id).isNotEqualTo(film.toString());
    assertThat(state()).isNull(); // Not known to be a video yet.
    downloader.going(id, false).andExpect(status().isNoContent());
    assertThat(state()).isNull();

    downloader.going(id, true).andExpect(status().isNoContent());
    assertThat(state()).isEqualTo("DOWNLOADING");
    downloader.upload(id, VideoFiles.H264).andExpect(status().isNoContent());

    Map<String, Object> fields = SyncRequests.fields(boris, "link", film);
    assertThat(fields)
        .containsEntry("videoState", null)
        .containsEntry("videoSize", VideoFiles.H264.length)
        .containsEntry("creatorId", SyncRequests.memberId(anna));
    boris
        .get("/api/links/videos/" + fields.get("videoId"))
        .andExpect(status().isOk())
        .andExpect(content().bytes(VideoFiles.H264));
    assertThat(downloader.take()).isNull();
    // No news for anybody.
    assertThat(events.stream(LinkAdded.class).count()).isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource({
    "NOT_VIDEO, NOT_VIDEO",
    "LONG, LONG",
    "TOO_LARGE, TOO_LARGE",
    "FAILED, FAILED",
  })
  void whatTheDownloaderSaysShowsOnTheLinkAndEndsTheJob(String result, String state)
      throws Exception {
    String id = taken();

    downloader.result(id, result).andExpect(status().isNoContent());

    assertThat(state()).isEqualTo(state);
    clock.later(Duration.ofDays(30));
    assertThat(downloader.take()).isNull();
    assertThat(state()).isEqualTo(state);
  }

  @Test
  void aSiteTheServerDidNotReachIsTriedThreeTimesWithAWhileBetween() throws Exception {
    String first = taken();
    downloader.going(first, true);
    downloader.result(first, "NO_CONNECTION").andExpect(status().isNoContent());
    assertThat(state()).isEqualTo("DOWNLOADING");
    downloader.going(first, true).andExpect(status().isGone());
    assertThat(downloader.take()).isNull();
    clock.later(Duration.ofMinutes(10));

    downloader.result(downloader.takeId(), "NO_CONNECTION");
    clock.later(Duration.ofMinutes(20).minusSeconds(1));
    assertThat(downloader.take()).isNull();
    clock.later(Duration.ofSeconds(1));
    downloader.result(downloader.takeId(), "NO_CONNECTION");

    assertThat(state()).isEqualTo("FAILED");
    clock.later(Duration.ofDays(1));
    assertThat(downloader.take()).isNull();
  }

  @Test
  void aResultItDoesNotKnowIsRefused() throws Exception {
    downloader.result(taken(), "SOMETHING").andExpect(status().isBadRequest());
    assertThat(state()).isNull();
  }

  /** The app has the last word on a file: what an upload in the app refuses is refused here. */
  @Test
  void aFileTheAppDoesNotTakeEndsTheJob() throws Exception {
    downloader.upload(taken(), VideoFiles.h264(5 * 1024 * 1024)).andExpect(status().is(413));
    assertThat(state()).isEqualTo("TOO_LARGE");

    ask(film);
    downloader
        .upload(downloader.takeId(), VideoFiles.ofCodec("hev1"))
        .andExpect(status().isUnsupportedMediaType());
    assertThat(state()).isEqualTo("FAILED");
    awaitNoFiles();
  }

  @Test
  void everyLinkIsAJobWhateverWayItCameTheFirstSavedFirst() throws Exception {
    // Through an Assistant, and quietly: no LinkAdded, but a job.
    UUID borisId = UUID.fromString(SyncRequests.memberId(boris));
    Map<String, Object> fields = Map.of("folderId", cinema.toString(), "address", FILM);
    writes.pushQuietly(borisId, "Claude", List.of(Write.upsert("link", film, fields)));
    UUID second = UUID.randomUUID();
    clock.later(Duration.ofSeconds(1));
    pushApplied(anna, link(second, cinema, "https://vimeo.com/2"));

    assertThat(downloader.take()).containsEntry("address", FILM);
    assertThat(downloader.take()).containsEntry("address", "https://vimeo.com/2");
    assertThat(downloader.take()).isNull();
  }

  // The button

  @Test
  void theButtonLiftsTheTenMinutesButNotTheSize() throws Exception {
    downloader.result(taken(), "LONG");

    ask(film);

    assertThat(state()).isEqualTo("DOWNLOADING"); // Known to be a video.
    Map<String, Object> job = downloader.take();
    assertThat(job).containsEntry("maxSeconds", null).containsEntry("maxBytes", 5 * 1024 * 1024);
    // Trying again after a failure doesn't bring the ten minutes back.
    downloader.result((String) job.get("id"), "FAILED");
    ask(film);
    assertThat(state()).isEqualTo("CHECKING");
    assertThat(downloader.take()).containsEntry("maxSeconds", null);
  }

  @Test
  void tryingAgainKeepsTheTenMinutesWhenNobodyLiftedThem() throws Exception {
    downloader.result(taken(), "FAILED");

    ask(film);

    assertThat(downloader.take()).containsEntry("maxSeconds", 600);
  }

  @Test
  void askingTwiceIsAskingOnce() throws Exception {
    downloader.result(taken(), "LONG");
    ask(film);
    String id = downloader.takeId();

    boris
        .postJson(DOWNLOADS, "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isNoContent());

    assertThat(downloader.take()).isNull();
    downloader.upload(id, VideoFiles.H264).andExpect(status().isNoContent());
    assertThat(hasVideo()).isTrue();
  }

  @Test
  void onlyALinkTheMemberSeesWithoutAVideoCanBeAskedFor() throws Exception {
    UUID annasOwn = UUID.randomUUID();
    UUID secret = UUID.randomUUID();
    pushApplied(
        anna, folder(annasOwn, "Анино", "PRIVATE"), link(secret, annasOwn, "https://a.example/"));
    boris
        .postJson(DOWNLOADS, "{\"linkId\":\"%s\"}".formatted(secret))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.not_found"));
    anna.postJson(DOWNLOADS, "{}").andExpect(status().isBadRequest());

    pushApplied(anna, link(film, cinema, FILM));
    memberUploads().andExpect(status().isCreated());
    anna.postJson(DOWNLOADS, "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("link.video_exists"));
  }

  @Test
  void aRemovedVideoIsNotDownloadedAgainByItself() throws Exception {
    downloader.upload(taken(), VideoFiles.H264);
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"videoId\":null}"));

    assertThat(state()).isNull();
    assertThat(downloader.take()).isNull();

    ask(film);
    assertThat(state()).isEqualTo("CHECKING");
    assertThat(downloader.take()).containsEntry("address", FILM);
  }

  /** The Member's own video took the job's place; removing it doesn't wake the job up. */
  @Test
  void aVideoTheMemberPutAndRemovedLeavesNoJobBehind() throws Exception {
    pushApplied(anna, link(film, cinema, FILM));
    memberUploads().andExpect(status().isCreated());
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"videoId\":null}"));

    assertThat(downloader.take()).isNull();
  }

  // Lost jobs

  @Test
  void aJobNotFinishedIsTakenAgainAndTheFirstTakersResultCountsNoMore() throws Exception {
    String first = taken();
    downloader.going(first, true);
    clock.later(Duration.ofMinutes(9));
    assertThat(downloader.take()).isNull();
    downloader.going(first, true).andExpect(status().isNoContent()); // Ten minutes from here.
    clock.later(Duration.ofMinutes(9));
    assertThat(downloader.take()).isNull();
    clock.later(Duration.ofMinutes(1));

    downloader.going(first, true).andExpect(status().isGone());
    String second = downloader.takeId();

    assertThat(second).isNotEqualTo(first);
    assertThat(state()).isEqualTo("DOWNLOADING");
    downloader.result(first, "FAILED").andExpect(status().isNoContent());
    downloader.upload(first, VideoFiles.HEVC).andExpect(status().isGone());
    assertThat(state()).isEqualTo("DOWNLOADING");
    assertThat(hasVideo()).isFalse();
    downloader.upload(second, VideoFiles.H264).andExpect(status().isNoContent());
    // And twice.
    String kept = (String) SyncRequests.fields(anna, "link", film).get("videoId");
    downloader.upload(second, VideoFiles.H264).andExpect(status().isGone());
    downloader.result(second, "FAILED").andExpect(status().isNoContent());
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("videoId", kept)
        .containsEntry("videoState", null);
    LockWaits.waitUntil(() -> files.keys().size() == 1);
    assertThat(files.keys()).containsExactly("links/" + kept);
  }

  @Test
  void aResultAfterTheJobRanOutChangesNothingEvenWhenNobodyTookItSince() throws Exception {
    String id = taken();
    clock.later(Duration.ofMinutes(10));

    downloader.result(id, "FAILED").andExpect(status().isNoContent());
    downloader.upload(id, VideoFiles.H264).andExpect(status().isGone());

    assertThat(state()).isNull();
    assertThat(hasVideo()).isFalse();
    assertThat(downloader.take()).isNotNull();
  }

  /** While one is taking a job, another asking at that moment doesn't get the same one. */
  @Test
  void aJobIsNotTakenTwiceAtOnce() throws Exception {
    pushApplied(anna, link(film, cinema, FILM));
    try (ExecutorService second = Executors.newSingleThreadExecutor()) {
      Future<Map<String, Object>> other =
          transaction.execute(
              status -> {
                jdbc.queryForList("SELECT link_id FROM video_download FOR UPDATE");
                Future<Map<String, Object>> taking = second.submit(downloader::take);
                try {
                  LockWaits.waitUntil(
                      () -> taking.isDone() || LockWaits.transactionsWaitingOnALock(jdbc) > 0);
                } catch (InterruptedException e) {
                  throw new IllegalStateException(e);
                }
                return taking;
              });
      assertThat(other.get()).isNull();
    }
  }

  @Test
  void aJobLostThreeTimesHasFailed() throws Exception {
    taken();
    for (int i = 0; i < 2; i++) {
      clock.later(Duration.ofMinutes(10));
      assertThat(downloader.take()).isNotNull();
      assertThat(state()).isNull();
    }
    clock.later(Duration.ofMinutes(10));

    assertThat(downloader.take()).isNull();
    assertThat(state()).isEqualTo("FAILED");
  }

  /** A downloader that says "still going" for ever. */
  @Test
  void aJobTakesThreeHoursAtMost() throws Exception {
    String id = taken();
    for (int i = 0; i < 20; i++) {
      downloader.going(id, true).andExpect(status().isNoContent());
      clock.later(Duration.ofMinutes(9));
    }

    downloader.going(id, true).andExpect(status().isGone());
    assertThat(downloader.take()).isNotNull();
  }

  /** The downloader was turned off: what shows as under way doesn't stay so for ever. */
  @Test
  void aJobNobodyFinishesInADayHasFailed() throws Exception {
    UUID waiting = UUID.randomUUID();
    downloader.going(taken(), true);
    pushApplied(anna, link(waiting, cinema, "https://vimeo.com/2"));
    clock.later(Duration.ofHours(23));
    downloads.endLost();
    assertThat(state()).isEqualTo("DOWNLOADING");
    clock.later(Duration.ofHours(1));

    downloads.endLost(); // What the app does by itself every few minutes.

    assertThat(state()).isEqualTo("FAILED");
    // One never taken shows nothing, and waits for the downloader however long.
    assertThat(downloader.take()).containsEntry("address", "https://vimeo.com/2");
  }

  /** The operator took the home key away (#269): what waited for home has failed. */
  @Test
  void aJobThatWaitsForAHomeDownloaderThereIsNoMoreHasFailed() throws Exception {
    pushApplied(anna, link(film, cinema, FILM));
    jdbc.update("UPDATE video_download SET for_home = TRUE");

    downloads.endLost();

    assertThat(state()).isEqualTo("FAILED");
  }

  // What changes while a job runs

  @Test
  void aLinkDeletedMeanwhileThrowsTheResultAway() throws Exception {
    String id = taken();
    files.onceWhileWriting(() -> pushApplied(anna, SyncRequests.delete("link", film)));
    downloader.upload(id, VideoFiles.H264).andExpect(status().isGone());
    awaitNoFiles();
    downloader.going(id, true).andExpect(status().isGone());
    assertThat(downloader.take()).isNull();
  }

  @Test
  void aFolderDeletedMeanwhileThrowsTheResultAway() throws Exception {
    String id = taken();
    UUID other = UUID.randomUUID();
    pushApplied(anna, link(other, cinema, "https://vimeo.com/2"));
    files.onceWhileWriting(() -> pushApplied(anna, SyncRequests.delete("folder", cinema)));
    downloader.upload(id, VideoFiles.H264).andExpect(status().isGone());
    awaitNoFiles();
    assertThat(downloader.take()).isNull();
  }

  @Test
  void aLinkMovedMeanwhileGetsItsVideoWhereItIsNow() throws Exception {
    String id = taken();
    UUID trips = UUID.randomUUID();
    pushApplied(anna, folder(trips, "Поездки", "SHARED"));
    files.onceWhileWriting(
        () ->
            pushApplied(
                boris, SyncRequests.upsert("link", film, "{\"folderId\":\"" + trips + "\"}")));
    downloader.upload(id, VideoFiles.H264).andExpect(status().isNoContent());

    assertThat(hasVideo()).isTrue();
    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("folderId", trips.toString());
  }

  @Test
  void aDownloadIsNoSavingSoTheLastUsedFolderStays() throws Exception {
    String id = taken();
    UUID trips = UUID.randomUUID();
    pushApplied(anna, folder(trips, "Поездки", "SHARED"));
    pushApplied(anna, link(UUID.randomUUID(), trips, "https://vimeo.com/2"));

    downloader.going(id, true);
    downloader.upload(id, VideoFiles.H264).andExpect(status().isNoContent());

    assertThat(SyncRequests.changes(anna, "last_folder").get(0))
        .extracting(SyncRequests::fieldsOf)
        .isEqualTo(Map.of("folderId", trips.toString()));
  }

  @Test
  void aVideoTheMemberPutMeanwhileStays() throws Exception {
    String id = taken();
    downloader.going(id, true);
    memberUploads().andExpect(status().isCreated());
    String theirs = (String) SyncRequests.fields(anna, "link", film).get("videoId");

    assertThat(state()).isNull();
    downloader.going(id, true).andExpect(status().isGone());
    downloader.upload(id, VideoFiles.H264).andExpect(status().isGone());
    downloader.result(id, "FAILED");

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("videoId", theirs)
        .containsEntry("videoState", null);
    LockWaits.waitUntil(() -> files.keys().size() == 1);
  }

  @Test
  void aChangedAddressIsTriedAnew() throws Exception {
    String old = taken();
    downloader.going(old, true);

    pushApplied(
        boris, SyncRequests.upsert("link", film, "{\"address\":\"https://vimeo.com/other\"}"));

    assertThat(state()).isNull();
    downloader.result(old, "FAILED");
    assertThat(state()).isNull();
    Map<String, Object> job = downloader.take();
    assertThat(job).containsEntry("address", "https://vimeo.com/other");
    downloader.result((String) job.get("id"), "NOT_VIDEO");
    // The same address again, or another field, is no change.
    pushApplied(
        boris,
        SyncRequests.upsert(
            "link", film, "{\"address\":\"https://vimeo.com/other\",\"title\":\"А\"}"));
    assertThat(downloader.take()).isNull();
    assertThat(state()).isEqualTo("NOT_VIDEO");
  }

  @Test
  void aChangedAddressOfALinkWithAVideoIsNoJob() throws Exception {
    downloader.upload(taken(), VideoFiles.H264);

    pushApplied(anna, SyncRequests.upsert("link", film, "{\"address\":\"https://vimeo.com/2\"}"));

    assertThat(downloader.take()).isNull();
  }

  // Uploads

  /** The downloader's upload takes none of the Members' places, and has one of its own. */
  @Test
  void aDownloadTakesNoPlaceOfAMembersUpload() throws Exception {
    String id = taken();
    AtomicBoolean ran = new AtomicBoolean();
    files.onceWhileWriting(
        () -> {
          for (Browser member : List.of(anna, anna, boris)) {
            nestedUploads.add(member);
          }
          startNested(0);
          ran.set(true);
        });

    downloader.upload(id, VideoFiles.H264).andExpect(status().isNoContent());

    assertThat(ran).isTrue();
    assertThat(nestedStatuses).containsExactly(201, 201, 201);
  }

  private final List<Browser> nestedUploads = new ArrayList<>();
  private final List<Integer> nestedStatuses = new ArrayList<>();

  /** Uploads within each other, so that all of them run at once. */
  private void startNested(int index) throws Exception {
    if (index == nestedUploads.size()) {
      downloader
          .upload(idOfAnotherJob(), VideoFiles.H264)
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("link.video_busy"));
      return;
    }
    files.onceWhileWriting(() -> startNested(index + 1));
    nestedStatuses.add(
        0,
        nestedUploads
            .get(index)
            .postBytes(
                "/api/links/videos",
                VideoFiles.FORM,
                VideoFiles.form(
                    Map.of("linkId", UUID.randomUUID().toString(), "folderId", cinema.toString()),
                    VideoFiles.H264))
            .andReturn()
            .getResponse()
            .getStatus());
  }

  private String idOfAnotherJob() throws Exception {
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://vimeo.com/2"));
    return downloader.takeId();
  }

  // Helpers

  /** Saves the film and has the downloader take it. */
  private String taken() throws Exception {
    pushApplied(anna, link(film, cinema, FILM));
    return downloader.takeId();
  }

  private void ask(UUID linkId) throws Exception {
    anna.postJson(DOWNLOADS, "{\"linkId\":\"%s\"}".formatted(linkId))
        .andExpect(status().isNoContent());
  }

  private Object state() throws Exception {
    Map<String, Object> fields = SyncRequests.fields(boris, "link", film);
    assertThat(fields).containsKey("videoState");
    return fields.get("videoState");
  }

  private boolean hasVideo() throws Exception {
    return SyncRequests.fields(anna, "link", film).get("videoId") != null;
  }

  private ResultActions memberUploads() throws Exception {
    return anna.postBytes(
        "/api/links/videos",
        VideoFiles.FORM,
        VideoFiles.form(Map.of("linkId", film.toString()), VideoFiles.HEVC));
  }

  private void awaitNoFiles() throws Exception {
    LockWaits.waitUntil(() -> files.keys().isEmpty());
    assertThat(files.keys()).isEmpty();
  }
}
