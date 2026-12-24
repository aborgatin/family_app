package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.address;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * A Link's preview (spec #235, ticket #263): the title, description and picture of its page, read
 * some time after it is saved, through the pull and {@code GET /api/links/pictures/{id}}.
 */
class LinkPreviewsTest extends PreviewTest {

  static final String FILM = "http://kino.example/film";
  static final String REEL = "http://www.instagram.com/reel/abc/";
  static final String POSTER = "http://kino.example/poster.jpg";
  static final String FILM_PAGE =
      """
      <html><head><title>Дюна — Кино</title>
      <meta property="og:title" content="Дюна: часть &laquo;третья&raquo;">
      <meta property="og:image" content="/poster.jpg"></head><body>…</body></html>
      """;

  @Autowired Links links;

  /** The page of the film, with its poster, is there. */
  void filmIsOnline() {
    internet.page(FILM, FILM_PAGE);
    internet.answers(POSTER, 200, "image/jpeg", Photos.jpeg(1200, 630));
  }

  /** Saves the Link of the film and waits for its preview; the picture's id. */
  String savedWithPicture() throws Exception {
    filmIsOnline();
    save(FILM);
    awaitTitle("Дюна: часть «третья»");
    return (String) field(film, "pictureId");
  }

  void awaitNoFiles() throws Exception {
    LockWaits.waitUntil(() -> files.keys().isEmpty());
  }

  @Test
  void aSavedLinkGetsItsPagesTitleAndASmallPictureOnBothDevices() throws Exception {
    String picture = savedWithPicture();

    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("title", null)
        .containsEntry("address", FILM)
        .containsEntry("folderId", cinema.toString());
    MockHttpServletResponse response =
        boris.get("/api/links/pictures/" + picture).andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(200);
    assertThat(response.getHeaders("Content-Type")).containsExactly("image/jpeg");
    assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store");
    assertThat(response.getHeaders("X-Content-Type-Options")).containsExactly("nosniff");
    assertThat(response.getHeaders("Content-Disposition"))
        .containsExactly("attachment; filename=\"picture.jpg\"");
    BufferedImage shown = Photos.read(response.getContentAsByteArray());
    assertThat(shown.getWidth()).isEqualTo(320);
    assertThat(shown.getHeight()).isEqualTo(168);
    assertThat(statusOf(anna, picture)).isEqualTo(200);
  }

  @Test
  void onlyTheSmallPictureIsStoredEncryptedUnderAPrefixOfItsOwn() throws Exception {
    internet.page(FILM, FILM_PAGE);
    internet.answers(POSTER, 200, "image/jpeg", Photos.noise(1000, 1000));
    save(FILM);
    awaitTitle("Дюна: часть «третья»");

    String key = "link-pictures/" + field(film, "pictureId");
    assertThat(files.keys()).containsExactly(key);
    byte[] stored = files.object(key).orElseThrow();
    assertThat(stored.length).isLessThan(41 * 1024);
    assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("JFIF");
  }

  @Test
  void savingDoesNotWaitForThePageNorHoldUpOtherWrites() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);

    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"note\":\"На выходные\"}"));
    assertThat(field(film, "pageTitle")).isNull();
    answer.countDown();

    awaitTitle("Дюна: часть «третья»");
    assertThat(field(film, "note")).isEqualTo("На выходные");
  }

  /** The page answers {@link #FILM_PAGE} once {@code answer} is counted down. */
  void slowly(String address, CountDownLatch reading, CountDownLatch answer) {
    internet.handles(
        address,
        exchange -> {
          reading.countDown();
          try {
            assertThat(answer.await(10, TimeUnit.SECONDS)).isTrue();
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          byte[] page = FILM_PAGE.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
          exchange.sendResponseHeaders(200, page.length);
          exchange.getResponseBody().write(page);
        });
  }

  @Test
  void aTitleWrittenWhileThePageWasReadStaysAndClearedGivesWayToThePages() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);
    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();

    pushApplied(boris, SyncRequests.upsert("link", film, "{\"title\":\"Моя Дюна\"}"));
    answer.countDown();

    awaitTitle("Дюна: часть «третья»");
    assertThat(field(film, "title")).isEqualTo("Моя Дюна");
    assertThat(shownName()).isEqualTo("Моя Дюна");
    pushApplied(boris, SyncRequests.upsert("link", film, "{\"title\":null}"));
    assertThat(shownName()).isEqualTo("Дюна: часть «третья»");
  }

  String shownName() {
    return links.links(List.of(film)).get(film).shownName();
  }

  @Test
  void theTitleShownIsWhatIsReadAndSearched() throws Exception {
    savedWithPicture();
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"note\":\"Посмотреть\"}"));
    UUID annaId = UUID.fromString(SyncRequests.memberId(anna));

    assertThat(shownName()).isEqualTo("Дюна: часть «третья»");
    assertThat(links.search(annaId, "ТРЕТЬЯ")).extracting(SavedLink::id).containsExactly(film);

    // Under a title of the Member's own the page's isn't shown, so it isn't found.
    pushApplied(anna, SyncRequests.upsert("link", film, "{\"title\":\"Песок\"}"));
    assertThat(links.search(annaId, "третья")).isEmpty();
    assertThat(links.search(annaId, "песок")).extracting(SavedLink::id).containsExactly(film);
  }

  @Test
  void aPreviewIsNotALinkAddedAndLeavesTheFolderUsedLast() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);
    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
    pushApplied(anna, link(UUID.randomUUID(), annasOwn, "http://nowhere.example/"));
    answer.countDown();

    awaitTitle("Дюна: часть «третья»");

    assertThat(added.events).hasSize(2);
    assertThat(SyncRequests.changes(anna, "last_folder"))
        .singleElement()
        .extracting(row -> row.get("fields"))
        .isEqualTo(Map.of("folderId", annasOwn.toString()));
  }

  @Test
  void aMoveWhileThePageIsReadHolds() throws Exception {
    filmIsOnline();
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);
    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();

    pushApplied(anna, move(film, annasOwn));
    answer.countDown();

    LockWaits.waitUntil(() -> annasFilm().get("pageTitle") != null);
    assertThat(annasFilm()).containsEntry("folderId", annasOwn.toString());
    assertThat(statusOf(anna, annasFilm().get("pictureId"))).isEqualTo(200);
    assertThat(statusOf(boris, annasFilm().get("pictureId"))).isEqualTo(404);
  }

  Map<String, Object> annasFilm() {
    try {
      return SyncRequests.fields(anna, "link", film);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void aLinkDeletedWhileItsPageIsReadStaysDeletedAndLeavesNoFile() throws Exception {
    filmIsOnline();
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);
    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    pushApplied(boris, SyncRequests.delete("link", film));
    answer.countDown();
    previewsRead();

    assertThat(internet.requests(POSTER)).isEqualTo(1);
    assertThat(SyncRequests.change(anna, before, "link", film)).containsEntry("deleted", true);
    awaitNoFiles();
  }

  @Test
  void aPushOfTheAddressReadsNoPageAgain() throws Exception {
    String picture = savedWithPicture();

    SyncRequests.push(boris, address(film, "http://books.example/dune"))
        .andExpect(jsonPath("$.results[*].code", contains("link.address_immutable")));
    pushApplied(
        boris,
        address(film, FILM),
        SyncRequests.upsert("link", film, "{\"pageTitle\":\"Моё\",\"pictureId\":null}"));
    previewsRead();

    assertThat(field(film, "pageTitle")).isEqualTo("Дюна: часть «третья»");
    assertThat(field(film, "pictureId")).isEqualTo(picture);
    assertThat(internet.requests(FILM)).isEqualTo(1);
  }

  @Test
  void deletingTheLinkDeletesThePicture() throws Exception {
    String picture = savedWithPicture();

    pushApplied(boris, SyncRequests.delete("link", film));

    assertThat(statusOf(anna, picture)).isEqualTo(404);
    awaitNoFiles();
  }

  @Test
  void deletingTheFolderDeletesThePicturesOfItsLinks() throws Exception {
    String picture = savedWithPicture();

    pushApplied(anna, SyncRequests.delete("folder", cinema));

    assertThat(statusOf(anna, picture)).isEqualTo(404);
    awaitNoFiles();
  }

  @Test
  void aRefusedDeleteKeepsThePicture() throws Exception {
    String picture = savedWithPicture();

    SyncRequests.push(boris, SyncRequests.delete("folder", cinema)); // Anna's: folder.owner_only

    assertThat(statusOf(boris, picture)).isEqualTo(200);
  }

  @Test
  void aPictureIsServedOnlyToAMemberWhoSeesTheLink() throws Exception {
    String picture = savedWithPicture();
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));

    assertThat(statusOf(anna, picture)).isEqualTo(200);
    MockHttpServletResponse refused =
        boris.get("/api/links/pictures/" + picture).andReturn().getResponse();
    assertThat(refused.getStatus()).isEqualTo(404);
    assertThat(refused.getContentAsString()).contains("link.picture_not_found");
    assertThat(statusOf(anna, UUID.randomUUID())).isEqualTo(404);
    files.lose("link-pictures/" + picture);
    assertThat(statusOf(anna, picture)).isEqualTo(404);
  }

  @Test
  void youTubeIsAskedThroughItsOembed() throws Exception {
    String video = "https://youtu.be/dune?t=1";
    internet.answers(
        "https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fyoutu.be%2Fdune%3Ft%3D1",
        200,
        "application/json",
        """
        {"title":"Дюна — трейлер","thumbnail_url":"https://i.ytimg.com/vi/dune/hqdefault.jpg"}
        """
            .getBytes(StandardCharsets.UTF_8));
    internet.answers(
        "https://i.ytimg.com/vi/dune/hqdefault.jpg", 200, "image/jpeg", Photos.jpeg(480, 360));

    save(video);

    awaitTitle("Дюна — трейлер");
    assertThat(statusOf(boris, field(film, "pictureId"))).isEqualTo(200);
    assertThat(internet.requests()).hasSize(2);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          <title> Просто   страница </title> | Просто страница
          <meta name="twitter:title" content="Из твиттера"><title>Другое</title> | Из твиттера
          <meta property="og:title" content=" "><title>Запасное</title> | Запасное
          <h1>Без названия</h1> |
          """)
  void theTitleIsWhatThePageSaysOfItself(String html, String title) throws Exception {
    internet.page(FILM, html);

    save(FILM);
    previewsRead();

    assertThat(field(film, "pageTitle")).isEqualTo(title);
  }

  @Test
  void aLongTitleIsCutAndWholeInTheDescriptionWithoutControlCharacters() throws Exception {
    internet.page(FILM, "<title>&#1;🎬&#x202E;" + "я".repeat(400) + "</title>");

    save(FILM);
    awaitTitle("🎬" + "я".repeat(58) + "…");
    assertThat(field(film, "pageDescription")).isEqualTo("🎬" + "я".repeat(400));
  }

  static final String POST_TEXT =
      "Кухня Пример: Сырники за 15 минут\nТворог, яйцо, мука\n\nЖарить на среднем огне";

  /** A made-up post, as Instagram's page gives one. */
  void postIsOnline() {
    internet.page(
        REEL,
        """
        <title>Instagram</title><meta property="og:site_name" content="Instagram">
        <meta property="og:title" content="Кухня Пример в Instagram : &quot;Сырники за 15 минут
        Творог, яйцо, мука

        Жарить на среднем огне

        #сырники #завтрак&quot;">
        """);
  }

  @Test
  void aPostGivesAShortTitleAndItsWholeTextToWhoSeesTheLink() throws Exception {
    postIsOnline();
    save(REEL);
    awaitTitle("Сырники за 15 минут…");

    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageDescription", POST_TEXT)
        .containsEntry("description", null)
        .containsEntry("title", null)
        .containsEntry("note", null);

    long before = SyncRequests.version(SyncRequests.pull(boris, 0));
    pushApplied(anna, move(film, annasOwn));

    assertThat(annasFilm()).containsEntry("pageDescription", POST_TEXT);
    assertThat(SyncRequests.change(boris, before, "link", film))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
  }

  @Test
  void aPushOfThePagesDescriptionIsLeftOutAndTheMembersOwnWins() throws Exception {
    postIsOnline();
    save(REEL);
    awaitTitle("Сырники за 15 минут…");

    pushApplied(boris, SyncRequests.upsert("link", film, "{\"pageDescription\":\"Чужое\"}"));
    assertThat(field(film, "pageDescription")).isEqualTo(POST_TEXT);
    assertThat(shownDescription()).isEqualTo(POST_TEXT);

    pushApplied(boris, SyncRequests.upsert("link", film, "{\"description\":\" Наше \"}"));
    assertThat(field(film, "description")).isEqualTo("Наше");
    assertThat(field(film, "pageDescription")).isEqualTo(POST_TEXT);
    assertThat(shownDescription()).isEqualTo("Наше");

    pushApplied(boris, SyncRequests.upsert("link", film, "{\"description\":null}"));
    assertThat(shownDescription()).isEqualTo(POST_TEXT);
  }

  @Test
  void aTextEqualToThePagesIsNotKeptAsTheMembersOwn() throws Exception {
    postIsOnline();
    save(REEL);
    awaitTitle("Сырники за 15 минут…");
    pushApplied(
        boris,
        SyncRequests.upsert("link", film, "{\"title\":\"Завтрак\",\"description\":\"Наше\"}"));

    pushApplied(
        boris,
        SyncRequests.upsert("link", film, "{\"title\":\" Сырники за 15 минут… \"}"),
        SyncRequests.upsert(
            "link", film, "{\"description\":\"%s\"}".formatted(POST_TEXT.replace("\n", "\\n"))));

    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("title", null)
        .containsEntry("description", null)
        .containsEntry("pageTitle", "Сырники за 15 минут…")
        .containsEntry("pageDescription", POST_TEXT);
  }

  @Test
  void textsWrittenWhileThePageWasReadStay() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    slowly(FILM, reading, answer);
    save(FILM);
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();

    pushApplied(
        boris,
        SyncRequests.upsert(
            "link",
            film,
            "{\"title\":\"%s\",\"description\":\"Наше\"}".formatted("я".repeat(300))));
    answer.countDown();

    awaitTitle("Дюна: часть «третья»");
    assertThat(field(film, "title")).isEqualTo("я".repeat(300));
    assertThat(field(film, "description")).isEqualTo("Наше");
  }

  @Test
  void theSearchLooksInTheDescriptionShown() throws Exception {
    postIsOnline();
    save(REEL);
    awaitTitle("Сырники за 15 минут…");
    UUID annaId = UUID.fromString(SyncRequests.memberId(anna));

    assertThat(links.search(annaId, "среднем ОГНЕ")).extracting(SavedLink::id).contains(film);
    assertThat(links.search(annaId, "завтрак")).isEmpty();

    pushApplied(anna, SyncRequests.upsert("link", film, "{\"description\":\"К чаю\"}"));
    assertThat(links.search(annaId, "огне")).isEmpty();
    assertThat(links.search(annaId, "к чаю")).extracting(SavedLink::id).containsExactly(film);
  }

  String shownDescription() {
    return links.links(List.of(film)).get(film).shownDescription();
  }

  @Test
  void aPageInAnotherEncodingIsReadInItsOwn() throws Exception {
    internet.answers(
        FILM,
        200,
        "text/html",
        "<meta charset=windows-1251><title>Дюна</title>"
            .getBytes(java.nio.charset.Charset.forName("windows-1251")));

    save(FILM);

    awaitTitle("Дюна");
  }

  @Test
  void anAddressWithCyrillicAndSignsOfItsOwnIsReadToo() throws Exception {
    internet.page(
        "http://xn--e1afmkfd.xn--p1ai/%D0%9F%D1%83%D1%82%D1%8C?q=a%7Cb%20c", "<title>Путь</title>");

    save("http://пример.рф/Путь?q=a|b%20c#часть");

    awaitTitle("Путь");
  }

  /** What Instagram gives a stranger: its own name, or its login page. */
  @ParameterizedTest
  @ValueSource(strings = {"Instagram", " instagram "})
  void aPageThatOnlyNamesItsSiteGivesNothing(String title) throws Exception {
    internet.page(
        REEL,
        "<title>%s</title><meta property=\"og:image\" content=\"/logo.png\">".formatted(title));

    save(REEL);
    previewsRead();

    assertThat(field(film, "pageTitle")).isNull();
    assertThat(field(film, "pictureId")).isNull();
  }

  @Test
  void aRedirectToALoginPageGivesNothing() throws Exception {
    internet.redirects(REEL, "/accounts/login/?next=%2Freel%2Fabc%2F");
    internet.page(
        "http://www.instagram.com/accounts/login/?next=%2Freel%2Fabc%2F",
        "<title>Login • Instagram</title>");

    save(REEL);
    previewsRead();

    assertThat(internet.requests()).hasSize(3);
    assertThat(field(film, "pageTitle")).isNull();
  }

  @Test
  void aPageThatIsNotThereIsNotAskedAgain() throws Exception {
    internet.answers(
        FILM, 404, "text/html", "<title>Not found</title>".getBytes(StandardCharsets.UTF_8));

    save(FILM);
    previewsRead();
    clock.later(Duration.ofDays(2));
    previewsRead();

    assertThat(field(film, "pageTitle")).isNull();
    assertThat(internet.requests(FILM)).isEqualTo(1);
  }

  @Test
  void aSiteInTroubleIsAskedAgainLaterButNotForever() throws Exception {
    internet.answers(FILM, 503, "text/html", new byte[0]);
    save(FILM);
    previewsRead();
    previewsRead();
    assertThat(internet.requests(FILM)).isEqualTo(1);

    for (int day = 0; day < 5; day++) {
      clock.later(Duration.ofDays(1));
      previewsRead();
      previewsRead();
    }

    assertThat(internet.requests(FILM)).isEqualTo(3);
    assertThat(field(film, "pageTitle")).isNull();
  }

  @Test
  void aSiteBackFromTroubleGivesThePreview() throws Exception {
    internet.answers(FILM, 503, "text/html", new byte[0]);
    save(FILM);
    previewsRead();

    filmIsOnline();
    clock.later(Duration.ofMinutes(2));
    previewsRead();

    awaitTitle("Дюна: часть «третья»");
  }
}
