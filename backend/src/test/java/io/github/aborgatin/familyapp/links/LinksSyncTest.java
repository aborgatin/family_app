package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.address;
import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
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
import org.springframework.test.web.servlet.MockMvc;

/**
 * Links through the sync push and pull (spec #235, ticket #262): saving with only an address,
 * editing, moving between Folders, and the Folder a Member used last. Anna and Boris share the
 * Folders «Кино» and «Еда», both Anna's; each has a Private one.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class LinksSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();
  final UUID food = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID borisOwn = UUID.randomUUID();

  @BeforeEach
  void foldersOfBoth() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(
        anna,
        folder(cinema, "Кино", "SHARED"),
        folder(food, "Еда", "SHARED"),
        folder(annasOwn, "Анино", "PRIVATE"));
    pushApplied(boris, folder(borisOwn, "Борино", "PRIVATE"));
  }

  @Test
  void anAddressIsEnoughAndTheLinkHasItsCreator() throws Exception {
    UUID film = UUID.randomUUID();

    pushApplied(anna, link(film, cinema, "  https://youtu.be/abc?t=1  "));

    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("folderId", cinema.toString())
        .containsEntry("address", "https://youtu.be/abc?t=1")
        .containsEntry("title", null)
        .containsEntry("note", null)
        .containsEntry("creatorId", SyncRequests.memberId(anna))
        .containsEntry("pageTitle", null)
        .containsEntry("pageDescription", null)
        .containsEntry("description", null)
        .containsEntry("pictureId", null)
        .containsEntry("videoId", null)
        .containsEntry("videoSize", null)
        .containsEntry("pageReadable", false)
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", null)
        .containsEntry("keptPictures", null)
        .containsEntry("keptIncomplete", null)
        .containsOnlyKeys(
            "folderId",
            "address",
            "title",
            "note",
            "description",
            "pageTitle",
            "pageDescription",
            "pictureId",
            "videoId",
            "videoSize",
            "videoState",
            "pageReadable",
            "pageState",
            "keptPosts",
            "keptPictures",
            "keptIncomplete",
            "creatorId",
            "createdAt");
  }

  @Test
  void onlyAnHttpAddressIsSaved() throws Exception {
    pushApplied(
        anna,
        link(UUID.randomUUID(), cinema, "http://example.com"),
        link(UUID.randomUUID(), cinema, "HTTPS://Example.com/Путь?q=a|b#c"),
        link(UUID.randomUUID(), cinema, "https://пример.рф:8080"));

    for (String address :
        List.of(
            "",
            "example.com",
            "ftp://example.com/a",
            "javascript:alert(1)",
            "https://",
            "https:///path",
            "https://example.com/a b",
            "смотри https://example.com")) {
      SyncRequests.push(anna, link(UUID.randomUUID(), cinema, address))
          .andExpect(jsonPath("$.results[*].code", contains("link.address_invalid")));
    }
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com"));
    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                "link", UUID.randomUUID(), "{\"folderId\":\"%s\"}".formatted(cinema)),
            link(UUID.randomUUID(), cinema, "https://example.com/" + "a".repeat(4000)),
            SyncRequests.upsert("link", film, "{\"title\":\"%s\"}".formatted("я".repeat(301))),
            SyncRequests.upsert("link", film, "{\"note\":\"%s\"}".formatted("я".repeat(4001))),
            SyncRequests.upsert(
                "link", film, "{\"description\":\"%s\"}".formatted("я".repeat(4001))),
            SyncRequests.upsert("link", UUID.randomUUID(), "{\"address\":\"https://a.b\"}"))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "link.address_invalid",
                    "validation.failed",
                    "validation.failed",
                    "validation.failed",
                    "validation.failed",
                    "validation.failed")))
        .andExpect(jsonPath("$.results[4].params.errors[0].field").value("description"))
        .andExpect(jsonPath("$.results[5].params.errors[0].field").value("folderId"));
  }

  @Test
  void theAddressNeverChanges() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    for (String other :
        List.of("\"https://example.com/2\"", "\"example.com/film\"", "\" \"", "null")) {
      SyncRequests.push(
              boris,
              SyncRequests.upsert(
                  "link", film, "{\"address\":%s,\"title\":\"Дюна\"}".formatted(other)))
          .andExpect(jsonPath("$.results[*].code", contains("link.address_immutable")))
          .andExpect(jsonPath("$.results[0].params.linkId").value(film.toString()));
    }

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("address", "https://example.com/film")
        .containsEntry("title", null);
  }

  @Test
  void theSameAddressIsAcceptedWithTheOtherFields() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    pushApplied(
        boris,
        SyncRequests.upsert(
            "link",
            film,
            """
            {"address":" https://example.com/film ","title":"Дюна","note":"На выходные",
             "folderId":"%s"}
            """
                .formatted(food)));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("address", "https://example.com/film")
        .containsEntry("title", "Дюна")
        .containsEntry("note", "На выходные")
        .containsEntry("folderId", food.toString());
  }

  /** What an older version of the app kept offline: its later changes are saved all the same. */
  @Test
  void aRefusedAddressDoesNotHoldUpTheLaterChanges() throws Exception {
    UUID film = UUID.randomUUID();
    UUID later = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    SyncRequests.push(
            boris,
            address(film, "https://example.com/2"),
            SyncRequests.upsert("link", film, "{\"title\":\"Дюна\"}"),
            link(later, cinema, "https://example.com/later"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "applied", "applied")));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("address", "https://example.com/film")
        .containsEntry("title", "Дюна");
    assertThat(SyncRequests.fields(anna, "link", later)).isNotNull();
  }

  @Test
  void changesOfDifferentFieldsFromTwoDevicesBothStay() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    pushApplied(anna, SyncRequests.upsert("link", film, "{\"title\":\" Дюна \"}"));
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"note\":\"На выходные\"}"));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", "Дюна")
        .containsEntry("note", "На выходные")
        .containsEntry("address", "https://example.com/film")
        .containsEntry("creatorId", SyncRequests.memberId(anna));
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"title\":\"  \"}"));
    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("title", null);
  }

  @Test
  void whoSeesTheLinkEditsItsTitleAndDescription() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    pushApplied(
        boris,
        SyncRequests.upsert("link", film, "{\"title\":\"Дюна\",\"description\":\"О пустыне\"}"));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", "Дюна")
        .containsEntry("description", "О пустыне")
        .containsEntry("creatorId", SyncRequests.memberId(anna));
  }

  @Test
  void deleteWinsOverAChange() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    pushApplied(boris, SyncRequests.delete("link", film));
    SyncRequests.push(
            anna,
            SyncRequests.upsert("link", film, "{\"title\":\"Дюна\"}"),
            move(film, food),
            SyncRequests.delete("link", film))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored", "ignored")));

    assertThat(SyncRequests.fields(anna, "link", film)).isNull();
  }

  @Test
  void aLinkOfAnotherMembersPrivateFolderIsUnknown() throws Exception {
    UUID film = UUID.randomUUID();
    UUID shared = UUID.randomUUID();
    pushApplied(
        anna,
        link(film, annasOwn, "https://example.com/film"),
        link(shared, cinema, "https://example.com/shared"));

    SyncRequests.push(
            boris,
            SyncRequests.upsert("link", film, "{\"title\":\"Чужое\"}"),
            SyncRequests.upsert("link", film, "{\"description\":\"Чужое\"}"),
            SyncRequests.delete("link", film),
            move(film, cinema),
            link(UUID.randomUUID(), annasOwn, "https://example.com/b"),
            move(shared, annasOwn),
            link(UUID.randomUUID(), UUID.randomUUID(), "https://example.com/c"))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "folder.not_found",
                    "folder.not_found",
                    "folder.not_found",
                    "folder.not_found",
                    "folder.not_found",
                    "folder.not_found",
                    "folder.not_found")));
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", null)
        .containsEntry("description", null);
  }

  @Test
  void anyMemberMovesALinkBetweenFoldersTheyBothSee() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));

    pushApplied(boris, move(film, food));

    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("folderId", food.toString());
  }

  @Test
  void onlyItsCreatorMovesALinkFromASharedFolderIntoAPrivateOne() throws Exception {
    UUID annas = UUID.randomUUID();
    UUID boriss = UUID.randomUUID();
    pushApplied(anna, link(annas, cinema, "https://example.com/annas"));
    pushApplied(boris, link(boriss, cinema, "https://example.com/boriss"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.push(boris, move(annas, borisOwn))
        .andExpect(jsonPath("$.results[*].code", contains("link.creator_only_to_private")))
        .andExpect(jsonPath("$.results[0].params.linkId").value(annas.toString()))
        .andExpect(jsonPath("$.results[0].params.folderId").value(borisOwn.toString()));
    pushApplied(boris, move(boriss, borisOwn));

    assertThat(SyncRequests.fields(anna, "link", annas))
        .containsEntry("folderId", cinema.toString());
    assertThat(SyncRequests.change(anna, before, "link", boriss))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    pushApplied(boris, move(boriss, food));
    assertThat(SyncRequests.fields(anna, "link", boriss))
        .containsEntry("folderId", food.toString());
  }

  @Test
  void aFoldersOwnerMovesAnotherMembersLinkBetweenTheirPrivateFolders() throws Exception {
    UUID film = UUID.randomUUID();
    pushApplied(boris, link(film, cinema, "https://example.com/film"));
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));

    pushApplied(anna, move(film, annasOwn));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("folderId", annasOwn.toString());
  }

  @Test
  void aLinkCannotMoveIntoADeletedFolder() throws Exception {
    // Rejected, not ignored: a device drops the row of an ignored change, and this Link is alive.
    UUID film = UUID.randomUUID();
    pushApplied(anna, link(film, cinema, "https://example.com/film"));
    pushApplied(anna, SyncRequests.delete("folder", food));

    SyncRequests.push(boris, move(film, food))
        .andExpect(jsonPath("$.results[*].code", contains("folder.not_found")));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("folderId", cinema.toString());
  }

  @Test
  void theFolderUsedLastIsTheOneTheMemberSavedInto() throws Exception {
    assertThat(lastFolder(anna)).isNull();
    UUID film = UUID.randomUUID();

    pushApplied(anna, link(film, cinema, "https://example.com/film"));
    assertThat(lastFolder(anna)).isEqualTo(cinema.toString());
    assertThat(lastFolder(SyncRequests.loginAnna(mvc))).isEqualTo(cinema.toString());
    assertThat(lastFolder(boris)).isNull();

    pushApplied(anna, link(UUID.randomUUID(), annasOwn, "https://example.com/own"));
    pushApplied(boris, link(UUID.randomUUID(), food, "https://example.com/soup"));
    // Neither moving a Link nor pushing an old save again is saving into a Folder.
    pushApplied(anna, move(film, food), link(film, cinema, "https://example.com/film"));

    assertThat(lastFolder(anna)).isEqualTo(annasOwn.toString());
    assertThat(lastFolder(boris)).isEqualTo(food.toString());
  }

  @Test
  void theFolderUsedLastIsNotPushed() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                "last_folder", UUID.randomUUID(), "{\"folderId\":\"%s\"}".formatted(cinema)))
        .andExpect(jsonPath("$.results[*].code", contains("sync.read_only")));
  }

  /** The Folder the Member's own row of {@code last_folder} names; {@code null} without one. */
  private static String lastFolder(Browser device) throws Exception {
    List<Map<String, Object>> rows = SyncRequests.changes(device, "last_folder");
    assertThat(rows).hasSizeLessThan(2);
    return rows.isEmpty() ? null : (String) ((Map<?, ?>) rows.get(0).get("fields")).get("folderId");
  }
}
