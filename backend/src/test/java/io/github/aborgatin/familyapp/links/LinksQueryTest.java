package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderPin;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.RuleCases;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.lists.Visibility;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The {@code links} query API other modules use (spec #235, ticket #262). Members write through the
 * sync push; the API is called as another module would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class LinksQueryTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired Links links;

  Browser anna;
  Browser boris;
  UUID annaId;
  UUID borisId;
  final UUID cinema = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID film = UUID.randomUUID();
  final UUID gift = UUID.randomUUID();

  @BeforeEach
  void aSharedAndAPrivateFolder() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = UUID.fromString(SyncRequests.memberId(anna));
    borisId = UUID.fromString(SyncRequests.memberId(boris));
    pushApplied(anna, folder(cinema, "Кино", "SHARED"), folder(annasOwn, "Анино", "PRIVATE"));
    pushApplied(
        anna,
        link(film, cinema, "https://example.com/film"),
        link(gift, annasOwn, "https://example.com/gift"));
  }

  @Test
  void aFolderIsFoundWithWhoSeesIt() throws Exception {
    assertThat(links.folder(cinema))
        .contains(
            new FolderSummary(cinema, "Кино", Visibility.SHARED, annaId, List.of(annaId, borisId)));
    assertThat(links.folder(annasOwn).orElseThrow().seenBy()).containsExactly(annaId);
    assertThat(links.folder(annasOwn).orElseThrow().isPrivate()).isTrue();
    assertThat(links.folderDeleted(cinema)).isFalse();

    pushApplied(anna, SyncRequests.delete("folder", cinema));

    assertThat(links.folder(cinema)).isEmpty();
    assertThat(links.folderDeleted(cinema)).isTrue();
    assertThat(links.folder(UUID.randomUUID())).isEmpty();
    assertThat(links.folderDeleted(UUID.randomUUID())).isFalse();
  }

  @Test
  void linksAreFoundWhereTheyAreNowWithWhoSeesThem() throws Exception {
    UUID gone = UUID.randomUUID();
    pushApplied(
        anna,
        link(gone, cinema, "https://example.com/gone"),
        SyncRequests.delete("link", gone),
        move(film, annasOwn),
        move(gift, cinema));

    assertThat(links.links(List.of(film, gift, gone, UUID.randomUUID())))
        .containsOnlyKeys(film, gift)
        .hasEntrySatisfying(
            film,
            link -> {
              assertThat(link.folderId()).isEqualTo(annasOwn);
              assertThat(link.creatorId()).isEqualTo(annaId);
              assertThat(link.seenBy()).containsExactly(annaId);
            })
        .hasEntrySatisfying(
            gift, link -> assertThat(link.seenBy()).containsExactlyInAnyOrder(annaId, borisId));
    assertThat(links.link(film, annaId)).isPresent();
    assertThat(links.link(film, borisId)).isEmpty();
    assertThat(links.link(gift, borisId)).isPresent();
    assertThat(links.link(gone, annaId)).isEmpty();
  }

  @Test
  void aLinkIsCalledByItsTitleThenItsNoteThenItsAddress() throws Exception {
    assertThat(shownName()).isEqualTo("https://example.com/film");
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"note\":\"На выходные\"}"));
    assertThat(shownName()).isEqualTo("На выходные");
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"title\":\"Дюна\"}"));
    assertThat(shownName()).isEqualTo("Дюна");
  }

  @Test
  void aMembersFoldersAreThoseTheySeePinnedFirstThenByName() throws Exception {
    UUID yolka = UUID.randomUUID();
    UUID boriss = UUID.randomUUID();
    pushApplied(anna, folder(yolka, "Ёлка", "SHARED"), folderPin(UUID.randomUUID(), cinema));
    pushApplied(boris, folder(boriss, "Борино", "PRIVATE"));

    assertThat(links.foldersSeenBy(annaId))
        .extracting(SeenFolder::name)
        .containsExactly("Кино", "Анино", "Ёлка", "Моё");
    assertThat(links.foldersSeenBy(annaId).get(0))
        .isEqualTo(new SeenFolder(cinema, "Кино", Visibility.SHARED, annaId, true, 1));
    assertThat(links.foldersSeenBy(borisId))
        .extracting(SeenFolder::name)
        .containsExactly("Борино", "Ёлка", "Кино");
    assertThat(links.foldersSeenBy(borisId)).noneMatch(SeenFolder::pinned);
  }

  @Test
  void aFoldersContentsAreItsLinksNewestFirst() throws Exception {
    UUID later = UUID.randomUUID();
    pushApplied(boris, link(later, cinema, "https://example.com/later"));

    FolderContents contents = links.contents(cinema, borisId);

    assertThat(contents.folder().links()).isEqualTo(2);
    assertThat(contents.links()).extracting(SavedLink::id).containsExactly(later, film);
    assertThatThrownBy(() -> links.contents(annasOwn, borisId))
        .isInstanceOfSatisfying(
            ApiException.class, e -> assertThat(e.error().code()).isEqualTo("folder.not_found"));
  }

  @Test
  void searchLooksAtTitleNoteAndAddressOfTheLinksAMemberSees() throws Exception {
    UUID tree = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert("link", film, "{\"title\":\"Зелёная миля\"}"),
        SyncRequests.upsert("link", gift, "{\"note\":\"Зеленый шарф\"}"),
        link(tree, cinema, "https://shop.example/ELKA"));

    assertThat(found(annaId, " ЗЕЛЕН ")).containsExactly(gift, film);
    assertThat(found(annaId, "зелён")).containsExactly(gift, film);
    // ё as a Mac's file names have it: е with a combining diaeresis.
    assertThat(found(annaId, "зеле\u0308н")).containsExactly(gift, film);
    assertThat(found(borisId, "зелен")).containsExactly(film);
    assertThat(found(borisId, "elka")).containsExactly(tree);
    assertThat(found(annaId, "поезд")).isEmpty();
    assertThat(found(annaId, "  ")).isEmpty();
  }

  static Stream<Arguments> searchFindsWhatTheAppFinds() {
    return RuleCases.of("shared/cases/linkSearch.json", "cases");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void searchFindsWhatTheAppFinds(String name, JsonNode rule) throws Exception {
    pushApplied(anna, SyncRequests.delete("link", film), SyncRequests.delete("link", gift));
    Map<UUID, String> titles = new HashMap<>();
    List<JsonNode> saved =
        RuleCases.of("shared/cases/linkSearch.json", "links")
            .map(each -> (JsonNode) each.get()[1])
            .toList();
    for (JsonNode each : saved) {
      UUID id = UUID.randomUUID();
      titles.put(id, each.path("title").asText());
      ObjectNode fields = each.deepCopy();
      fields.remove("kept");
      fields.put("folderId", cinema.toString());
      pushApplied(anna, SyncRequests.upsert("link", id, fields.toString()));
      if (each.has("kept")) {
        List<String> posts = new ArrayList<>();
        each.path("kept").path("posts").forEach(post -> posts.add(post.asText()));
        KeptPageRows.insert(jdbc, id, each.path("kept").path("author").asText(), posts);
      }
    }
    List<String> expected = new ArrayList<>();
    rule.path("found").forEach(title -> expected.add(title.asText()));

    assertThat(found(borisId, rule.path("search").asText()))
        .extracting(titles::get)
        .containsExactlyElementsOf(expected);
  }

  @Test
  void aKeptPageIsSearchedOnlyWhereTheMemberSeesItsLinkAndUntilItIsDeleted() throws Exception {
    KeptPageRows.insert(jdbc, film, "olga.hike", List.of("Котелок"));
    KeptPageRows.insert(jdbc, gift, "olga.hike", List.of("Котелок"));

    assertThat(found(annaId, "котелок")).containsExactlyInAnyOrder(film, gift);
    assertThat(found(borisId, "котелок")).containsExactly(film);
    assertThat(found(borisId, "olga")).containsExactly(film);

    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    assertThat(found(borisId, "котелок")).isEmpty();

    UUID page = jdbc.queryForObject("SELECT id FROM kept_page WHERE link_id = ?", UUID.class, film);
    pushApplied(anna, SyncRequests.delete("kept_page", page));
    assertThat(found(annaId, "котелок")).containsExactly(gift);
  }

  @Test
  void theFolderUsedLastIsOfferedFirstWhileTheMemberSeesIt() throws Exception {
    pushApplied(boris, link(UUID.randomUUID(), cinema, "https://example.com/b"));
    assertThat(offered(annaId)).isEqualTo("Анино");
    assertThat(offered(borisId)).isEqualTo("Кино");

    // Gone: «Моё», also renamed; Anna started with one, Boris (added by the fixture) without.
    pushApplied(anna, SyncRequests.delete("folder", annasOwn));
    assertThat(offered(annaId)).isEqualTo("Моё");
    UUID home = UUID.randomUUID();
    pushApplied(anna, folder(home, "Дом", "SHARED"), folderVisibility(cinema, "PRIVATE"));
    assertThat(offered(borisId)).isEqualTo("Дом");
    pushApplied(anna, folderVisibility(cinema, "SHARED"));
    assertThat(offered(borisId)).isEqualTo("Кино");

    pushApplied(anna, SyncRequests.delete("folder", home), SyncRequests.delete("folder", cinema));
    assertThat(links.folderToOfferFirst(borisId)).isEmpty();
  }

  @Test
  void anotherMembersStartingFolderIsNotMine() throws Exception {
    UUID started =
        links.foldersSeenBy(annaId).stream()
            .filter(seen -> seen.name().equals("Моё"))
            .findFirst()
            .orElseThrow()
            .id();
    pushApplied(anna, folderVisibility(started, "SHARED"));

    assertThat(offered(borisId)).isEqualTo("Кино");
  }

  private String shownName() {
    return links.links(List.of(film)).get(film).shownName();
  }

  private String offered(UUID memberId) {
    return links.folderToOfferFirst(memberId).orElseThrow().name();
  }

  private List<UUID> found(UUID memberId, String text) {
    return links.search(memberId, text).stream().map(SavedLink::id).toList();
  }
}
