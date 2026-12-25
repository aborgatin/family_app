package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.KeptPageRows.posts;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.links.EarlierInstallation.Running;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * The Links a Family had before Kept pages get theirs after the update, quietly (spec #305, ticket
 * #318): on a database of the release before, through the pull.
 */
class PostsOfSavedLinksTest {

  final EarlierInstallation installation = new EarlierInstallation("61");

  private int markers = 100;

  /** A Link to the account's post of this number, saved after those before; its id. */
  UUID saved(int post) {
    return installation.link(address(post), "Threads", null);
  }

  static String address(int post) {
    return ThreadsPage.address("olga.hike", post);
  }

  /** The sites have the account's posts 1 to 9, «№1» and so on. */
  static void allPosts(FakeInternet internet) {
    for (int post = 1; post <= 9; post++) {
      internet.page(address(post), ThreadsPage.at("olga.hike", post, "№" + post).html());
    }
  }

  /**
   * Waits until every page due by now was read. A Link saved now is read before those there were;
   * the second and the third, before what one run may have left.
   */
  void pagesRead(Running app) throws Exception {
    for (int i = 0; i < 3; i++) {
      UUID marker = UUID.randomUUID();
      String address = ThreadsPage.address("marker.example", ++markers);
      app.internet().page(address, ThreadsPage.at("marker.example", markers, "Last").html());
      pushApplied(app.anna(), link(marker, installation.cinema, address));
      LockWaits.waitUntil(() -> app.field(marker, "keptPosts") != null);
    }
  }

  void minuteLater(Running app) throws Exception {
    app.clock().later(Duration.ofMinutes(1));
    pagesRead(app);
  }

  /** The account's posts asked for, in order. */
  static List<String> asked(Running app) {
    return app.internet().requests().stream()
        .filter(address -> address.contains("olga.hike"))
        .toList();
  }

  @Test
  void aSavedLinkOfEverySourceGetsItsPost() throws Exception {
    UUID thread = saved(1);
    UUID instagram =
        installation.link(InstagramPage.SITE + "/p/" + InstagramPage.CODE + "/", "Instagram", null);
    UUID telegram = installation.link(TelegramPage.address(7), "Марина", null);

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              allPosts(internet);
              internet.page(TelegramPage.embed(7), TelegramPage.of("Чем кормить синиц").html());
              internet.page(
                  InstagramPage.address(InstagramPage.CODE),
                  InstagramPage.single("olga.hike", "Озеро", "http://pictures.example/none.jpg")
                      .html());
            })) {
      for (int minute = 0; minute < 3; minute++) {
        minuteLater(app);
      }

      assertThat(PreviewTest.kept(app.anna(), thread)).containsEntry("parts", posts("№1"));
      assertThat(PreviewTest.kept(app.anna(), telegram))
          .containsEntry("parts", posts("Чем кормить синиц"));
      assertThat(PreviewTest.kept(app.anna(), instagram)).containsEntry("parts", posts("Озеро"));
      assertThat(SyncRequests.fields(app.anna(), "link", thread))
          .containsEntry("pageState", null)
          .containsEntry("keptPosts", 1);
    }
  }

  // When

  @Test
  void theNewestComeFirstOneAMinuteAfterLinksSavedNow() throws Exception {
    saved(1);
    saved(2);
    saved(3);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);
      assertThat(asked(app)).containsExactly(address(3));

      app.clock().later(Duration.ofMinutes(1));
      // Its post is read from another address than its preview.
      app.internet().page(TelegramPage.embed(7), TelegramPage.of("Чем кормить синиц").html());
      pushApplied(
          app.anna(), link(UUID.randomUUID(), installation.cinema, TelegramPage.address(7)));
      pagesRead(app);
      app.clock().later(Duration.ofSeconds(59));
      pagesRead(app);
      assertThat(app.internet().requests())
          .filteredOn(one -> one.contains("olga.hike") || one.equals(TelegramPage.embed(7)))
          .containsExactly(address(3), TelegramPage.embed(7), address(2));

      app.clock().later(Duration.ofSeconds(1));
      pagesRead(app);
      app.clock().later(Duration.ofDays(1));
      pagesRead(app);
      assertThat(asked(app)).containsExactly(address(3), address(2), address(1));
    }
  }

  @Test
  void afterARestartTheyGoOnWhereTheyStoppedAsSlowly() throws Exception {
    for (int post = 1; post <= 4; post++) {
      saved(post);
    }
    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);
      assertThat(asked(app)).containsExactly(address(4));
    }

    try (Running app =
        installation.start(Duration.ofSeconds(59), PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);
      assertThat(asked(app)).isEmpty();
    }

    // However long it was off, they don't come all at once.
    try (Running app = installation.start(Duration.ofDays(2), PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);
      assertThat(asked(app)).containsExactly(address(3));
      minuteLater(app);
      minuteLater(app);
      assertThat(asked(app)).containsExactly(address(3), address(2), address(1));
    }
  }

  @Test
  void linksOfNoKnownSourceTakeNoTurn() throws Exception {
    UUID thread = saved(1);
    for (int i = 0; i < 3; i++) {
      installation.link("https://www.instagram.com/reel/Creel" + i + "/", "Instagram", null);
      installation.link("http://news.example/" + i, "Статья", null);
    }

    // An article is kept only when a Member asks (#319).
    try (Running app =
        installation.start(
            Duration.ZERO, PostsOfSavedLinksTest::allPosts, "--links.articles.enabled=true")) {
      pagesRead(app);

      assertThat(PreviewTest.kept(app.anna(), thread)).isNotNull();
      assertThat(app.internet().requests()).noneMatch(address -> address.contains("news.example"));
    }
  }

  // Quietly

  static void refused(FakeInternet internet) {
    internet.answers(address(1), 403, "text/html", new byte[0]);
  }

  /** The server's tries of the one Link there is all fail. */
  void triedInVain(Running app) throws Exception {
    pagesRead(app);
    minuteLater(app);
    app.clock().later(Duration.ofHours(1));
    pagesRead(app);
    assertThat(asked(app)).hasSize(3);
  }

  @Test
  void aFailureSaysNothingAndThePostCanBeAskedFor() throws Exception {
    UUID saved = saved(1);
    long before = installation.version();

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused)) {
      triedInVain(app);
      app.clock().later(Duration.ofDays(1));
      pagesRead(app);

      assertThat(asked(app)).hasSize(3);
      assertThat(SyncRequests.change(app.anna(), before, "link", saved)).isNull();
      assertThat(SyncRequests.fields(app.anna(), "link", saved))
          .containsEntry("pageState", null)
          .containsEntry("pageReadable", true);

      allPosts(app.internet());
      ask(app, saved);
      LockWaits.waitUntil(() -> PreviewTest.kept(app.anna(), saved) != null);
    }
  }

  @Test
  void nobodyIsToldAndNothingElseOfTheLinkChanges() throws Exception {
    UUID saved = saved(1);
    installation.jdbc.update("UPDATE link SET title = 'Наше', note = 'В поход'");
    UUID own = installation.folder("Моё", "PRIVATE");
    installation.jdbc.update(
        "INSERT INTO last_folder (id, member_id, folder_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        installation.annaId,
        own);
    UUID deleted = saved(2);
    installation.jdbc.update("UPDATE link SET deleted = true WHERE id = ?", deleted);
    UUID onlyVideo = saved(3);
    installation.jdbc.update(
        "UPDATE link SET address = NULL, video_id = gen_random_uuid(), video_size = 1,"
            + " video_chunk_size = 1, video_type = 'video/mp4' WHERE id = ?",
        onlyVideo);
    long before = installation.version();

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::allPosts)) {
      LockWaits.waitUntil(() -> PreviewTest.kept(app.anna(), saved) != null);

      assertThat(SyncRequests.fieldsOf(SyncRequests.change(app.anna(), before, "link", saved)))
          .containsEntry("title", "Наше")
          .containsEntry("note", "В поход")
          .containsEntry("description", null)
          .containsEntry("pageTitle", "Threads");
      assertThat(app.added()).isEmpty();
      assertThat(SyncRequests.changes(app.anna(), "last_folder"))
          .singleElement()
          .satisfies(
              row ->
                  assertThat(SyncRequests.fieldsOf(row)).containsEntry("folderId", own.toString()));
      minuteLater(app);
      assertThat(asked(app)).containsExactly(address(1));
      assertThat(SyncRequests.change(app.anna(), before, "link", deleted)).isNull();
      assertThat(SyncRequests.change(app.anna(), before, "link", onlyVideo)).isNull();
    }
  }

  @Test
  void whatIsDeletedWhileItWaitsIsPassedOver() throws Exception {
    UUID folder = installation.folder("Походы", "SHARED");
    UUID inFolder = saved(1);
    installation.jdbc.update("UPDATE link SET folder_id = ? WHERE id = ?", folder, inFolder);
    UUID deleted = saved(2);
    saved(3);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);
      pushApplied(
          app.anna(), SyncRequests.delete("link", deleted), SyncRequests.delete("folder", folder));
      minuteLater(app);
      minuteLater(app);

      assertThat(asked(app)).containsExactly(address(3));
    }
  }

  // Asked for meanwhile

  static void ask(Running app, UUID link) throws Exception {
    app.anna()
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(link))
        .andExpect(status().isNoContent());
  }

  @Test
  void oneAskedForMeanwhileIsGotAtOnceAndNotASecondTime() throws Exception {
    UUID oldest = saved(1);
    saved(2);
    saved(3);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::allPosts)) {
      pagesRead(app);

      ask(app, oldest);
      pagesRead(app);

      assertThat(asked(app)).containsExactly(address(3), address(1));
      assertThat(PreviewTest.kept(app.anna(), oldest)).isNotNull();
      minuteLater(app);
      minuteLater(app);
      assertThat(asked(app)).containsExactly(address(3), address(1), address(2));
    }
  }

  @Test
  void oneAskedForSaysHowItGoesAndHasAllItsTries() throws Exception {
    UUID saved = saved(1);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused)) {
      pagesRead(app);
      minuteLater(app);
      assertThat(asked(app)).hasSize(2);

      ask(app, saved);
      assertThat(app.field(saved, "pageState")).isEqualTo("SAVING");
      pagesRead(app);
      minuteLater(app);
      assertThat(asked(app)).hasSize(4);
      assertThat(app.field(saved, "pageState")).isEqualTo("SAVING");
      app.clock().later(Duration.ofHours(1));
      pagesRead(app);

      assertThat(asked(app)).hasSize(5);
      assertThat(app.field(saved, "pageState")).isEqualTo("FAILED");
    }
  }

  @Test
  void oneAskedForWhileItIsReadIsNotReadTwice() throws Exception {
    UUID saved = saved(1);
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet ->
                internet.heldPage(
                    address(1), ThreadsPage.of("olga.hike", "Раз").html(), reading, answer))) {
      assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
      ask(app, saved);
      answer.countDown();
      pagesRead(app);

      assertThat(asked(app)).containsExactly(address(1));
      assertThat(PreviewTest.kept(app.anna(), saved)).isNotNull();
      assertThat(app.field(saved, "pageState")).isNull();
    }
  }

  // At home

  static final String HOME = "--links.downloader.home-key=" + TestDownloader.HOME_KEY;

  @Test
  void aRefusedOneComesFromHomeWithoutAWord() throws Exception {
    UUID saved = saved(1);
    long before = installation.version();

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
      triedInVain(app);
      assertThat(SyncRequests.change(app.anna(), before, "link", saved)).isNull();
      HomeComputer home = new HomeComputer(app.mvc());
      home.gives(address(1), ThreadsPage.of("olga.hike", "Раз").html());

      assertThat(home.finishNext()).isEqualTo("KEPT");

      assertThat(PreviewTest.kept(app.anna(), saved)).containsEntry("parts", posts("Раз"));
      assertThat(app.added()).extracting(LinkAdded::linkId).doesNotContain(saved);
    }
  }

  @Test
  void aRefusalAtHomeTooSaysNothing() throws Exception {
    UUID saved = saved(1);
    long before = installation.version();

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
      triedInVain(app);
      HomeComputer home = new HomeComputer(app.mvc());
      home.says(address(1), "403");

      assertThat(home.finishNext()).isEqualTo("FAILED");

      assertThat(SyncRequests.change(app.anna(), before, "link", saved)).isNull();
      assertThat(home.downloader.takePage()).isNull();
    }
  }

  @Test
  void atHomeTooTheNewestComeFirstOneAMinuteAfterLinksSavedNow() throws Exception {
    for (int post = 1; post <= 3; post++) {
      saved(post);
    }
    Consumer<FakeInternet> allRefused =
        internet -> {
          for (int post = 1; post <= 9; post++) {
            internet.answers(address(post), 403, "text/html", new byte[0]);
          }
        };

    Duration off = Duration.ofDays(1);
    try (Running app = installation.start(Duration.ZERO, allRefused, HOME)) {
      for (int minute = 0; minute < 6; minute++) {
        minuteLater(app); // Each has two tries by then.
      }
      app.clock().later(Duration.ofHours(1));
      for (int minute = 0; minute < 3; minute++) {
        minuteLater(app);
      }
      assertThat(asked(app)).hasSize(9);
      HomeComputer home = new HomeComputer(app.mvc());
      home.finishNext();
      assertThat(home.asked).containsExactly(address(3));

      // The next is not due yet, and a Link saved now doesn't wait for it.
      assertThat(home.downloader.takePage()).isNull();
      pushApplied(app.anna(), link(UUID.randomUUID(), installation.cinema, address(9)));
      pagesRead(app);
      minuteLater(app);
      app.clock().later(Duration.ofHours(1));
      pagesRead(app);
      home.finishNext();
      home.finishNext();
      assertThat(home.asked).containsExactly(address(3), address(9), address(2));
    }

    try (Running app = installation.start(off, allRefused, HOME)) {
      HomeComputer home = new HomeComputer(app.mvc());
      home.finishNext();
      assertThat(home.asked).containsExactly(address(1));
      assertThat(home.downloader.takePage()).isNull();
    }
  }

  @Test
  void afterARestartHomeIsAskedAsSlowly() throws Exception {
    saved(1);
    saved(2);
    Consumer<FakeInternet> bothRefused =
        internet -> {
          refused(internet);
          internet.answers(address(2), 403, "text/html", new byte[0]);
        };
    Duration ran;
    try (Running app = installation.start(Duration.ZERO, bothRefused, HOME)) {
      for (int minute = 0; minute < 4; minute++) {
        minuteLater(app);
      }
      app.clock().later(Duration.ofHours(1));
      minuteLater(app);
      minuteLater(app);
      new HomeComputer(app.mvc()).finishNext();
      ran = Duration.between(EarlierInstallation.START, app.clock().instant());
    }

    try (Running app = installation.start(ran.plusSeconds(59), bothRefused, HOME)) {
      TestDownloader home = TestDownloader.atHome(app.mvc());
      assertThat(home.takePage()).isNull();
      app.clock().later(Duration.ofSeconds(1));
      assertThat(home.takePage()).containsEntry("address", address(1));
    }
  }

  /** It said nothing while it waited there, so for the Member nobody was getting it. */
  @Test
  void oneThatWaitsForHomeIsAskedForAnewFromTheServer() throws Exception {
    UUID saved = saved(1);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
      triedInVain(app);
      HomeComputer home = new HomeComputer(app.mvc());
      Map<String, Object> job = home.downloader.takePage();
      allPosts(app.internet());

      ask(app, saved);
      pagesRead(app);

      assertThat(PreviewTest.kept(app.anna(), saved)).containsEntry("parts", posts("№1"));
      assertThat(asked(app)).hasSize(4);
      home.downloader.answerPage(job, home.answerTo(job)).andExpect(status().isGone());
      assertThat(home.downloader.takePage()).isNull();
    }
  }
}
