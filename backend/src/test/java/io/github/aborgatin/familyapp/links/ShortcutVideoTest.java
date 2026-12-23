package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Saving a video from Photos through the iOS Shortcut «В Семью» (spec #235, ticket #267). */
@SpringBootTest(properties = "links.videos.max-size=1MB")
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class, TestClock.Config.class})
@RecordApplicationEvents
class ShortcutVideoTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryLargeFileStore files;
  @Autowired ApplicationEvents events;

  Browser anna;
  Browser boris;
  ShortcutPhone phone;
  final UUID cinema = UUID.randomUUID();

  @BeforeEach
  void folders() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    phone = ShortcutPhone.of(mvc, anna);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @AfterEach
  void nothingHooked() {
    files.reset();
  }

  @Test
  void aVideoIsTheMembersOwnLinkWithoutAnAddress() throws Exception {
    send(VideoFiles.form(Map.of("folder", "Кино", "note", " С моря "), VideoFiles.HEVC))
        .andExpect(status().isCreated())
        .andExpect(content().json("{\"message\":\"Сохранено в «Кино»\"}", JsonCompareMode.STRICT));

    List<Map<String, Object>> links = SyncRequests.changes(boris, "link");
    assertThat(links).hasSize(1);
    assertThat(SyncRequests.fieldsOf(links.get(0)))
        .containsEntry("folderId", cinema.toString())
        .containsEntry("address", null)
        .containsEntry("note", "С моря")
        .containsEntry("title", null)
        .containsEntry("creatorId", SyncRequests.memberId(anna))
        .containsEntry("videoSize", VideoFiles.HEVC.length);
    List<LinkAdded> added = events.stream(LinkAdded.class).toList();
    assertThat(added).hasSize(1);
    assertThat(added.get(0).via()).isNull();
    phone.folders().andExpect(jsonPath("$.folders[0]").value("Кино"));
  }

  /** Nothing says in which order an iPhone sends a form's fields. */
  @Test
  void theFolderAndNoteMayComeAfterTheVideo() throws Exception {
    send(VideoFiles.joined(
            VideoFiles.filePart(VideoFiles.H264),
            VideoFiles.fields(Map.of("folder", "Моё", "note", "")),
            VideoFiles.end()))
        .andExpect(status().isCreated());

    assertThat(SyncRequests.changes(anna, "link")).hasSize(1);
    assertThat(SyncRequests.changes(boris, "link")).isEmpty();
  }

  @Test
  void aRefusalSaysWhyAndLeavesNothing() throws Exception {
    Map<String, String> cinemaFields = Map.of("folder", "Кино");
    refused(
        VideoFiles.form(cinemaFields, VideoFiles.ofCodec("mp4v")),
        415,
        "Не сохранено: подойдёт только видео MP4 или MOV.");
    refused(
        VideoFiles.form(cinemaFields, VideoFiles.h264(1024 * 1024)),
        413,
        "Не сохранено: видео слишком большое.");
    refused(
        VideoFiles.joined(VideoFiles.fields(cinemaFields), VideoFiles.end()),
        400,
        "Не сохранено: здесь нет видео.");
    refused(
        VideoFiles.form(Map.of("folder", "Кино", "note", "я".repeat(4001)), VideoFiles.H264),
        400,
        "Не сохранено: заметка слишком длинная.");
    refused(
        VideoFiles.joined(VideoFiles.filePart(VideoFiles.H264), VideoFiles.end()),
        404,
        "Не сохранено: такой папки больше нет. Попробуйте ещё раз.");
  }

  @Test
  void aFolderThatIsGoneIsRefusedBeforeTheVideoIsStored() throws Exception {
    AtomicInteger stored = new AtomicInteger();
    files.whileWriting(stored::incrementAndGet);

    refused(
        VideoFiles.form(Map.of("folder", "Нет такой"), VideoFiles.H264),
        404,
        "Не сохранено: такой папки больше нет. Попробуйте ещё раз.");

    assertThat(stored).hasValue(0);
  }

  private ResultActions send(byte[] form) throws Exception {
    return phone.send(
        MockMvcRequestBuilders.post("/api/shortcut/videos")
            .contentType(VideoFiles.FORM)
            .content(form));
  }

  private void refused(byte[] form, int status, String message) throws Exception {
    send(form).andExpect(status().is(status)).andExpect(jsonPath("$.message").value(message));
    LockWaits.waitUntil(() -> files.keys().isEmpty());
    assertThat(SyncRequests.changes(anna, "link")).isEmpty();
  }
}
