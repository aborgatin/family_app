package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderPin;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.mcp.McpClients.actions;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.code;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpClients.summaries;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.links.KeptPageRows;
import io.github.aborgatin.familyapp.links.VideoFiles;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Links tools (spec #235, ticket #265) called through the MCP Java SDK's client, as an
 * Assistant calls them: it sees what its Member sees, and its writes go through the sync push as
 * that Member.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryLargeFileStore.Config.class})
class McpLinksToolsTest {

  private static final String APP = "https://localhost";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;
  final UUID cinema = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID film = UUID.randomUUID();
  final UUID gift = UUID.randomUUID();

  @BeforeEach
  void aSharedAndAPrivateFolderOfAnna() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-20T17:20:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"), folder(annasOwn, "Анино", "PRIVATE"));
    pushApplied(
        anna,
        SyncRequests.upsert(
            "link",
            film,
            """
            {"folderId":"%s","address":"https://example.com/film","title":"Дюна",
             "note":"На выходные"}"""
                .formatted(cinema)),
        link(gift, annasOwn, "https://example.com/gift"));
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void listFoldersGivesTheFoldersTheMemberSeesPinnedFirst() throws Exception {
    pushApplied(anna, folderPin(UUID.randomUUID(), cinema));

    String annas = call(clients.assistantOf(anna), "list_folders", Map.of());
    String boriss = call(clients.assistantOf(boris), "list_folders", Map.of());

    assertThat(JsonPath.<List<String>>read(annas, "$.folders[*].name"))
        .containsExactly("Кино", "Анино", "Моё");
    assertThat(JsonPath.<Map<String, Object>>read(annas, "$.folders[0]"))
        .isEqualTo(
            Map.of(
                "id",
                cinema.toString(),
                "name",
                "Кино",
                "visibility",
                "shared",
                "pinned",
                true,
                "links",
                1,
                "url",
                APP + "/links/folders/" + cinema));
    assertThat(JsonPath.<String>read(annas, "$.folders[1].visibility")).isEqualTo("private");
    assertThat(JsonPath.<List<String>>read(boriss, "$.folders[*].name")).containsExactly("Кино");
    assertThat(JsonPath.<Boolean>read(boriss, "$.folders[0].pinned")).isFalse();
  }

  @Test
  void getFolderGivesItsLinksNewestFirstWithOnlyWhatEachHas() throws Exception {
    UUID bare = UUID.randomUUID();
    clock.set(Instant.parse("2026-12-20T18:20:00Z"));
    pushApplied(anna, link(bare, cinema, "https://example.com/bare"));

    String answer =
        call(clients.assistantOf(boris), "get_folder", Map.of("folderId", cinema.toString()));

    assertThat(JsonPath.<String>read(answer, "$.folder.name")).isEqualTo("Кино");
    assertThat(JsonPath.<List<String>>read(answer, "$.links[*].id"))
        .containsExactly(bare.toString(), film.toString());
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.links[0]"))
        .containsOnlyKeys("id", "address", "creator", "added", "url")
        .containsEntry("address", "https://example.com/bare")
        .containsEntry("url", APP + "/links/" + bare);
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.links[1]"))
        .containsOnlyKeys("id", "title", "note", "address", "creator", "added", "url")
        .containsEntry("title", "Дюна")
        .containsEntry("note", "На выходные");
    assertThat(JsonPath.<String>read(answer, "$.links[1].creator.name")).isEqualTo("Анна");
    assertThat(JsonPath.<String>read(answer, "$.links[1].added.date")).isEqualTo("2026-12-20");
  }

  @Test
  void searchLinksFindsByTitleNoteAndAddressOnlyWhatTheMemberSees() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    assertThat(found(annas, "дюна")).containsExactly(film.toString());
    assertThat(found(annas, "ВЫХОДНЫЕ")).containsExactly(film.toString());
    assertThat(found(annas, "/gift")).containsExactly(gift.toString());
    assertThat(found(clients.assistantOf(boris), "example.com")).containsExactly(film.toString());
    String answer = call(annas, "search_links", Map.of("text", "дюна"));
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.links[0].folder"))
        .isEqualTo(Map.of("id", cinema.toString(), "name", "Кино"));
    assertThat(
            JsonPath.<List<Object>>read(
                call(annas, "search_links", Map.of("text", "example", "limit", 1)), "$.links"))
        .hasSize(1);
  }

  @Test
  void aLinkWithoutATitleHasItsPages() throws Exception {
    pageSays(gift, "Шарф на зиму", null);
    McpSyncClient annas = clients.assistantOf(anna);

    String found = call(annas, "search_links", Map.of("text", "зиму"));
    assertThat(JsonPath.<String>read(found, "$.links[0].title")).isEqualTo("Шарф на зиму");

    String own = call(annas, "update_link", Map.of("linkId", gift.toString(), "title", "Бабушке"));
    assertThat(JsonPath.<String>read(own, "$.link.title")).isEqualTo("Бабушке");
    Map<String, Object> cleared = withText(gift, "title", null);
    assertThat(JsonPath.<String>read(call(annas, "update_link", cleared), "$.link.title"))
        .isEqualTo("Шарф на зиму");
  }

  @Test
  void theDescriptionIsApartFromTheNoteWhereverALinkIsGiven() throws Exception {
    pageSays(film, null, "О пустыне");
    McpSyncClient annas = clients.assistantOf(anna);

    String folder = call(annas, "get_folder", Map.of("folderId", cinema.toString()));
    String search = call(annas, "search_links", Map.of("text", "пустыне"));
    String updated = call(annas, "update_link", Map.of("linkId", film.toString(), "note", "Да"));

    assertThat(JsonPath.<Map<String, Object>>read(folder, "$.links[0]"))
        .containsEntry("description", "О пустыне")
        .containsEntry("note", "На выходные");
    assertThat(JsonPath.<List<String>>read(search, "$.links[*].description"))
        .containsExactly("О пустыне");
    assertThat(JsonPath.<Map<String, Object>>read(updated, "$.link"))
        .containsEntry("description", "О пустыне")
        .containsEntry("note", "Да");
  }

  /** Ticket #316. */
  @Test
  void searchLinksFindsByTheKeptPageButDoesNotGiveItsText() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);
    String before = call(annas, "search_links", Map.of("text", "дюна"));
    KeptPageRows.insert(jdbc, film, "olga.hike", List.of("В поход", "Котелок с крышкой"));
    KeptPageRows.insert(jdbc, gift, "olga.hike", List.of("Котелок"));

    String answer = call(annas, "search_links", Map.of("text", "котелок с"));

    assertThat(answer).isEqualTo(before);
    assertThat(found(clients.assistantOf(boris), "olga")).containsExactly(film.toString());
  }

  /** A video saved from a phone (#267). */
  @Test
  void aLinkWithoutAnAddressHasANameAndGoesWithoutIt() throws Exception {
    UUID video = UUID.randomUUID();
    clock.set(Instant.parse("2026-12-20T18:20:00Z"));
    anna.postBytes(
            "/api/links/videos",
            VideoFiles.FORM,
            VideoFiles.form(
                Map.of("linkId", video.toString(), "folderId", cinema.toString()), VideoFiles.H264))
        .andExpect(status().isCreated());
    McpSyncClient annas = clients.assistantOf(anna);

    assertThat(found(annas, "видео")).containsExactly(video.toString());
    String folder = call(annas, "get_folder", Map.of("folderId", cinema.toString()));
    assertThat(JsonPath.<Map<String, Object>>read(folder, "$.links[0]"))
        .containsOnlyKeys("id", "title", "creator", "added", "url")
        .containsEntry("title", "Видео");
    // The addresses there are compared with those to add: this one has none.
    String added =
        call(
            annas,
            "add_links",
            Map.of(
                "folderId",
                cinema.toString(),
                "links",
                List.of(Map.of("address", "https://example.com/new"))));
    assertThat(JsonPath.<List<Object>>read(added, "$.added")).hasSize(1);

    String changed =
        call(annas, "update_link", Map.of("linkId", video.toString(), "title", "Утренник"));

    assertThat(JsonPath.<Map<String, Object>>read(changed, "$.link"))
        .containsEntry("title", "Утренник")
        .doesNotContainKey("address");
    assertThat(summaries(anna)).contains("Изменил ссылку «Видео»");
  }

  @Test
  void anotherMembersPrivateFolderAndItsLinksAreNotFound() throws Exception {
    McpSyncClient boriss = clients.assistantOf(boris);
    String own = annasOwn.toString();

    String unseen = error(boriss, "get_folder", Map.of("folderId", own));
    assertThat(JsonPath.<String>read(unseen, "$.code")).isEqualTo("folder.not_found");
    assertThat(JsonPath.<String>read(unseen, "$.message")).contains("list_folders");
    assertThat(code(boriss, "add_links", links(annasOwn, "https://example.com/a")))
        .isEqualTo("folder.not_found");
    assertThat(code(boriss, "update_link", Map.of("linkId", gift.toString(), "title", "Х")))
        .isEqualTo("link.not_found");
    assertThat(code(boriss, "update_link", Map.of("linkId", film.toString(), "folderId", own)))
        .isEqualTo("folder.not_found");
    assertThat(SyncRequests.fields(anna, "link", gift)).containsEntry("title", null);
  }

  private static List<String> found(McpSyncClient client, String text) {
    return JsonPath.read(call(client, "search_links", Map.of("text", text)), "$.links[*].id");
  }

  private static Map<String, Object> links(UUID folderId, String... addresses) {
    return Map.of(
        "folderId",
        folderId.toString(),
        "links",
        List.of(addresses).stream()
            .map(address -> Map.<String, Object>of("address", address))
            .toList());
  }

  @Test
  void createFolderIsPrivateUnlessToldOtherwise() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    String own = call(annas, "create_folder", Map.of("name", " Рецепты "));
    String shared = call(annas, "create_folder", Map.of("name", "Поездки", "visibility", "shared"));

    UUID ownId = UUID.fromString(JsonPath.read(own, "$.folder.id"));
    UUID sharedId = UUID.fromString(JsonPath.read(shared, "$.folder.id"));
    assertThat(JsonPath.<Boolean>read(own, "$.existing")).isFalse();
    assertThat(JsonPath.<String>read(own, "$.folder.url"))
        .isEqualTo(APP + "/links/folders/" + ownId);
    assertThat(SyncRequests.fields(anna, "folder", ownId))
        .containsEntry("name", "Рецепты")
        .containsEntry("visibility", "PRIVATE")
        .containsEntry("ownerId", SyncRequests.memberId(anna));
    assertThat(SyncRequests.fields(boris, "folder", ownId)).isNull();
    assertThat(SyncRequests.fields(boris, "folder", sharedId))
        .containsEntry("visibility", "SHARED");
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder("Создал папку «Поездки»", "Создал папку «Рецепты»");
    assertThat(actions(anna, "url"))
        .containsExactlyInAnyOrder(
            APP + "/links/folders/" + sharedId, APP + "/links/folders/" + ownId);
  }

  @Test
  void createFolderAnswersAFolderOfThatNameTheMemberSeesAsExisting() throws Exception {
    McpSyncClient boriss = clients.assistantOf(boris);

    String existing = call(boriss, "create_folder", Map.of("name", " кино "));
    String unseen = call(boriss, "create_folder", Map.of("name", "Анино"));

    assertThat(JsonPath.<Boolean>read(existing, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(existing, "$.folder.id")).isEqualTo(cinema.toString());
    assertThat(JsonPath.<Boolean>read(unseen, "$.existing")).isFalse();
    assertThat(JsonPath.<String>read(unseen, "$.folder.id")).isNotEqualTo(annasOwn.toString());
    assertThat(summaries(boris)).containsExactly("Создал папку «Анино»");
  }

  @Test
  void addLinksTwiceMakesNoDuplicates() throws Exception {
    McpSyncClient boriss = clients.assistantOf(boris);
    Map<String, Object> arguments =
        Map.of(
            "folderId",
            cinema.toString(),
            "links",
            List.of(
                Map.of("address", "https://youtu.be/AbC", "title", "Трейлер", "note", "Смешной"),
                Map.of("address", " https://example.com/film "),
                Map.of("address", "https://youtu.be/abc"),
                Map.of("address", "https://youtu.be/AbC")));

    String added = call(boriss, "add_links", arguments);

    assertThat(JsonPath.<List<String>>read(added, "$.added[*].address"))
        .containsExactly("https://youtu.be/AbC", "https://youtu.be/abc");
    UUID trailer = UUID.fromString(JsonPath.read(added, "$.added[0].id"));
    assertThat(JsonPath.<String>read(added, "$.added[0].url")).isEqualTo(APP + "/links/" + trailer);
    assertThat(JsonPath.<List<String>>read(added, "$.skipped[*].id"))
        .containsExactly(film.toString(), trailer.toString());
    assertThat(JsonPath.<String>read(added, "$.folder.url"))
        .isEqualTo(APP + "/links/folders/" + cinema);
    assertThat(SyncRequests.fields(anna, "link", trailer))
        .containsEntry("folderId", cinema.toString())
        .containsEntry("title", "Трейлер")
        .containsEntry("note", "Смешной")
        .containsEntry("creatorId", SyncRequests.memberId(boris));

    String retried = call(boriss, "add_links", arguments);

    assertThat(JsonPath.<List<Object>>read(retried, "$.added")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(retried, "$.skipped")).hasSize(4);
    assertThat(SyncRequests.changes(boris, "link").stream().filter(row -> !deleted(row)))
        .hasSize(3);
    assertThat(summaries(boris)).containsExactly("Добавил 2 ссылки в «Кино», 2 пропустил");
    assertThat(actions(boris, "url")).containsExactly(APP + "/links/folders/" + cinema);

    // The same address in another Folder is no duplicate.
    String elsewhere =
        call(clients.assistantOf(anna), "add_links", links(annasOwn, "https://example.com/film"));
    assertThat(JsonPath.<List<Object>>read(elsewhere, "$.added")).hasSize(1);
    assertThat(summaries(anna))
        .containsExactly("Добавил ссылку «https://example.com/film» в «Анино»");
  }

  /** Whether the pulled row is a tombstone: another Member's Private Folder's Link is one. */
  private static boolean deleted(Map<String, Object> row) {
    return Boolean.TRUE.equals(row.get("deleted"));
  }

  @Test
  void aPostOfAKnownSourceAnAssistantAddsIsToBeKept() throws Exception {
    String added =
        call(
            clients.assistantOf(anna),
            "add_links",
            links(cinema, "https://www.threads.com/@olga.hike/post/abc"));

    UUID post = UUID.fromString(JsonPath.read(added, "$.added[0].id"));
    assertThat(SyncRequests.fields(boris, "link", post)).containsEntry("pageState", "SAVING");
  }

  @Test
  void addLinksNamesABadAddressAndWritesNothing() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    String refused =
        error(
            annas,
            "add_links",
            links(cinema, "https://example.com/a", "example.com/b", "https://example.com/c"));
    String missing =
        error(
            annas,
            "add_links",
            Map.of(
                "folderId",
                cinema.toString(),
                "links",
                List.of(Map.of("address", "https://example.com/a"), Map.of("title", "Без"))));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("link.address_invalid");
    assertThat(JsonPath.<String>read(refused, "$.params.address")).isEqualTo("example.com/b");
    assertThat(JsonPath.<String>read(missing, "$.params.errors[0].field"))
        .isEqualTo("links[1].address");
    assertThat(SyncRequests.changes(anna, "link")).hasSize(2);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void addLinksNamesTheLinkWithATooLongTextAndWritesNothing() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);
    String good = "https://example.com/a";

    for (Map.Entry<String, Map<String, Object>> tooLong :
        Map.<String, Map<String, Object>>of(
                "address", Map.of("address", "https://example.com/" + "a".repeat(4000)),
                "title", Map.of("address", "https://example.com/b", "title", "я".repeat(301)),
                "note", Map.of("address", "https://example.com/b", "note", "я".repeat(4001)))
            .entrySet()) {
      String refused =
          error(
              annas,
              "add_links",
              Map.of(
                  "folderId",
                  cinema.toString(),
                  "links",
                  List.of(Map.of("address", good), tooLong.getValue())));

      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
      assertThat(JsonPath.<List<Map<String, Object>>>read(refused, "$.params.errors"))
          .containsExactly(Map.of("field", "links[1]." + tooLong.getKey(), "code", "too_long"));
    }
    assertThat(SyncRequests.changes(anna, "link")).hasSize(2);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void addLinksTakesAtMostFiftyLinks() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    String fifty = call(annas, "add_links", links(cinema, addresses(50)));
    String refused = error(annas, "add_links", links(annasOwn, addresses(51)));

    assertThat(JsonPath.<List<Object>>read(fifty, "$.added")).hasSize(50);
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<String>read(refused, "$.params.errors[0].field")).isEqualTo("links");
  }

  private static String[] addresses(int count) {
    return IntStream.range(0, count)
        .mapToObj(i -> "https://example.com/many/" + i)
        .toArray(String[]::new);
  }

  @Test
  void linksAnAssistantAddsLeaveTheLastUsedFolderAlone() throws Exception {
    assertThat(lastFolder(anna)).isEqualTo(annasOwn.toString());

    call(clients.assistantOf(anna), "add_links", links(cinema, "https://example.com/a"));

    assertThat(lastFolder(anna)).isEqualTo(annasOwn.toString());
  }

  private static Object lastFolder(Browser device) throws Exception {
    List<Map<String, Object>> rows = SyncRequests.changes(device, "last_folder");
    assertThat(rows).hasSize(1);
    return JsonPath.read(rows.get(0), "$.fields.folderId");
  }

  @Test
  void updateLinkChangesOnlyTheFieldsGivenAndNullClears() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    String changed =
        call(annas, "update_link", Map.of("linkId", film.toString(), "title", "Дюна 2"));

    assertThat(JsonPath.<String>read(changed, "$.link.title")).isEqualTo("Дюна 2");
    assertThat(JsonPath.<String>read(changed, "$.link.url")).isEqualTo(APP + "/links/" + film);
    assertThat(JsonPath.<String>read(changed, "$.link.folder.name")).isEqualTo("Кино");
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", "Дюна 2")
        .containsEntry("note", "На выходные")
        .containsEntry("address", "https://example.com/film")
        .containsEntry("folderId", cinema.toString());

    String cleared =
        McpClients.callRaw(
            port,
            McpClients.claudeTokenOf(mvc, anna),
            "update_link",
            "{\"linkId\":\"%s\",\"note\":null}".formatted(film));

    assertThat(JsonPath.<Map<String, Object>>read(cleared, "$.link"))
        .doesNotContainKey("note")
        .containsEntry("address", "https://example.com/film");
    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("note", null);
    // The log names the Link as it was called when the Assistant changed it.
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder("Изменил ссылку «Дюна 2»", "Изменил ссылку «Дюна»");
    assertThat(actions(anna, "url"))
        .containsExactly(APP + "/links/" + film, APP + "/links/" + film);
  }

  @Test
  void updateLinkSetsAndClearsTheDescription() throws Exception {
    pageSays(film, null, "О пустыне");
    McpSyncClient annas = clients.assistantOf(anna);

    String set = call(annas, "update_link", described("Первая серия\n\nПро червей"));

    assertThat(JsonPath.<Map<String, Object>>read(set, "$.link"))
        .containsEntry("description", "Первая серия\n\nПро червей")
        .containsEntry("title", "Дюна")
        .containsEntry("note", "На выходные");
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("description", "Первая серия\n\nПро червей");

    String cleared = call(annas, "update_link", described(null));

    assertThat(JsonPath.<String>read(cleared, "$.link.description")).isEqualTo("О пустыне");
    assertThat(SyncRequests.fields(anna, "link", film)).containsEntry("description", null);
    assertThat(summaries(anna)).containsExactly("Изменил ссылку «Дюна»", "Изменил ссылку «Дюна»");
  }

  @Test
  void updateLinkWithTheTextsThatAreThereWritesAndLogsNothing() throws Exception {
    pageSays(gift, "Шарф на зиму", "Из шерсти");
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"description\":\"Первая серия\"}"));
    McpSyncClient annas = clients.assistantOf(anna);
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    call(annas, "update_link", described(" Первая серия "));
    String shown =
        call(
            annas,
            "update_link",
            Map.of("linkId", gift.toString(), "title", "Шарф на зиму", "description", "Из шерсти"));

    assertThat(JsonPath.<Map<String, Object>>read(shown, "$.link"))
        .containsEntry("title", "Шарф на зиму")
        .containsEntry("description", "Из шерсти");
    assertThat(SyncRequests.version(SyncRequests.pull(anna, 0))).isEqualTo(before);
    assertThat(summaries(anna)).isEmpty();
  }

  /** The Member wrote them first; the page then gave the very same. */
  @Test
  void updateLinkWithTheMembersOwnTextsThatThePageGivesTooWritesAndLogsNothing() throws Exception {
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"description\":\"Первая серия\"}"));
    pageSays(film, "Дюна", "Первая серия");
    McpSyncClient annas = clients.assistantOf(anna);
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    call(annas, "update_link", withText(film, "title", "Дюна"));
    call(annas, "update_link", described("Первая серия"));
    String cleared = call(annas, "update_link", described(null));

    assertThat(JsonPath.<Map<String, Object>>read(cleared, "$.link"))
        .containsEntry("title", "Дюна")
        .containsEntry("description", "Первая серия");
    assertThat(SyncRequests.version(SyncRequests.pull(anna, 0))).isEqualTo(before);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void updateLinkJudgesEachTextByItselfWhenSeveralFieldsAreSent() throws Exception {
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"description\":\"Первая серия\"}"));
    pageSays(film, "Дюна", "О пустыне");
    McpSyncClient annas = clients.assistantOf(anna);

    // The title is the page's and their own already; the description only the page's.
    call(
        annas,
        "update_link",
        Map.of(
            "linkId",
            film.toString(),
            "title",
            "Дюна",
            "description",
            "О пустыне",
            "note",
            "В субботу"));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", "Дюна")
        .containsEntry("description", null)
        .containsEntry("note", "В субботу");
    assertThat(summaries(anna)).containsExactly("Изменил ссылку «Дюна»");
  }

  @Test
  void updateLinkRefusesATooLongDescription() throws Exception {
    String refused = error(clients.assistantOf(anna), "update_link", described("я".repeat(4001)));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<List<Map<String, Object>>>read(refused, "$.params.errors"))
        .containsExactly(Map.of("field", "description", "code", "too_long"));
  }

  /** {@code update_link} of the film with this description, {@code null} to clear it. */
  private Map<String, Object> described(String description) {
    return withText(film, "description", description);
  }

  /** {@code update_link} of one text, {@code null} to clear it. */
  private static Map<String, Object> withText(UUID link, String field, String text) {
    Map<String, Object> update = new HashMap<>();
    update.put("linkId", link.toString());
    update.put(field, text);
    return update;
  }

  /** What the server read of the Link's page, as it writes it (links.LinkPreviewsTest). */
  private void pageSays(UUID link, String title, String description) {
    jdbc.update(
        "UPDATE link SET page_title = ?, page_description = ? WHERE id = ?",
        title,
        description,
        link);
  }

  @Test
  void addLinksTakesNoDescription() throws Exception {
    assertThat(clients.assistantOf(anna).listTools().tools())
        .filteredOn(tool -> tool.name().equals("add_links"))
        .singleElement()
        .satisfies(
            tool ->
                assertThat(
                        JsonPath.<Map<String, Object>>read(
                            tool.inputSchema().properties(), "$.links.items.properties"))
                    .containsOnlyKeys("address", "title", "note"));
  }

  @Test
  void updateLinkOffersNoAddressAndAnotherOneIsRefused() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);

    assertThat(annas.listTools().tools())
        .filteredOn(tool -> tool.name().equals("update_link"))
        .singleElement()
        .satisfies(
            tool -> {
              assertThat(tool.inputSchema().properties())
                  .containsOnlyKeys("linkId", "title", "description", "note", "folderId");
              assertThat(tool.description()).doesNotContain("address");
            });
    // An Assistant that read the tools before the address was fixed.
    String refused =
        error(
            annas,
            "update_link",
            Map.of("linkId", film.toString(), "title", "Х", "address", "https://example.com/2"));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("link.address_immutable");
    assertThat(JsonPath.<String>read(refused, "$.message")).contains("адрес");
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", "Дюна")
        .containsEntry("address", "https://example.com/film");
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void updateLinkMovesALinkToAnotherFolder() throws Exception {
    McpSyncClient annas = clients.assistantOf(anna);
    Map<String, Object> move =
        Map.of("linkId", film.toString(), "folderId", annasOwn.toString(), "title", "Дюна");

    String moved = call(annas, "update_link", move);
    call(annas, "update_link", move);
    call(
        annas,
        "update_link",
        Map.of("linkId", film.toString(), "folderId", cinema.toString(), "title", "Дюна 2"));

    assertThat(JsonPath.<String>read(moved, "$.link.folder.id")).isEqualTo(annasOwn.toString());
    assertThat(SyncRequests.fields(boris, "link", film)).containsEntry("title", "Дюна 2");
    // Moved again to where it is, it writes and logs nothing.
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Изменил ссылку «Дюна» и перенёс в «Кино»", "Перенёс ссылку «Дюна» в «Анино»");
  }

  @Test
  void anotherMembersLinkNeverMovesFromASharedFolderIntoAPrivateOne() throws Exception {
    UUID borisOwn = UUID.randomUUID();
    pushApplied(boris, folder(borisOwn, "Борино", "PRIVATE"));

    assertThat(
            code(
                clients.assistantOf(boris),
                "update_link",
                Map.of("linkId", film.toString(), "folderId", borisOwn.toString())))
        .isEqualTo("link.creator_only_to_private");
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("folderId", cinema.toString());
    assertThat(summaries(boris)).isEmpty();
  }
}
