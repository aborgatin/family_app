package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The events the {@code links} module publishes for other modules (spec #235, ticket #262): a Link
 * newly seen in a Folder, and a Folder that stopped being Shared. Members write through the sync
 * push, an Assistant through {@code sync.Writes}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@RecordApplicationEvents
class LinkEventsTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired Writes writes;
  @Autowired ApplicationEvents events;

  Browser anna;
  Browser boris;
  UUID annaId;
  UUID borisId;
  final UUID cinema = UUID.randomUUID();
  final UUID food = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID film = UUID.randomUUID();

  @BeforeEach
  void folders() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = UUID.fromString(SyncRequests.memberId(anna));
    borisId = UUID.fromString(SyncRequests.memberId(boris));
    pushApplied(
        anna,
        folder(cinema, "Кино", "SHARED"),
        folder(food, "Еда", "SHARED"),
        folder(annasOwn, "Анино", "PRIVATE"));
  }

  @Test
  void aLinkAddedIsAnnouncedOnce() throws Exception {
    pushApplied(anna, link(film, cinema, "https://example.com/film"));
    pushApplied(anna, link(film, cinema, "https://example.com/film"));
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"title\":\"Дюна\"}"));

    assertThat(added()).containsExactly(new LinkAdded(cinema, film, annaId, null));
  }

  @Test
  void aMoveOutOfAPrivateFolderCountsAsAddedAndOneBetweenSharedFoldersDoesNot() throws Exception {
    pushApplied(anna, link(film, annasOwn, "https://example.com/film"));

    pushApplied(anna, move(film, cinema));
    pushApplied(anna, move(film, cinema));
    pushApplied(boris, move(film, food));
    pushApplied(anna, move(film, annasOwn));

    assertThat(added())
        .containsExactly(
            new LinkAdded(annasOwn, film, annaId, null), new LinkAdded(cinema, film, annaId, null));
  }

  @Test
  void aRefusedLinkIsNotAnnounced() throws Exception {
    SyncRequests.push(
        boris, link(film, annasOwn, "https://example.com/film"), link(film, cinema, "example.com"));

    assertThat(added()).isEmpty();
  }

  @Test
  void aLinkFromAnAssistantSaysSoAndLeavesTheFolderUsedLast() throws Exception {
    pushApplied(anna, link(UUID.randomUUID(), food, "https://example.com/soup"));
    UUID quiet = UUID.randomUUID();

    writes.push(annaId, "Claude", List.of(write(film)));
    writes.pushQuietly(annaId, "Claude", List.of(write(quiet)));

    assertThat(added()).last().isEqualTo(new LinkAdded(cinema, film, annaId, "Claude"));
    List<Map<String, Object>> rows = SyncRequests.changes(anna, "last_folder");
    assertThat(rows)
        .singleElement()
        .extracting(row -> row.get("fields"))
        .isEqualTo(Map.of("folderId", food.toString()));
  }

  @Test
  void aFolderMadePrivateOrDeletedIsNoLongerShared() throws Exception {
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    assertThat(unshared()).containsExactly(new FolderUnshared(cinema));

    pushApplied(
        anna,
        SyncRequests.delete("folder", cinema),
        SyncRequests.delete("folder", annasOwn),
        SyncRequests.delete("folder", food));

    assertThat(unshared()).containsExactly(new FolderUnshared(cinema), new FolderUnshared(food));
  }

  private Write write(UUID linkId) {
    return Write.upsert(
        "link",
        linkId,
        Map.of("folderId", cinema.toString(), "address", "https://example.com/film"));
  }

  private List<LinkAdded> added() {
    return events.stream(LinkAdded.class).toList();
  }

  private List<FolderUnshared> unshared() {
    return events.stream(FolderUnshared.class).toList();
  }
}
