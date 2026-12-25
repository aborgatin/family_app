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
import io.github.aborgatin.familyapp.recipes.Photos;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
      PreviewTest.markerKept(app.anna(), app.internet(), installation.cinema, ++markers);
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

  /** Nor with the trial of articles on: one is kept only when a Member asks (#319). */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void linksOfNoKnownSourceTakeNoTurn(boolean articles) throws Exception {
    UUID thread = saved(1);
    List<UUID> others = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      others.add(
          installation.link("https://www.instagram.com/reel/Creel" + i + "/", "Instagram", null));
      others.add(installation.link("http://news.example/" + i, "Статья", null));
    }
    long before = installation.version();

    try (Running app =
        installation.start(
            Duration.ZERO,
            PostsOfSavedLinksTest::allPosts,
            "--links.articles.enabled=" + articles)) {
      pagesRead(app);

      assertThat(PreviewTest.kept(app.anna(), thread)).isNotNull();
      assertThat(app.internet().requests()).noneMatch(address -> address.contains("news.example"));
      for (UUID other : others) {
        assertThat(SyncRequests.change(app.anna(), before, "link", other)).isNull();
      }
    }
  }

  // Quietly

  /** Every site refuses the account's posts. */
  static void refused(FakeInternet internet) {
    for (int post = 1; post <= 9; post++) {
      internet.answers(address(post), 403, "text/html", new byte[0]);
    }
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
    installation.lastFolder(own);
    UUID deleted = saved(2);
    installation.delete(deleted);
    UUID onlyVideo = saved(3);
    installation.onlyVideo(onlyVideo);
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
    PreviewTest.ask(app.anna(), link, 204);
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

  // The video of a Threads post

  /** The file of the video in this post. */
  static String file(int post) {
    return "http://video.example/" + post + ".mp4";
  }

  /** The account's post of this number shows a video, whatever its file answers. */
  static void showsAVideo(FakeInternet internet, int post) {
    internet.page(
        address(post),
        ThreadsPage.at("olga.hike", post, "№" + post)
            .shows(post, ThreadsPage.video("http://pictures.example/none.jpg", file(post)))
            .html());
  }

  static void hasAVideo(FakeInternet internet, int post) {
    showsAVideo(internet, post);
    internet.answers(file(post), 200, "video/mp4", VideoFiles.H264);
  }

  @Test
  void aThreadsPostKeptNowGetsItsVideo() throws Exception {
    UUID saved = saved(1);

    try (Running app = installation.start(Duration.ZERO, internet -> hasAVideo(internet, 1))) {
      LockWaits.waitUntil(() -> app.field(saved, "videoId") != null);
      assertThat(PreviewTest.kept(app.anna(), saved)).isNotNull();
    }
  }

  @Test
  void aVideoDeletedBeforeThePostIsKeptDoesNotComeBack() throws Exception {
    UUID saved = saved(1);
    installation.video(saved);

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused)) {
      pagesRead(app);
      pushApplied(app.anna(), SyncRequests.upsert("link", saved, "{\"videoId\":null}"));
      hasAVideo(app.internet(), 1);
      minuteLater(app);

      assertThat(PreviewTest.kept(app.anna(), saved)).isNotNull();
      pagesRead(app);
      assertThat(app.field(saved, "videoId")).isNull();
      assertThat(app.field(saved, "videoState")).isNull();
      assertThat(app.internet().requests()).doesNotContain(file(1));
    }
  }

  @Test
  void aVideoThatCannotBeGotSaysNothingUntilAMemberAsks() throws Exception {
    UUID saved = saved(1);
    CountDownLatch getting = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              showsAVideo(internet, 1);
              internet.answers(file(1), 200, "video/mp4", new byte[] {1});
              internet.held(file(1), getting, answer);
            })) {
      assertThat(getting.await(10, TimeUnit.SECONDS)).isTrue();
      assertThat(app.field(saved, "videoState")).isNull();
      answer.countDown();
      videoOfALinkSavedNow(app, 9); // They are got one at a time: the other one is over.
      assertThat(PreviewTest.kept(app.anna(), saved)).isNotNull();
      assertThat(app.field(saved, "videoState")).isNull();

      TestDownloader.askFor(app.anna(), saved);

      LockWaits.waitUntil(() -> "FAILED".equals(app.field(saved, "videoState")));
    }
  }

  @Test
  void theVideosOfSavedLinksHoldUpNoneOfALinkSavedNow() throws Exception {
    saved(1);
    saved(2);
    CountDownLatch getting = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);

    try (Running app =
        installation.start(
            Duration.ZERO,
            internet -> {
              hasAVideo(internet, 1);
              hasAVideo(internet, 2);
              internet.held(file(2), getting, answer);
            })) {
      assertThat(getting.await(10, TimeUnit.SECONDS)).isTrue();
      minuteLater(app); // The older post is kept too, and its video waits.
      hasAVideo(app.internet(), 9);
      UUID savedNow = UUID.randomUUID();
      pushApplied(app.anna(), link(savedNow, installation.cinema, address(9)));
      LockWaits.waitUntil(() -> app.field(savedNow, "keptPosts") != null);
      answer.countDown();
      LockWaits.waitUntil(() -> app.internet().requests().contains(file(1)));

      assertThat(app.internet().requests())
          .filteredOn(one -> one.endsWith(".mp4"))
          .containsExactly(file(2), file(9), file(1));
    }
  }

  /** Saves a Link to the account's post of this number and waits until its video is kept. */
  void videoOfALinkSavedNow(Running app, int post) throws Exception {
    hasAVideo(app.internet(), post);
    UUID link = UUID.randomUUID();
    pushApplied(app.anna(), link(link, installation.cinema, address(post)));
    LockWaits.waitUntil(() -> app.field(link, "videoId") != null);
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

  /** The page comes twice, as its picture gave no answer at home the first time. */
  @Test
  void aVideoTriedAgainAtTheAddressHomeBringsAgainSaysNothingEither() throws Exception {
    UUID saved = saved(1);
    String refused = "http://pictures.example/refused.jpg";
    String fresh = "http://video.example/fresh.mp4";

    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
      triedInVain(app);
      for (String address : List.of(refused, file(1), fresh)) {
        app.internet().answers(address, 403, "text/plain", new byte[0]);
      }
      HomeComputer home = new HomeComputer(app.mvc());
      home.says(refused, "NO_CONNECTION");
      ThreadsPage page = ThreadsPage.of("olga.hike", "Раз");
      String picture = ThreadsPage.picture(refused);
      home.gives(address(1), page.shows(1, ThreadsPage.video(refused, file(1)), picture).html());
      assertThat(home.finishNext()).isEqualTo("LATER");
      LockWaits.waitUntil(() -> app.internet().requests().contains(file(1)));
      videoOfALinkSavedNow(app, 9);
      app.clock().later(Duration.ofMinutes(10));

      home.gives(address(1), page.shows(1, ThreadsPage.video(refused, fresh), picture).html());
      home.gives(refused, "image/jpeg", Photos.jpeg(200, 300));
      assertThat(home.finishNext()).isEqualTo("KEPT");
      LockWaits.waitUntil(() -> app.internet().requests().contains(fresh));
      videoOfALinkSavedNow(app, 8);

      assertThat(app.field(saved, "keptPosts")).isEqualTo(1);
      assertThat(app.field(saved, "videoState")).isNull();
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
    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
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

    try (Running app =
        installation.start(Duration.ofDays(1), PostsOfSavedLinksTest::refused, HOME)) {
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
    Duration ran;
    try (Running app = installation.start(Duration.ZERO, PostsOfSavedLinksTest::refused, HOME)) {
      for (int minute = 0; minute < 4; minute++) {
        minuteLater(app);
      }
      app.clock().later(Duration.ofHours(1));
      minuteLater(app);
      minuteLater(app);
      new HomeComputer(app.mvc()).finishNext();
      ran = Duration.between(EarlierInstallation.START, app.clock().instant());
    }

    try (Running app =
        installation.start(ran.plusSeconds(59), PostsOfSavedLinksTest::refused, HOME)) {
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
