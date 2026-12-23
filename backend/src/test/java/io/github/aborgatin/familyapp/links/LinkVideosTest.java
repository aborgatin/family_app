package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore.Read;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Kept videos (spec #235, ticket #267, ADR-0015) uploaded in the app, played and deleted: {@code
 * /api/links/videos} and the sync push and pull. How they are encrypted: {@code
 * files.LargeEncryptedFilesTest}; uploads over a real connection: {@link LinkVideosOverHttpTest}.
 */
@SpringBootTest(properties = "links.videos.max-size=5MB")
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class, TestClock.Config.class})
@RecordApplicationEvents
class LinkVideosTest {

  private static final String VIDEOS = "/api/links/videos";
  private static final int CHUNK = 1024 * 1024;

  /** Every header of a video played whole; the cookie is the session's, as on any answer. */
  private static final List<String> HEADERS =
      List.of(
          "Content-Type",
          "Content-Length",
          "Accept-Ranges",
          "Cache-Control",
          "X-Content-Type-Options",
          "X-XSS-Protection",
          "X-Frame-Options",
          "Set-Cookie");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryLargeFileStore files;
  @Autowired TestClock clock;
  @Autowired ApplicationEvents events;
  @Autowired Links links;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID film = UUID.randomUUID();

  @BeforeEach
  void foldersAndALink() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(
        anna,
        folder(cinema, "Кино", "SHARED"),
        folder(annasOwn, "Анино", "PRIVATE"),
        link(film, cinema, "https://example.com/film"));
  }

  @AfterEach
  void nothingHooked() {
    files.reset();
  }

  // Uploading

  @Test
  void aVideoPutOnALinkIsKeptWithItAndPlaysForBothMembers() throws Exception {
    onto(boris, film, VideoFiles.H264).andExpect(status().isCreated());

    Map<String, Object> fields = SyncRequests.fields(anna, "link", film);
    assertThat(fields)
        .containsEntry("videoSize", VideoFiles.H264.length)
        .containsEntry("address", "https://example.com/film")
        .containsEntry("creatorId", SyncRequests.memberId(anna));
    MockHttpServletResponse played = play(anna, video(film));
    assertThat(played.getStatus()).isEqualTo(200);
    assertThat(played.getContentAsByteArray()).isEqualTo(VideoFiles.H264);
    // Only what is encrypted is stored, and a video on an existing Link is no news.
    assertThat(files.keys()).containsExactly("links/" + video(film));
    assertThat(files.object("links/" + video(film)).orElseThrow())
        .hasSize(VideoFiles.H264.length + 28);
    assertThat(events.stream(LinkAdded.class)).hasSize(1); // The Link's own, in the set-up.
  }

  @Test
  void aVideoSavedAsALinkIsTheMembersOwnLinkWithoutAnAddress() throws Exception {
    UUID video = UUID.randomUUID();
    asLink(anna, video, cinema, Map.of("title", " Утренник ", "note", ""), VideoFiles.HEVC)
        .andExpect(status().isCreated());

    assertThat(SyncRequests.fields(boris, "link", video))
        .containsEntry("folderId", cinema.toString())
        .containsEntry("address", null)
        .containsEntry("title", "Утренник")
        .containsEntry("note", null)
        .containsEntry("creatorId", SyncRequests.memberId(anna))
        .containsEntry("videoSize", VideoFiles.HEVC.length);
    assertThat(play(boris, video(video)).getHeaders("Content-Type"))
        .containsExactly("video/quicktime");
    assertThat(SyncRequests.changes(anna, "last_folder").get(0))
        .extracting(SyncRequests::fieldsOf)
        .isEqualTo(Map.of("folderId", cinema.toString()));
    assertThat(events.stream(LinkAdded.class).filter(added -> added.linkId().equals(video)))
        .containsExactly(
            new LinkAdded(cinema, video, UUID.fromString(SyncRequests.memberId(anna)), null));
    // No page to read.
    assertThat(jdbc.queryForList("SELECT link_id FROM pending_link_preview", UUID.class))
        .containsExactly(film);
  }

  @Test
  void withoutATitleItHasANameForOtherModules() throws Exception {
    UUID video = UUID.randomUUID();
    UUID annaId = UUID.fromString(SyncRequests.memberId(anna));
    asLink(anna, video, cinema, Map.of(), VideoFiles.H264).andExpect(status().isCreated());

    SavedLink saved = links.link(video, annaId).orElseThrow();
    assertThat(saved.shownName()).isEqualTo("Видео");
    assertThat(saved.address()).isNull();
    assertThat(links.search(annaId, "видео")).extracting(SavedLink::id).containsExactly(video);
    pushApplied(anna, SyncRequests.upsert("link", video, "{\"note\":\"С моря\"}"));
    assertThat(links.search(annaId, "моря")).extracting(SavedLink::id).containsExactly(video);
  }

  /** An answer lost on the way: the app sends the same again. */
  @Test
  void theSameUploadAgainChangesNothing() throws Exception {
    UUID video = UUID.randomUUID();
    asLink(anna, video, cinema, Map.of(), VideoFiles.H264).andExpect(status().isCreated());
    String kept = video(video);

    asLink(anna, video, cinema, Map.of(), VideoFiles.H264).andExpect(status().isCreated());

    assertThat(video(video)).isEqualTo(kept);
    assertThat(files.keys()).containsExactly("links/" + kept);
    assertThat(events.stream(LinkAdded.class).filter(added -> added.linkId().equals(video)))
        .hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"mp4v", "hev1", "ap4h", "encv"})
  void aCodecAnIPhoneDoesNotPlayIsRefused(String codec) throws Exception {
    refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), VideoFiles.ofCodec(codec)))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("link.video_unsupported"));
  }

  @Test
  void whatIsNoVideoIsRefused() throws Exception {
    byte[] cut = Arrays.copyOf(VideoFiles.H264, VideoFiles.H264.length - 2093);
    byte[] photo =
        "\0\0\0\30ftypheic\0\0\0\0mif1heic\0\0\0\10meta".getBytes(StandardCharsets.ISO_8859_1);
    for (byte[] file :
        List.of(
            new byte[0],
            new byte[100],
            "%PDF-1.7 Анализ".getBytes(StandardCharsets.UTF_8),
            cut,
            photo)) {
      refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), file))
          .andExpect(status().isUnsupportedMediaType());
    }
  }

  @Test
  void aFileOverTheLimitIsRefusedAndOneJustUnderItTaken() throws Exception {
    anna.get(VIDEOS).andExpect(jsonPath("$.maxBytes").value(5 * CHUNK));
    int room = 5 * CHUNK - VideoFiles.H264.length;
    refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), VideoFiles.h264(room + 1)))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("link.video_too_large"))
        .andExpect(jsonPath("$.params.maxBytes").value(5 * CHUNK));

    asLink(anna, UUID.randomUUID(), cinema, Map.of(), VideoFiles.h264(room))
        .andExpect(status().isCreated());
  }

  /** Declared far larger: refused before anything is read. */
  @Test
  void aBodyFarOverTheLimitIsNotRead() throws Exception {
    refused(anna.postBytes(VIDEOS, VideoFiles.FORM, new byte[7 * CHUNK]))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("link.video_too_large"));
  }

  @Test
  void aFormWithoutAFileOrAKnownLinkIsRefused() throws Exception {
    anna.postBytes(
            VIDEOS,
            VideoFiles.FORM,
            VideoFiles.joined(
                VideoFiles.fields(Map.of("linkId", film.toString())), VideoFiles.end()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.params.errors[0].field").value("file"));
    refused(upload(anna, Map.of("folderId", cinema.toString()), VideoFiles.H264))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.params.errors[0].field").value("linkId"));
    refused(onto(anna, UUID.randomUUID(), VideoFiles.H264))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.not_found"));
    refused(
            asLink(
                anna, UUID.randomUUID(), cinema, Map.of("title", "я".repeat(301)), VideoFiles.H264))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.params.errors[0].field").value("title"));
  }

  @Test
  void anUploadCutOffLeavesNothing() throws Exception {
    byte[] whole =
        VideoFiles.form(
            Map.of("linkId", UUID.randomUUID().toString(), "folderId", cinema.toString()),
            VideoFiles.h264(3 * CHUNK));

    refused(anna.postBytes(VIDEOS, VideoFiles.FORM, Arrays.copyOf(whole, 2 * CHUNK)))
        .andExpect(status().isBadRequest());
    // The file whole, the form not.
    refused(anna.postBytes(VIDEOS, VideoFiles.FORM, Arrays.copyOf(whole, whole.length - 20)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void anUploadThatTakesTooLongIsGivenUp() throws Exception {
    files.whileWriting(() -> clock.set(clock.instant().plus(KeptVideos.UPLOAD_LIMIT)));

    refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), VideoFiles.h264(3 * CHUNK)))
        .andExpect(status().isBadRequest());
  }

  /** As every other write of a session. */
  @Test
  void anUploadNeedsTheCsrfToken() throws Exception {
    mvc.perform(
            MockMvcRequestBuilders.post(VIDEOS)
                .cookie(new Cookie("SESSION", anna.cookie("SESSION")))
                .contentType(VideoFiles.FORM)
                .content(VideoFiles.form(Map.of("linkId", film.toString()), VideoFiles.H264)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("auth.csrf_invalid"));
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void anotherMembersPrivateFolderAndItsLinksAreUnknown() throws Exception {
    UUID secret = UUID.randomUUID();
    pushApplied(anna, link(secret, annasOwn, "https://example.com/secret"));

    refused(onto(boris, secret, VideoFiles.H264))
        .andExpect(jsonPath("$.code").value("link.not_found"));
    refused(asLink(boris, UUID.randomUUID(), annasOwn, Map.of(), VideoFiles.H264))
        .andExpect(jsonPath("$.code").value("folder.not_found"));
  }

  // What changed while the file was arriving

  @Test
  void nothingWaitsForAnUploadAndWhatChangedMeanwhileCounts() throws Exception {
    UUID other = UUID.randomUUID();
    pushApplied(anna, folder(other, "Другое", "SHARED"));
    duringTheUpload(
        () ->
            pushApplied(
                anna, move(film, other), SyncRequests.upsert("link", film, "{\"title\":\"А\"}")));

    onto(boris, film, VideoFiles.H264).andExpect(status().isCreated());

    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("folderId", other.toString())
        .containsEntry("title", "А")
        .containsEntry("videoSize", VideoFiles.H264.length);
  }

  @Test
  void theLinkDeletedOrOutOfSightMeanwhileTakesNoVideo() throws Exception {
    duringTheUpload(() -> pushApplied(anna, folderVisibility(cinema, "PRIVATE")));
    refused(onto(boris, film, VideoFiles.H264))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.not_found"));

    duringTheUpload(() -> pushApplied(anna, SyncRequests.delete("link", film)));
    refused(onto(anna, film, VideoFiles.H264))
        .andExpect(jsonPath("$.code").value("link.not_found"));
  }

  @Test
  void theFolderDeletedMeanwhileTakesNoLink() throws Exception {
    duringTheUpload(() -> pushApplied(anna, SyncRequests.delete("folder", cinema)));

    refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), VideoFiles.H264))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("folder.not_found"));
  }

  @Test
  void ofTwoUploadsOntoOneLinkTheFirstToArriveIsKept() throws Exception {
    duringTheUpload(() -> onto(boris, film, VideoFiles.HEVC).andExpect(status().isCreated()));

    onto(anna, film, VideoFiles.H264)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("link.video_exists"));

    assertThat(play(anna, video(film)).getContentAsByteArray()).isEqualTo(VideoFiles.HEVC);
    awaitOnly("links/" + video(film));
    // And one that has a video already takes no other.
    onto(anna, film, VideoFiles.H264).andExpect(status().isConflict());
  }

  // Playing

  @Test
  void theWholeVideoHasTheseHeaders() throws Exception {
    byte[] file = kept(2 * CHUNK);

    MockHttpServletResponse response = play(anna, video(film));

    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getContentAsByteArray()).isEqualTo(file);
    assertThat(response.getHeaders("Content-Type")).containsExactly("video/mp4");
    assertThat(response.getHeaders("Content-Length")).containsExactly("" + file.length);
    assertThat(response.getHeaders("Accept-Ranges")).containsExactly("bytes");
    assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store");
    assertThat(response.getHeaders("X-Content-Type-Options")).containsExactly("nosniff");
    assertThat(response.getHeaderNames()).containsExactlyInAnyOrderElementsOf(HEADERS);
  }

  @ParameterizedTest
  @CsvSource({
    "bytes=0-1, 0, 1, 0, 0", // An iPhone's first question.
    "bytes=1048570-1048580, 1048570, 1048580, 0, 1",
    "bytes=1048576-1048576, 1048576, 1048576, 1, 1",
    "bytes=1500000-, 1500000, 3160819, 1, 3",
    "bytes=-100, 3160720, 3160819, 3, 3",
    "bytes=3160819-, 3160819, 3160819, 3, 3",
    "bytes=0-, 0, 3160819, 0, 3",
    "bytes=3160000-99999999, 3160000, 3160819, 3, 3",
  })
  void aRangeIsAnsweredReadingOnlyTheChunksItTouches(
      String range, int from, int to, int firstChunk, int lastChunk) throws Exception {
    byte[] file = kept(3 * CHUNK);
    assertThat(file).hasSize(3160820);
    files.forgetReads();

    MockHttpServletResponse response = play(anna, video(film), range);

    assertThat(response.getStatus()).isEqualTo(206);
    assertThat(response.getContentAsByteArray()).isEqualTo(Arrays.copyOfRange(file, from, to + 1));
    assertThat(response.getHeaders("Content-Range"))
        .containsExactly("bytes " + from + "-" + to + "/" + file.length);
    assertThat(response.getHeaders("Content-Length")).containsExactly("" + (to - from + 1));
    assertThat(response.getHeaders("Accept-Ranges")).containsExactly("bytes");
    assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store");
    assertThat(response.getHeaderNames())
        .containsExactlyInAnyOrderElementsOf(and(HEADERS, "Content-Range"));
    assertThat(files.reads()).extracting(Read::from).hasSize(lastChunk - firstChunk + 1);
    assertThat(files.reads().get(0).from()).isEqualTo(firstChunk * (CHUNK + 28L));
  }

  @ParameterizedTest
  @ValueSource(strings = {"bytes=15092-", "bytes=99999-100000", "bytes=-0"})
  void aRangeOutsideTheVideoIsRefused(String range) throws Exception {
    onto(anna, film, VideoFiles.H264);

    MockHttpServletResponse response = play(anna, video(film), range);

    assertThat(response.getStatus()).isEqualTo(416);
    assertThat(response.getHeaders("Content-Range")).containsExactly("bytes */15092");
    assertThat(response.getContentAsByteArray()).isEmpty();
  }

  @Test
  void severalRangesAtOnceAreAnsweredWithTheWholeVideo() throws Exception {
    onto(anna, film, VideoFiles.H264);

    MockHttpServletResponse response = play(anna, video(film), "bytes=0-1,5-6");

    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getContentAsByteArray()).isEqualTo(VideoFiles.H264);
  }

  @Test
  void aHeadRequestReadsNothing() throws Exception {
    onto(anna, film, VideoFiles.H264);
    files.forgetReads();

    MockHttpServletResponse response =
        anna.send(HttpMethod.HEAD, VIDEOS + "/" + video(film), "Range", "bytes=0-1")
            .andReturn()
            .getResponse();

    assertThat(response.getStatus()).isEqualTo(206);
    assertThat(response.getHeaders("Content-Length")).containsExactly("2");
    assertThat(files.reads()).isEmpty();
  }

  @Test
  void onlyAMemberWhoSeesTheLinkPlaysItsVideo() throws Exception {
    onto(anna, film, VideoFiles.H264);
    String video = video(film);
    assertThat(play(new Browser(mvc), video).getStatus()).isEqualTo(401);
    String path = VIDEOS + "/" + video;
    ShortcutPhone.of(mvc, anna)
        .send(MockMvcRequestBuilders.get(path))
        .andExpect(status().isUnauthorized());

    pushApplied(anna, move(film, annasOwn));

    boris
        .get(path)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.video_not_found"));
    assertThat(play(anna, video).getStatus()).isEqualTo(200);
    pushApplied(anna, SyncRequests.delete("link", film));
    assertThat(play(anna, video).getStatus()).isEqualTo(404);
    assertThat(play(anna, UUID.randomUUID().toString()).getStatus()).isEqualTo(404);
  }

  @Test
  void aVideoTheStoreLostOrThatWasChangedIsNotFound() throws Exception {
    onto(anna, film, VideoFiles.H264);
    String key = "links/" + video(film);
    byte[] object = files.object(key).orElseThrow();
    object[100] ^= 1;
    files.replace(key, object);
    anna.get(VIDEOS + "/" + video(film))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.video_not_found"));

    files.lose(key);

    assertThat(play(anna, video(film), "bytes=0-1").getStatus()).isEqualTo(404);
    // The Link is as it was.
    assertThat(SyncRequests.fields(anna, "link", film)).containsKey("videoId");
  }

  // Deleting

  @Test
  void removingTheVideoDeletesItsObjectAndTheLinkStays() throws Exception {
    onto(anna, film, VideoFiles.H264);

    pushApplied(boris, withoutVideo(film));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("videoId", null)
        .containsEntry("videoSize", null)
        .containsEntry("address", "https://example.com/film");
    awaitOnly();
    pushApplied(boris, withoutVideo(film)); // Again: nothing to do.
    onto(anna, film, VideoFiles.HEVC).andExpect(status().isCreated());
  }

  @Test
  void aLinkWithoutAnAddressKeepsItsVideoAndAnyOtherItsAddress() throws Exception {
    UUID video = UUID.randomUUID();
    asLink(anna, video, cinema, Map.of(), VideoFiles.H264).andExpect(status().isCreated());

    SyncRequests.push(
            anna,
            withoutVideo(video),
            SyncRequests.upsert("link", video, "{\"address\":null}"),
            SyncRequests.upsert("link", video, "{\"videoId\":\"%s\"}".formatted(UUID.randomUUID())),
            SyncRequests.upsert("link", film, "{\"address\":null}"),
            SyncRequests.upsert(
                "link", UUID.randomUUID(), "{\"folderId\":\"%s\"}".formatted(cinema)))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "link.video_only",
                    "link.address_invalid",
                    "validation.failed",
                    "link.address_invalid",
                    "link.address_invalid")));
    assertThat(SyncRequests.fields(anna, "link", video)).containsKey("videoId");
    assertThat(play(anna, video(video)).getStatus()).isEqualTo(200);

    // Everything else is as for any Link; also an address of its own later.
    pushApplied(
        boris,
        move(video, cinema),
        SyncRequests.upsert("link", video, "{\"title\":\"Море\"}"),
        SyncRequests.upsert("link", video, "{\"address\":\"https://example.com/sea\"}"));
    assertThat(SyncRequests.fields(anna, "link", video))
        .containsEntry("title", "Море")
        .containsEntry("address", "https://example.com/sea");
  }

  @Test
  void deletingTheLinkDeletesTheObject() throws Exception {
    onto(anna, film, VideoFiles.H264);

    pushApplied(boris, SyncRequests.delete("link", film));

    awaitOnly();
  }

  @Test
  void deletingTheFolderDeletesTheObjectsOfItsLinksOnly() throws Exception {
    UUID own = UUID.randomUUID();
    asLink(anna, own, annasOwn, Map.of(), VideoFiles.HEVC);
    onto(anna, film, VideoFiles.H264);
    asLink(boris, UUID.randomUUID(), cinema, Map.of(), VideoFiles.HEVC);
    assertThat(files.keys()).hasSize(3);

    pushApplied(anna, SyncRequests.delete("folder", cinema));

    awaitOnly("links/" + video(own));
  }

  @Test
  void aRefusedDeleteLeavesTheObjects() throws Exception {
    onto(anna, film, VideoFiles.H264);

    SyncRequests.push(
            boris,
            SyncRequests.delete("folder", cinema),
            SyncRequests.upsert("link", film, "{\"videoId\":null,\"title\":7}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")));

    Thread.sleep(200); // Long enough for a delete that should not happen.
    assertThat(play(anna, video(film)).getStatus()).isEqualTo(200);
  }

  @Test
  void aDeleteTheStoreRefusedIsTriedAgainLater() throws Exception {
    onto(anna, film, VideoFiles.H264);
    files.failDeletes(true);
    pushApplied(anna, SyncRequests.delete("link", film));
    LockWaits.waitUntil(() -> putOff() == 1);
    files.failDeletes(false);

    clock.set(clock.instant().plus(Duration.ofHours(1)));
    // Any later clean-up takes it along; here one that another video starts.
    refused(asLink(anna, UUID.randomUUID(), cinema, Map.of(), new byte[10]));

    awaitOnly();
  }

  /** How many videos are to be deleted later, not now. */
  private int putOff() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM unused_video WHERE due_at > ?",
        Integer.class,
        Timestamp.from(clock.instant()));
  }

  // Helpers

  private ResultActions onto(Browser device, UUID linkId, byte[] file) throws Exception {
    return upload(device, Map.of("linkId", linkId.toString()), file);
  }

  private ResultActions asLink(
      Browser device, UUID linkId, UUID folderId, Map<String, String> more, byte[] file)
      throws Exception {
    Map<String, String> fields = new HashMap<>(more);
    fields.put("linkId", linkId.toString());
    fields.put("folderId", folderId.toString());
    return upload(device, fields, file);
  }

  private static ResultActions upload(Browser device, Map<String, String> fields, byte[] file)
      throws Exception {
    return device.postBytes(VIDEOS, VideoFiles.FORM, VideoFiles.form(fields, file));
  }

  /** Puts a video of more than {@code padding} bytes on the film; the file. */
  private byte[] kept(int padding) throws Exception {
    byte[] file = VideoFiles.h264(padding);
    onto(anna, film, file).andExpect(status().isCreated());
    return file;
  }

  private String video(UUID linkId) throws Exception {
    return (String) SyncRequests.fields(anna, "link", linkId).get("videoId");
  }

  private MockHttpServletResponse play(Browser device, String videoId) throws Exception {
    return device.get(VIDEOS + "/" + videoId).andReturn().getResponse();
  }

  private MockHttpServletResponse play(Browser device, String videoId, String range)
      throws Exception {
    return device
        .send(HttpMethod.GET, VIDEOS + "/" + videoId, "Range", range)
        .andReturn()
        .getResponse();
  }

  private static List<String> and(List<String> names, String more) {
    return Stream.concat(names.stream(), Stream.of(more)).toList();
  }

  private static String withoutVideo(UUID linkId) {
    return SyncRequests.upsert("link", linkId, "{\"videoId\":null}");
  }

  /** Runs {@code change} once, while the next upload's file is arriving. */
  private void duringTheUpload(Change change) {
    AtomicBoolean ran = new AtomicBoolean();
    files.whileWriting(
        () -> {
          if (!ran.getAndSet(true)) {
            try {
              change.run();
            } catch (Exception e) {
              throw new IllegalStateException(e);
            }
          }
        });
  }

  @FunctionalInterface
  private interface Change {
    void run() throws Exception;
  }

  /** The upload answered an error, and left no object, video or Link. */
  private ResultActions refused(ResultActions upload) throws Exception {
    upload.andExpect(status().is4xxClientError());
    awaitOnly();
    assertThat(SyncRequests.changes(anna, "link"))
        .allSatisfy(link -> assertThat(SyncRequests.fieldsOf(link)).containsEntry("videoId", null));
    assertThat(SyncRequests.changes(anna, "link").size()).isLessThanOrEqualTo(2);
    return upload;
  }

  private void awaitOnly(String... keys) throws Exception {
    LockWaits.waitUntil(() -> files.keys().equals(Set.of(keys)));
    assertThat(files.keys()).containsExactlyInAnyOrder(keys);
  }
}
