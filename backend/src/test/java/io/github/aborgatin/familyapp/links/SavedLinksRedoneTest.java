package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.links.InstallationBeforeShortTitles.Running;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Links saved before short titles look like new ones after the update (spec #279 "Links already
 * saved, once", ticket #283): on a database of the release before, through the pull.
 */
class SavedLinksRedoneTest {

  static final String SOUP = "http://www.instagram.com/p/soup/";
  static final String SOUP_PAGE =
      """
      <title>Instagram</title>
      <meta property="og:title" content="Кухня Пример в Instagram : &quot;Суп за 20 минут
      Тыква, сливки

      #суп #тыква&quot;">
      """;
  static final String SOUP_STORED =
      "Кухня Пример в Instagram : \"Суп за 20 минут Тыква, сливки #суп #тыква\"";
  static final String WALK = "http://www.instagram.com/reel/walk/";

  /** As the release before stored a long one: on one line, cut at 300 characters without «…». */
  static final String WALK_STORED =
      "Пётр Примеров в Instagram : \"Гуляли вокруг озера и нашли тропу, о которой никто не знал. "
          + "д".repeat(212);

  static final String WALK_TITLE = "Гуляли вокруг озера и нашли тропу, о которой никто не знал…";
  static final String WALK_DESCRIPTION =
      "Пётр Примеров: Гуляли вокруг озера и нашли тропу, о которой никто не знал. "
          + "д".repeat(212);
  static final String ARTICLE = "http://news.example/article";
  static final String ARTICLE_STORED =
      "Как выбрать велосипед для ребёнка: размер колёс, вес рамы и тормоза — Пример";
  static final String ARTICLE_TITLE =
      "Как выбрать велосипед для ребёнка: размер колёс, вес рамы и…";

  final InstallationBeforeShortTitles installation = new InstallationBeforeShortTitles();

  /** Saved last, so once it is redone every other one was tried. */
  UUID last() {
    return installation.link("http://last.example/", ARTICLE_STORED, null);
  }

  static void awaitRedone(Running app, UUID link) throws Exception {
    LockWaits.waitUntil(() -> app.field(link, "pageDescription") != null);
  }

  /** Waits until a Link saved now has its preview: whatever was due before is tried by then. */
  void newLinkRead(Running app) throws Exception {
    // The first may be read before what is due; the second, saved after that, no more is.
    for (int i = 0; i < 2; i++) {
      PreviewTest.markerRead(app.anna(), app.internet(), installation.cinema);
    }
  }

  @Test
  void aPostsPageIsReadAgainForItsTextsAndPicture() throws Exception {
    UUID oldPicture = installation.picture();
    UUID soup = installation.link(SOUP, SOUP_STORED, oldPicture);
    UUID neverRead = installation.link(SOUP + "?a", null, null);
    // The app was stopped in the last of its tries.
    UUID triesOver = installation.waitingLink(SOUP + "?b", 3);
    UUID keptPicture = installation.picture();
    UUID withoutPicture = installation.link(SOUP + "?c", SOUP_STORED, keptPicture);
    UUID last = last();
    long before = installation.version();

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              internet.page(SOUP, SOUP_PAGE + "<meta property=\"og:image\" content=\"/soup.jpg\">");
              internet.answers(
                  "http://www.instagram.com/soup.jpg", 200, "image/jpeg", Photos.jpeg(600, 600));
              internet.page(SOUP + "?a", SOUP_PAGE);
              internet.page(SOUP + "?b", SOUP_PAGE);
              // Its picture is gone: nothing answers there.
              internet.page(
                  SOUP + "?c", SOUP_PAGE + "<meta property=\"og:image\" content=\"/gone.jpg\">");
            })) {
      awaitRedone(app, last);

      for (UUID link : List.of(soup, neverRead, triesOver, withoutPicture)) {
        assertThat(SyncRequests.fieldsOf(SyncRequests.change(app.anna(), before, "link", link)))
            .containsEntry("pageTitle", "Суп за 20 минут…")
            .containsEntry("pageDescription", "Кухня Пример: Суп за 20 минут\nТыква, сливки");
      }
      Object newPicture = app.field(soup, "pictureId");
      assertThat(newPicture).isNotNull().isNotEqualTo(oldPicture.toString());
      assertThat(app.field(withoutPicture, "pictureId")).isEqualTo(keptPicture.toString());
      LockWaits.waitUntil(() -> installation.files.keys().size() == 2);
      assertThat(installation.files.keys())
          .containsExactlyInAnyOrder("link-pictures/" + newPicture, "link-pictures/" + keptPicture);
    }
  }

  @Test
  void aPostWhosePageGivesNothingTakesItsTextsFromTheStoredTitle() throws Exception {
    UUID picture = installation.picture();
    UUID walk = installation.link(WALK, WALK_STORED, picture);
    UUID gone = installation.link(WALK + "?gone", WALK_STORED, null);
    UUID nothingStored = installation.link(WALK + "?none", null, null);
    UUID last = last();
    long before = installation.version();

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              internet.page(WALK, "<title>Instagram</title>");
              internet.page(WALK + "?none", "<title>Instagram</title>");
            })) {
      awaitRedone(app, last);

      for (UUID link : List.of(walk, gone)) {
        assertThat(app.field(link, "pageTitle")).isEqualTo(WALK_TITLE);
        assertThat(app.field(link, "pageDescription")).isEqualTo(WALK_DESCRIPTION);
      }
      assertThat(app.field(walk, "pictureId")).isEqualTo(picture.toString());
      assertThat(installation.files.keys()).containsExactly("link-pictures/" + picture);
      assertThat(app.internet().requests(WALK)).isEqualTo(1);
      assertThat(SyncRequests.change(app.anna(), before, "link", nothingStored)).isNull();
    }
  }

  @Test
  void aStoredPostIsNotLostToAPageWithAnyOtherTitle() throws Exception {
    String login =
        "<title>Login • Instagram</title><meta property=\"og:image\" content=\"/logo.jpg\">";
    UUID picture = installation.picture();
    UUID walk = installation.link(WALK, WALK_STORED, picture);
    UUID withoutPicture = installation.link(WALK + "?bare", WALK_STORED, null);
    UUID noPostStored = installation.link(WALK + "?other", "Пример", null);
    UUID last = last();

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              for (String address : List.of(WALK, WALK + "?bare", WALK + "?other")) {
                internet.page(address, login);
              }
              internet.answers(
                  "http://www.instagram.com/logo.jpg", 200, "image/jpeg", Photos.jpeg(600, 600));
            })) {
      awaitRedone(app, last);

      for (UUID link : List.of(walk, withoutPicture)) {
        assertThat(app.field(link, "pageTitle")).isEqualTo(WALK_TITLE);
        assertThat(app.field(link, "pageDescription")).isEqualTo(WALK_DESCRIPTION);
      }
      assertThat(app.field(walk, "pictureId")).isEqualTo(picture.toString());
      assertThat(app.field(withoutPicture, "pictureId")).isNull();
      assertThat(app.field(noPostStored, "pageTitle")).isEqualTo("Login • Instagram");
      assertThat(installation.files.keys())
          .containsExactlyInAnyOrder(
              "link-pictures/" + picture, "link-pictures/" + app.field(noPostStored, "pictureId"));
    }
  }

  /** «Войдите в Instagram» reads like a post of «Войдите» that has no text. */
  @Test
  void aStoredPostIsNotLostToAPageThatReadsLikeAPostWithoutText() throws Exception {
    String login =
        "<title>Войдите в Instagram</title><meta property=\"og:image\" content=\"/logo.jpg\">";
    String wordless = "Кухня Пример в Instagram";
    UUID picture = installation.picture();
    UUID walk = installation.link(WALK, WALK_STORED, picture);
    UUID wordlessPicture = installation.picture();
    UUID wordlessStored = installation.link(WALK + "?wordless", wordless, wordlessPicture);
    UUID stillWordless = installation.link(WALK + "?still", wordless, installation.picture());
    UUID last = last();

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              internet.page(WALK, login);
              internet.page(WALK + "?wordless", login);
              internet.page(WALK + "?still", login.replace("Войдите", "Кухня Пример"));
              internet.answers(
                  "http://www.instagram.com/logo.jpg", 200, "image/jpeg", Photos.jpeg(600, 600));
            })) {
      awaitRedone(app, last);

      assertThat(app.field(walk, "pageTitle")).isEqualTo(WALK_TITLE);
      assertThat(app.field(walk, "pageDescription")).isEqualTo(WALK_DESCRIPTION);
      assertThat(app.field(walk, "pictureId")).isEqualTo(picture.toString());
      assertThat(app.field(wordlessStored, "pageTitle")).isEqualTo("Видео от Кухня Пример");
      assertThat(app.field(wordlessStored, "pictureId")).isEqualTo(wordlessPicture.toString());
      assertThat(app.field(stillWordless, "pageTitle")).isEqualTo("Видео от Кухня Пример");
      LockWaits.waitUntil(() -> installation.files.keys().size() == 3);
      assertThat(installation.files.keys())
          .containsExactlyInAnyOrder(
              "link-pictures/" + picture,
              "link-pictures/" + wordlessPicture,
              "link-pictures/" + app.field(stillWordless, "pictureId"));
    }
  }

  @Test
  void otherLinksTakeTheirTextsFromTheStoredTitleWithoutReadingThePage() throws Exception {
    UUID picture = installation.picture();
    UUID article = installation.link(ARTICLE, ARTICLE_STORED, picture);
    UUID brief = installation.link(ARTICLE + "?brief", "Коротко", null);
    UUID unread = installation.link(ARTICLE + "?unread", null, null);
    // Saved just before the update: its page is still to be read, as any new Link's.
    UUID waiting = installation.waitingLink(ARTICLE + "?waiting", 0);
    UUID last = last();
    long before = installation.version();

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> internet.page(ARTICLE + "?waiting", "<title>Дождалась</title>"))) {
      awaitRedone(app, last);

      assertThat(SyncRequests.fieldsOf(SyncRequests.change(app.anna(), before, "link", article)))
          .containsEntry("pageTitle", ARTICLE_TITLE)
          .containsEntry("pageDescription", ARTICLE_STORED)
          .containsEntry("pictureId", picture.toString());
      assertThat(installation.files.keys()).containsExactly("link-pictures/" + picture);
      assertThat(SyncRequests.change(app.anna(), before, "link", brief)).isNull();
      assertThat(SyncRequests.change(app.anna(), before, "link", unread)).isNull();
      assertThat(app.field(waiting, "pageTitle")).isEqualTo("Дождалась");
      assertThat(app.internet().requests()).containsExactly(ARTICLE + "?waiting");
    }
  }

  @Test
  void nobodyIsToldAndNothingElseOfTheLinkChanges() throws Exception {
    UUID soup = installation.link(SOUP, SOUP_STORED, null);
    UUID article = installation.link(ARTICLE, ARTICLE_STORED, null);
    installation.jdbc.update("UPDATE link SET title = 'Наше', note = 'На ужин'");
    UUID own = installation.folder("Моё", "PRIVATE");
    installation.jdbc.update(
        "INSERT INTO last_folder (id, member_id, folder_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        installation.annaId,
        own);
    UUID deleted = installation.link(SOUP + "?deleted", SOUP_STORED, null);
    installation.jdbc.update("UPDATE link SET deleted = true WHERE id = ?", deleted);
    UUID video = installation.link(SOUP + "?video", null, null);
    installation.jdbc.update(
        "UPDATE link SET address = NULL, video_id = gen_random_uuid(), video_size = 1,"
            + " video_chunk_size = 1, video_type = 'video/mp4' WHERE id = ?",
        video);
    UUID last = last();
    long before = installation.version();

    try (Running app =
        installation.start(Duration.ZERO, internet -> internet.page(SOUP, SOUP_PAGE))) {
      awaitRedone(app, last);

      for (UUID link : List.of(soup, article)) {
        assertThat(SyncRequests.fieldsOf(SyncRequests.change(app.anna(), before, "link", link)))
            .containsEntry("title", "Наше")
            .containsEntry("note", "На ужин")
            .containsEntry("description", null)
            .containsEntry("folderId", installation.cinema.toString())
            .containsEntry("videoState", null);
      }
      assertThat(app.added()).isEmpty();
      assertThat(TestDownloader.of(app.mvc()).take()).isNull();
      assertThat(SyncRequests.changes(app.anna(), "last_folder"))
          .singleElement()
          .satisfies(
              row ->
                  assertThat(SyncRequests.fieldsOf(row)).containsEntry("folderId", own.toString()));
      assertThat(SyncRequests.change(app.anna(), before, "link", deleted)).isNull();
      assertThat(SyncRequests.change(app.anna(), before, "link", video)).isNull();
      assertThat(app.internet().requests()).containsExactly(SOUP);
    }
  }

  @Test
  void aRefusedPostKeepsItsLookOverARestartUntilItsTriesEnd() throws Exception {
    UUID walk = installation.link(WALK, WALK_STORED, null);
    UUID last = last();

    try (Running app = installation.start(Duration.ZERO, this::walkRefused)) {
      awaitRedone(app, last);
      assertThat(app.internet().requests(WALK)).isEqualTo(1);
      assertThat(app.field(walk, "pageTitle")).isEqualTo(WALK_STORED);
      pushApplied(
          app.anna(),
          SyncRequests.upsert("link", walk, "{\"title\":\"Озеро\",\"description\":\"Наше\"}"));
    }

    try (Running app = installation.start(Duration.ofMinutes(5), this::walkRefused)) {
      LockWaits.waitUntil(() -> app.internet().requests(WALK) == 1);
      app.clock().later(Duration.ofHours(2));
      newLinkRead(app);
      LockWaits.waitUntil(() -> app.internet().requests(WALK) == 2);
      assertThat(app.field(walk, "pageTitle")).isEqualTo(WALK_STORED);

      app.clock().later(Duration.ofHours(2));
      newLinkRead(app);
      LockWaits.waitUntil(() -> WALK_TITLE.equals(app.field(walk, "pageTitle")));

      assertThat(app.field(walk, "pageDescription")).isEqualTo(WALK_DESCRIPTION);
      assertThat(app.field(walk, "title")).isEqualTo("Озеро");
      assertThat(app.field(walk, "description")).isEqualTo("Наше");
      assertThat(app.internet().requests(WALK)).isEqualTo(2);
    }
  }

  @Test
  void aLinkThatFailsEveryTimeIsGivenUpAndHoldsUpNoOther() throws Exception {
    UUID broken = installation.link(ARTICLE, ARTICLE_STORED, null);
    installation.refuseChanges(broken);
    UUID last = last();

    try (Running app = installation.start(Duration.ZERO, internet -> {})) {
      awaitRedone(app, last);
      assertThat(installation.refusedChanges()).isEqualTo(1);
      for (int tried = 2; tried <= 6; tried++) {
        app.clock().later(Duration.ofHours(2));
        newLinkRead(app);
        long expected = tried;
        LockWaits.waitUntil(() -> installation.refusedChanges() == expected);
      }

      app.clock().later(Duration.ofHours(2));
      newLinkRead(app);
      newLinkRead(app);

      assertThat(installation.refusedChanges()).isEqualTo(6);
      assertThat(app.field(broken, "pageTitle")).isEqualTo(ARTICLE_STORED);
    }
  }

  void walkRefused(FakeInternet internet) {
    internet.answers(WALK, 429, "text/html", new byte[0]);
  }

  @Test
  void aSecondStartChangesNothing() throws Exception {
    UUID soup = installation.link(SOUP, SOUP_STORED, null);
    UUID walk = installation.link(WALK, WALK_STORED, null);
    UUID article = installation.link(ARTICLE, ARTICLE_STORED, null);
    installation.jdbc.update("UPDATE link SET title = 'Наше' WHERE id = ?", article);
    UUID last = last();
    try (Running app =
        installation.start(Duration.ZERO, internet -> internet.page(SOUP, SOUP_PAGE))) {
      awaitRedone(app, last);
      pushApplied(app.anna(), SyncRequests.upsert("link", article, "{\"title\":null}"));
      pushApplied(app.anna(), SyncRequests.upsert("link", soup, "{\"description\":\"К обеду\"}"));
    }
    long before = installation.version();

    try (Running app =
        installation.start(
            Duration.ofDays(1), internet -> internet.page(SOUP, "<title>Совсем другое</title>"))) {
      newLinkRead(app);

      for (UUID link : List.of(soup, walk, article, last)) {
        assertThat(SyncRequests.change(app.anna(), before, "link", link)).isNull();
      }
      assertThat(app.field(walk, "pageDescription")).isEqualTo(WALK_DESCRIPTION);
      assertThat(app.field(article, "title")).isNull();
      assertThat(app.internet().requests()).hasSize(2).doesNotContain(SOUP, WALK);
    }
  }

  @Test
  void aNewLinkDoesNotWaitForTheSavedOnes() throws Exception {
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    installation.link(WALK, WALK_STORED, null);
    installation.link(SOUP, SOUP_STORED, null);
    UUID last = last();
    String newOne = "http://site.example/new";

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              internet.page(newOne, "<title>Новая</title>");
              internet.page(SOUP, SOUP_PAGE);
              internet.heldPage(WALK, "<title>Instagram</title>", reading, answer);
            })) {
      assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
      pushApplied(app.anna(), link(UUID.randomUUID(), installation.cinema, newOne));
      answer.countDown();
      awaitRedone(app, last);

      assertThat(app.internet().requests()).containsExactly(WALK, newOne, SOUP);
    }
  }
}
