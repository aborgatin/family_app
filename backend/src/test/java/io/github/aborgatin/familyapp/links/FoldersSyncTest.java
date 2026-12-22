package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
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
 * Folders through the sync push and pull (spec #235, ticket #262): Visibility as for Lists, the
 * icon, and the Folder «Моё» every Member starts with. Anna's phone and Boris's phone are two
 * {@code Browser}s; Anna owns the Shared Folder «Кино».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class FoldersSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  final UUID cinema = UUID.randomUUID();

  @BeforeEach
  void annaSharesAFolder() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @Test
  void aSharedFolderReachesBothMembersAndAPrivateOneOnlyItsOwner() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID secret = UUID.randomUUID();
    UUID film = UUID.randomUUID();

    pushApplied(
        anna, folder(secret, "Подарок", "PRIVATE"), link(film, secret, "https://example.com/a"));

    assertThat(SyncRequests.fields(boris, "folder", cinema))
        .containsEntry("name", "Кино")
        .containsEntry("visibility", "SHARED")
        .containsEntry("ownerId", SyncRequests.memberId(anna))
        .containsEntry("starting", false)
        .containsEntry("icon", null)
        .containsEntry("iconColor", null)
        .containsOnlyKeys(
            "name", "visibility", "ownerId", "starting", "icon", "iconColor", "createdAt");
    assertThat(SyncRequests.fields(anna, "folder", secret)).containsEntry("name", "Подарок");
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("folderId", secret.toString());
    assertThat(SyncRequests.fields(boris, "folder", secret)).isNull();
    assertThat(SyncRequests.fields(boris, "link", film)).isNull();
    SyncRequests.push(
            boris,
            SyncRequests.upsert("folder", secret, "{\"name\":\"Моё теперь\"}"),
            SyncRequests.delete("folder", secret))
        .andExpect(jsonPath("$.results[*].code", contains("folder.not_found", "folder.not_found")));
  }

  @Test
  void aFolderNeedsANameAndAVisibility() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert("folder", UUID.randomUUID(), "{\"visibility\":\"SHARED\"}"),
            folder(UUID.randomUUID(), "Д".repeat(101), "SHARED"),
            SyncRequests.upsert("folder", UUID.randomUUID(), "{\"name\":\"Дом\"}"),
            folder(UUID.randomUUID(), "Дом", "SECRET"),
            folder(UUID.randomUUID(), " Дом ", "SHARED"))
        .andExpect(
            jsonPath(
                "$.results[*].status",
                contains("rejected", "rejected", "rejected", "rejected", "applied")))
        .andExpect(jsonPath("$.results[0].params.errors[0].code").value("required"))
        .andExpect(jsonPath("$.results[1].params.errors[0].code").value("too_long"))
        .andExpect(jsonPath("$.results[2].params.errors[0].field").value("visibility"))
        .andExpect(jsonPath("$.results[3].params.errors[0].code").value("value.invalid"));
  }

  @Test
  void theOtherMemberRenamesASharedFolderAndChangesItsIconButNothingElse() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);

    pushApplied(
        boris,
        SyncRequests.upsert(
            "folder", cinema, "{\"name\":\"Фильмы\",\"icon\":\"star\",\"iconColor\":\"red\"}"));
    SyncRequests.push(
            boris, folderVisibility(cinema, "PRIVATE"), SyncRequests.delete("folder", cinema))
        .andExpect(
            jsonPath("$.results[*].code", contains("folder.owner_only", "folder.owner_only")));

    assertThat(SyncRequests.fields(anna, "folder", cinema))
        .containsEntry("name", "Фильмы")
        .containsEntry("icon", "star")
        .containsEntry("iconColor", "red")
        .containsEntry("visibility", "SHARED");
  }

  @Test
  void anIconOutsideTheSetIsRefused() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert("folder", cinema, "{\"icon\":\"dragon\"}"),
            SyncRequests.upsert("folder", cinema, "{\"iconColor\":\"black\"}"))
        .andExpect(
            jsonPath(
                "$.results[*].code", contains("folder.icon_invalid", "folder.icon_color_invalid")))
        .andExpect(jsonPath("$.results[0].params.field").value("icon"));
  }

  @Test
  void aFolderMadePrivateLeavesTheOtherMemberWithItsLinksAndComesBackShared() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID film = UUID.randomUUID();
    pushApplied(boris, link(film, cinema, "https://example.com/film"));
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));

    assertThat(SyncRequests.change(boris, before, "folder", cinema))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    assertThat(SyncRequests.change(boris, before, "link", film))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    assertThat(SyncRequests.fields(anna, "link", film)).isNotNull();
    long hidden = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, folderVisibility(cinema, "SHARED"));

    assertThat(SyncRequests.change(boris, hidden, "folder", cinema)).containsKey("fields");
    assertThat(SyncRequests.change(boris, hidden, "link", film)).containsKey("fields");
  }

  @Test
  void deletingAFolderDeletesItsLinksAndDeleteWins() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID film = UUID.randomUUID();
    pushApplied(boris, link(film, cinema, "https://example.com/film"));
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, SyncRequests.delete("folder", cinema));

    assertThat(SyncRequests.change(boris, before, "folder", cinema)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, before, "link", film)).containsEntry("deleted", true);
    SyncRequests.push(
            boris,
            SyncRequests.upsert("folder", cinema, "{\"name\":\"Фильмы\"}"),
            link(UUID.randomUUID(), cinema, "https://example.com/late"),
            SyncRequests.upsert("link", film, "{\"title\":\"Поздно\"}"),
            SyncRequests.delete("folder", UUID.randomUUID()))
        .andExpect(
            jsonPath("$.results[*].status", contains("ignored", "ignored", "ignored", "ignored")));
  }

  @Test
  void theFirstMemberStartsWithAPrivateFolderOfTheirOwn() throws Exception {
    assertThat(startingFolders(anna))
        .singleElement()
        .satisfies(
            folder ->
                assertThat(folder)
                    .containsEntry("name", "Моё")
                    .containsEntry("visibility", "PRIVATE")
                    .containsEntry("ownerId", SyncRequests.memberId(anna)));
  }

  @Test
  void aMemberJoiningByInviteStartsWithOneTooAndSeesOnlyTheirOwn() throws Exception {
    Browser boris = SyncRequests.joinByInvite(mvc, anna);

    assertThat(startingFolders(boris))
        .singleElement()
        .satisfies(
            folder ->
                assertThat(folder)
                    .containsEntry("name", "Моё")
                    .containsEntry("visibility", "PRIVATE")
                    .containsEntry("ownerId", SyncRequests.memberId(boris)));
    assertThat(startingFolders(anna)).hasSize(1);
  }

  @Test
  void theStartingFolderIsRenamedAndDeletedAndNeverMadeAgain() throws Exception {
    UUID own = startingFolderId(anna);
    pushApplied(anna, SyncRequests.upsert("folder", own, "{\"name\":\"Личное\"}"));
    assertThat(SyncRequests.fields(anna, "folder", own))
        .containsEntry("name", "Личное")
        .containsEntry("starting", true);

    pushApplied(anna, SyncRequests.delete("folder", own));
    SyncRequests.joinByInvite(mvc, anna);

    assertThat(startingFolders(SyncRequests.loginAnna(mvc))).isEmpty();
  }

  @Test
  void aPushCannotMakeAFolderTheStartingOne() throws Exception {
    UUID other = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert(
            "folder", other, "{\"name\":\"Моё\",\"visibility\":\"PRIVATE\",\"starting\":true}"));

    assertThat(SyncRequests.fields(anna, "folder", other)).containsEntry("starting", false);
  }

  private static UUID startingFolderId(Browser device) throws Exception {
    return SyncRequests.changes(device, "folder").stream()
        .filter(change -> Boolean.TRUE.equals(fieldsOf(change).get("starting")))
        .map(change -> UUID.fromString((String) change.get("id")))
        .findFirst()
        .orElseThrow();
  }

  /** The fields of the starting Folders a first pull brings the Member. */
  private static List<Map<String, Object>> startingFolders(Browser device) throws Exception {
    return SyncRequests.changes(device, "folder").stream()
        .map(FoldersSyncTest::fieldsOf)
        .filter(fields -> Boolean.TRUE.equals(fields.get("starting")))
        .toList();
  }

  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  private static Map<String, Object> fieldsOf(Map<String, Object> change) {
    return (Map<String, Object>) change.getOrDefault("fields", Map.of());
  }
}
