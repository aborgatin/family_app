package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.SyncRequests.upsert;
import static io.github.aborgatin.familyapp.links.ThreadsPage.picture;
import static io.github.aborgatin.familyapp.links.ThreadsPage.video;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * The video of a Threads post (spec #305, ticket #314): the first of the thread becomes the Link's
 * Kept video, which the app gets itself. There is a Downloader too, which never hears of it.
 */
@Import(InMemoryLargeFileStore.Config.class)
@TestPropertySource(
    properties = {
      "links.videos.max-size=5MB",
      "links.downloader.server-key=" + TestDownloader.KEY,
      "links.downloader.home-key=" + TestDownloader.HOME_KEY,
    })
class PostVideoTest extends PreviewTest {

  static final String POST = ThreadsPage.address("olga.hike", 1);
  static final String COVER = "http://pictures.example/a.jpg?e=1";
  static final String FILE = "http://video.example/first.mp4?e=1";
  static final int MAX_BYTES = 5 * 1024 * 1024;

  @Autowired InMemoryLargeFileStore videos;

  /** Of the last post of {@link #othersTried}. */
  private int others = 1000;

  @BeforeEach
  void noVideos() {
    videos.reset();
    internet.answers(COVER, 200, "image/jpeg", Photos.jpeg(90, 160));
  }

  /** What a post shows: a video with this file at the site. */
  String videoAt(String address, byte[] file) {
    internet.answers(address, 200, "video/mp4", file);
    return video(COVER, address);
  }

  void save(ThreadsPage page) throws Exception {
    internet.page(POST, page.html());
    save(POST);
  }

  /** «film», a post with a video whose file is at {@link #FILE}, whatever that answers. */
  void saveWithVideo() throws Exception {
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, video(COVER, FILE)));
  }

  String awaitVideo() throws Exception {
    LockWaits.waitUntil(() -> field(film, "videoId") != null);
    return (String) field(film, "videoId");
  }

  void awaitVideoState(String state) throws Exception {
    LockWaits.waitUntil(() -> state.equals(field(film, "videoState")));
  }

  void assertPlays(String videoId, byte[] file) throws Exception {
    boris
        .get("/api/links/videos/" + videoId)
        .andExpect(status().isOk())
        .andExpect(content().bytes(file));
  }

  /** «film» has its text and cover, and no video. */
  void assertOnlyThePost(String state) {
    assertThat(field(film, "videoState")).isEqualTo(state);
    assertThat(field(film, "videoId")).isNull();
    assertThat(field(film, "pageState")).isNull();
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    assertThat(media().get(0).get(0)).containsEntry("kind", "VIDEO").containsEntry("width", 90);
  }

  /** Where in the thread the Link's video is, as «post/media», from 1. */
  List<String> places() {
    List<List<Map<String, Object>>> posts = media();
    return IntStream.range(0, posts.size())
        .boxed()
        .flatMap(
            post ->
                IntStream.range(0, posts.get(post).size())
                    .filter(place -> posts.get(post).get(place).containsKey("linkVideo"))
                    .mapToObj(place -> (post + 1) + "/" + (place + 1)))
        .toList();
  }

  /**
   * Waits until every page and video due by now was tried: they are got one at a time, the longest
   * due first, so those of a Link saved a moment later are last.
   */
  void othersTried() throws Exception {
    clock.later(Duration.ofSeconds(1));
    UUID marker = UUID.randomUUID();
    int number = ++others;
    String post = ThreadsPage.address("marker", number);
    String shown = videoAt("http://video.example/" + marker + ".mp4", VideoFiles.HEVC);
    internet.page(post, ThreadsPage.at("marker", number, "Потом").shows(number, shown).html());
    pushApplied(anna, link(marker, annasOwn, post));
    LockWaits.waitUntil(() -> field(anna, marker, "videoId") != null);
  }

  void deleteVideo() throws Exception {
    pushApplied(boris, upsert("link", film, "{\"videoId\":null}"));
  }

  // Which video, and how it comes

  @Test
  void theFirstVideoOfTheThreadBecomesTheLinksKeptVideo() throws Exception {
    save(
        ThreadsPage.of("olga.hike", "Аптечка", "1/ Пластыри", "2/ Градусник")
            .shows(2, picture(COVER), videoAt(FILE, VideoFiles.H264))
            .shows(3, videoAt("http://video.example/second.mp4?e=1", VideoFiles.HEVC)));

    String videoId = awaitVideo();

    assertPlays(videoId, VideoFiles.H264);
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("videoSize", VideoFiles.H264.length)
        .containsEntry("videoState", null)
        .containsEntry("keptPosts", 3);
    assertThat(places()).containsExactly("2/2");
    assertThat(videos.keys()).containsExactly("links/" + videoId);
    assertThat(internet.requests("http://video.example/second.mp4?e=1")).isZero();
    assertThat(added.events).hasSize(1);
  }

  @Test
  void noDownloaderIsGivenALinkToThreads() throws Exception {
    save(ThreadsPage.of("olga.hike", "Раз"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://www.threads.net/@olga.hike"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "http://threads.com/t/abc"));

    assertThat(TestDownloader.of(mvc).take()).isNull();
  }

  /** The page comes from the home downloader (#317), its video the app gets as ever. */
  @Test
  void theVideoOfAPageBroughtFromHomeIsGotToo() throws Exception {
    internet.answers(POST, 403, "text/html", new byte[0]);
    save(POST);
    everyTry("SAVING", "WAITING_FOR_HOME");
    HomeComputer home = new HomeComputer(mvc);
    home.gives(
        POST,
        ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, VideoFiles.H264)).html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(places()).containsExactly("1/1");
    assertThat(home.asked).containsExactly(POST);
  }

  /** Of a source without videos of its own for the app: the post still says where it belongs. */
  @Test
  void aVideoTheDownloaderBringsHasItsPlaceInThePostToo() throws Exception {
    internet.page(
        InstagramPage.address(InstagramPage.CODE),
        InstagramPage.carousel(
                "anna.kino", "На катке", InstagramPage.picture(COVER), InstagramPage.video(COVER))
            .html());
    save("http://www.instagram.com/p/" + InstagramPage.CODE + "/");
    awaitKept();

    TestDownloader.of(mvc).bringNext(VideoFiles.H264);

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(places()).containsExactly("1/2");
  }

  @Test
  void aPostWithoutAVideoSaysSoAndNothingIsAskedFor() throws Exception {
    save(ThreadsPage.of("olga.hike", "Раз").shows(1, picture(COVER)));
    awaitVideoState("NOT_VIDEO");
    assertThat(places()).isEmpty();

    TestDownloader.askFor(boris, film);

    othersTried();
    assertThat(field(film, "videoState")).isEqualTo("NOT_VIDEO");
  }

  /** Slower as a whole than a page may be, but never silent for so long. */
  @Test
  void theVideoIsStoredAsItArrivesHoweverLongThatTakes() throws Exception {
    byte[] file = VideoFiles.h264(3 * 1024 * 1024);
    CountDownLatch sendRest = new CountDownLatch(1);
    CountDownLatch written = new CountDownLatch(1);
    videos.whileWriting(written::countDown);
    internet.handles(
        FILE,
        exchange -> {
          exchange.sendResponseHeaders(200, 0); // It doesn't say how much there is.
          exchange.getResponseBody().write(file, 0, file.length - 200);
          exchange.getResponseBody().flush();
          try {
            assertThat(sendRest.await(10, TimeUnit.SECONDS)).isTrue();
            for (int i = 0; i < 2; i++) {
              Thread.sleep(2000);
              exchange.getResponseBody().write(file, file.length - 200 + i * 100, 100);
              exchange.getResponseBody().flush();
            }
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
    saveWithVideo();

    // Some of it is in the store before the rest was sent, and the Link has its post meanwhile.
    assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();
    assertOnlyThePost("DOWNLOADING");
    // Nothing holds up a push.
    pushApplied(anna, upsert("link", film, "{\"note\":\"Взять\"}"));
    sendRest.countDown();

    assertPlays(awaitVideo(), file);
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }

  @Test
  void theFileIsAskedForByTheAppsOwnNameWithoutALogin() throws Exception {
    List<Map<String, List<String>>> asked = new CopyOnWriteArrayList<>();
    internet.handles(
        FILE,
        exchange -> {
          asked.add(Map.copyOf(exchange.getRequestHeaders()));
          exchange.sendResponseHeaders(200, VideoFiles.H264.length);
          exchange.getResponseBody().write(VideoFiles.H264);
        });

    saveWithVideo();
    awaitVideo();

    assertThat(asked).hasSize(1);
    assertThat(asked.get(0))
        .containsEntry("User-agent", List.of("FamilyAppLinkPreview/1.0"))
        .containsOnlyKeys("Accept", "Accept-language", "User-agent", "Host", "Connection");
  }

  // What isn't kept

  static Stream<Arguments> neverKept() {
    byte[] large = VideoFiles.h264(MAX_BYTES);
    return Stream.of(
        Arguments.of("too large, as it says", large, true, "TOO_LARGE"),
        Arguments.of("too large, unsaid", large, false, "TOO_LARGE"),
        Arguments.of("a codec no iPhone plays", VideoFiles.ofCodec("hev1"), true, "FAILED"),
        Arguments.of("no video", "<html>".getBytes(StandardCharsets.UTF_8), true, "FAILED"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("neverKept")
  void aFileTheAppDoesNotTakeLeavesThePostAsItIs(
      String what, byte[] file, boolean saysItsSize, String state) throws Exception {
    internet.handles(
        FILE,
        exchange -> {
          exchange.sendResponseHeaders(200, saysItsSize ? file.length : 0);
          exchange.getResponseBody().write(file);
        });
    saveWithVideo();

    awaitVideoState(state);

    assertOnlyThePost(state);
    LockWaits.waitUntil(() -> videos.keys().isEmpty());
    clock.later(Duration.ofDays(1));
    othersTried();
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }

  @Test
  void aFileTooLargeByItsOwnWordIsNotRead() throws Exception {
    internet.handles(
        FILE,
        exchange -> {
          exchange.sendResponseHeaders(200, MAX_BYTES + 1L);
          exchange.getResponseBody().write(Arrays.copyOf(VideoFiles.H264, 1000));
          exchange.getResponseBody().flush();
          try {
            Thread.sleep(TimeUnit.MINUTES.toMillis(1));
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });

    saveWithVideo();

    awaitVideoState("TOO_LARGE");
  }

  @Test
  void aFileInsideTheServersNetworkIsNotAskedFor() throws Exception {
    internet.resolves("inside.example", "10.0.0.5");
    internet.answers("http://inside.example/v.mp4", 200, "video/mp4", VideoFiles.H264);
    internet.redirects(FILE, "http://inside.example/v.mp4");

    saveWithVideo();
    othersTried();

    assertThat(internet.requests(FILE)).isEqualTo(1);
    assertThat(internet.connections()).noneMatch(address -> address.startsWith("10."));
    assertOnlyThePost("DOWNLOADING");
  }

  // Again

  @Test
  void aVideoNotGotIsTriedTwiceMoreEachTimeWithTheAddressThePageNamesThen() throws Exception {
    internet.answers(FILE, 403, "text/plain", new byte[0]);
    saveWithVideo();
    othersTried();
    assertOnlyThePost("DOWNLOADING");
    String second = "http://video.example/first.mp4?e=2";
    internet.answers(second, 503, "text/plain", new byte[0]);
    internet.page(
        POST, ThreadsPage.of("olga.hike", "Аптечка").shows(1, video(COVER, second)).html());

    clock.later(Duration.ofMinutes(1));
    othersTried();
    assertThat(internet.requests(FILE)).isEqualTo(1);
    assertThat(internet.requests(second)).isEqualTo(1);
    assertOnlyThePost("DOWNLOADING");
    clock.later(Duration.ofMinutes(59));
    othersTried();
    assertThat(internet.requests(second)).isEqualTo(1);
    clock.later(Duration.ofMinutes(1));
    othersTried();

    assertThat(internet.requests(second)).isEqualTo(2);
    assertOnlyThePost("FAILED");
    clock.later(Duration.ofDays(1));
    othersTried();
    assertThat(internet.requests(second)).isEqualTo(2);
  }

  @Test
  void aFileThatBreaksOffLeavesNothingAndIsTriedAgain() throws Exception {
    internet.handles(
        FILE,
        exchange -> {
          exchange.sendResponseHeaders(200, VideoFiles.H264.length);
          exchange.getResponseBody().write(VideoFiles.H264, 0, 5000);
        });
    saveWithVideo();
    othersTried();
    assertOnlyThePost("DOWNLOADING");
    internet.answers(FILE, 200, "video/mp4", VideoFiles.H264);

    clock.later(Duration.ofMinutes(1));
    othersTried();

    assertPlays(awaitVideo(), VideoFiles.H264);
    LockWaits.waitUntil(() -> videos.keys().size() == 3); // With the two others'.
  }

  @Test
  void aMemberTriesAFailedOneAgainWithTheAddressThePageNamesThen() throws Exception {
    byte[] file = VideoFiles.ofCodec("hev1");
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, file)));
    awaitVideoState("FAILED");
    String shown = videoAt(SECOND, VideoFiles.H264);
    internet.page(POST, ThreadsPage.of("olga.hike", "Аптечка").shows(1, shown).html());

    TestDownloader.askFor(boris, film);

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(internet.requests(FILE)).isEqualTo(1);
    assertThat(TestDownloader.of(mvc).take()).isNull();
  }

  // Of a page only the computer at home gets

  static final String SECOND = "http://video.example/first.mp4?e=2";

  /** At home the site gives the post, with its video's file at this address. */
  HomeComputer givesAtHome(String file) {
    HomeComputer home = new HomeComputer(mvc);
    home.gives(
        POST, ThreadsPage.of("olga.hike", "Аптечка").shows(1, video(COVER, file)).html());
    return home;
  }

  /** «film», whose post refuses the server to the end and came from home. */
  void saveFromHome() throws Exception {
    internet.answers(POST, 403, "text/html", new byte[0]);
    save(POST);
    everyTry("SAVING", "WAITING_FOR_HOME");
    assertThat(givesAtHome(FILE).finishNext()).isEqualTo("KEPT");
  }

  /** «film», whose post came from home and whose video had all its tries in vain. */
  void saveFromHomeInVain() throws Exception {
    internet.answers(FILE, 503, "text/plain", new byte[0]);
    saveFromHome();
    othersTried();
    clock.later(Duration.ofMinutes(1));
    othersTried();
    clock.later(Duration.ofHours(1));
    othersTried();
    assertOnlyThePost("FAILED");
    assertThat(internet.requests(FILE)).isEqualTo(3);
  }

  /** A Member has the page got again, which waits for home then. */
  void pageAskedForAgain() throws Exception {
    ask(boris, film, 204);
    everyTry("SAVING", "WAITING_FOR_HOME");
  }

  @Test
  void aVideoOfAPageFromHomeIsTriedAgainAtTheAddressThatCame() throws Exception {
    internet.answers(FILE, 503, "text/plain", new byte[0]);
    saveFromHome();
    othersTried();
    assertOnlyThePost("DOWNLOADING");
    internet.answers(FILE, 200, "video/mp4", VideoFiles.H264);

    clock.later(Duration.ofMinutes(1));
    othersTried();

    assertPlays(awaitVideo(), VideoFiles.H264);
  }

  @Test
  void aMemberTriesAFailedOneOfAPageFromHomeAgain() throws Exception {
    saveFromHomeInVain();
    internet.answers(FILE, 200, "video/mp4", VideoFiles.H264);

    TestDownloader.askFor(boris, film);

    assertPlays(awaitVideo(), VideoFiles.H264);
  }

  @Test
  void aFailedOneIsTriedAgainAtTheAddressAPageGotAgainBrings() throws Exception {
    saveFromHomeInVain();
    internet.answers(SECOND, 200, "video/mp4", VideoFiles.H264);

    pageAskedForAgain();
    assertThat(givesAtHome(SECOND).finishNext()).isEqualTo("KEPT");

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(places()).containsExactly("1/1");
    assertThat(internet.requests(FILE)).isEqualTo(3);
    assertThat(internet.requests(SECOND)).isEqualTo(1);
  }

  /** The page comes twice from home, as a picture of it gave no answer there the first time. */
  @Test
  void oneStillToBeTriedIsGotAtOnceAtTheAddressThePageBringsThen() throws Exception {
    String refused = "http://pictures.example/refused.jpg";
    internet.answers(refused, 403, "text/plain", new byte[0]);
    internet.answers(POST, 403, "text/html", new byte[0]);
    internet.answers(FILE, 503, "text/plain", new byte[0]);
    internet.answers(SECOND, 200, "video/mp4", VideoFiles.H264);
    save(POST);
    everyTry("SAVING", "WAITING_FOR_HOME");
    HomeComputer home = new HomeComputer(mvc);
    home.says(refused, "NO_CONNECTION");
    ThreadsPage page = ThreadsPage.of("olga.hike", "Аптечка");
    home.gives(POST, page.shows(1, video(COVER, FILE), picture(refused)).html());
    assertThat(home.finishNext()).isEqualTo("LATER");
    othersTried();
    clock.later(Duration.ofMinutes(10));
    othersTried(); // The next try is in an hour.
    assertThat(internet.requests(FILE)).isEqualTo(2);

    home.gives(POST, page.shows(1, video(COVER, SECOND), picture(refused)).html());
    home.gives(refused, "image/jpeg", Photos.jpeg(200, 300));
    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(internet.requests(FILE)).isEqualTo(2);
  }

  @Test
  void theEndOfTheLastTryDoesNotEndThoseAtAnAddressThatCameMeanwhile() throws Exception {
    internet.answers(FILE, 503, "text/plain", new byte[0]);
    internet.answers(SECOND, 200, "video/mp4", VideoFiles.H264);
    saveFromHome();
    othersTried();
    clock.later(Duration.ofMinutes(1));
    othersTried();
    CountDownLatch getting = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    internet.held(FILE, getting, answer);
    pageAskedForAgain(); // An hour later.
    String other = ThreadsPage.address("olga.hike", 50);
    String shown = videoAt("http://video.example/other.mp4", VideoFiles.HEVC);
    internet.page(other, ThreadsPage.at("olga.hike", 50, "Потом").shows(50, shown).html());
    pushApplied(anna, link(UUID.randomUUID(), annasOwn, other)); // Those due are got at once.
    assertThat(getting.await(10, TimeUnit.SECONDS)).isTrue();

    assertThat(givesAtHome(SECOND).finishNext()).isEqualTo("KEPT");
    answer.countDown();

    assertPlays(awaitVideo(), VideoFiles.H264);
  }

  @Test
  void aDeletedOneStaysDeletedWhenThePageComesFromHomeAgainAndCanBeAskedFor() throws Exception {
    internet.answers(FILE, 200, "video/mp4", VideoFiles.H264);
    internet.answers(SECOND, 200, "video/mp4", VideoFiles.H264);
    saveFromHome();
    awaitVideo();
    deleteVideo();

    pageAskedForAgain();
    assertThat(givesAtHome(SECOND).finishNext()).isEqualTo("KEPT");
    othersTried();

    assertOnlyThePost(null);
    assertThat(internet.requests(SECOND)).isZero();
    TestDownloader.askFor(boris, film);
    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(internet.requests(FILE)).isEqualTo(1);
    assertThat(internet.requests(SECOND)).isEqualTo(1);
  }

  // Deleted

  @Test
  void aVideoAMemberDeletedComesBackOnlyWhenOneAsks() throws Exception {
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, VideoFiles.H264)));
    awaitVideo();
    UUID page = keptPageId(boris, film);

    deleteVideo();
    pushApplied(boris, SyncRequests.delete("kept_page", page));
    ask(boris, film, 204);
    awaitKept();
    othersTried();

    assertOnlyThePost(null);
    assertThat(places()).containsExactly("1/1");
    assertThat(internet.requests(FILE)).isEqualTo(1);

    TestDownloader.askFor(boris, film);
    assertPlays(awaitVideo(), VideoFiles.H264);
  }

  @Test
  void aPageReadAgainGetsItsVideoNoSecondTime() throws Exception {
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, VideoFiles.H264)));
    String videoId = awaitVideo();

    pushApplied(boris, SyncRequests.delete("kept_page", keptPageId(boris, film)));
    assertPlays(videoId, VideoFiles.H264);
    ask(boris, film, 204);
    awaitKept();
    othersTried();

    assertThat(field(film, "videoId")).isEqualTo(videoId);
    assertThat(places()).containsExactly("1/1");
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }

  /** The new Kept page, in part too, takes the place of the older one: a Member asked for it. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aPostInPartGotAgainGetsItsVideoNoSecondTime(boolean deleted) throws Exception {
    String shown = videoAt(FILE, VideoFiles.H264);
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, shown).more());
    String videoId = awaitVideo();
    if (deleted) {
      deleteVideo();
    }
    internet.page(POST, ThreadsPage.of("olga.hike", "Иначе").shows(1, shown).more().html());

    ask(boris, film, 204);
    othersTried();

    assertThat(parts(kept(boris, film)).get(0)).containsEntry("text", "Иначе");
    assertThat(places()).containsExactly("1/1");
    assertThat(field(film, "videoId")).isEqualTo(deleted ? null : videoId);
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }

  /**
   * The thread's start, with a video of its own, is read only the second time: the Link's video
   * stays the one it had, at its own post.
   */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aThreadReadInPartAndThenWholeKeepsTheVideoItHad(boolean deleted) throws Exception {
    String[] texts = KeptPagesTest.numbered(25);
    String shown = videoAt(FILE, VideoFiles.H264);
    String saved = ThreadsPage.address("olga.hike", 22);
    internet.page(saved, ThreadsPage.within("olga.hike", 22, texts).shows(23, shown).html());
    internet.answers(ThreadsPage.address("olga.hike", 7), 503, "text/html", new byte[0]);
    save(saved);
    String videoId = awaitVideo();
    assertThat(field(film, "keptPosts")).isEqualTo(19);
    assertThat(places()).containsExactly("17/1");
    if (deleted) {
      deleteVideo();
    }

    String earlier = "http://video.example/earlier.mp4?e=1";
    internet.page(
        ThreadsPage.address("olga.hike", 7), ThreadsPage.within("olga.hike", 7, texts).html());
    internet.page(
        POST,
        ThreadsPage.within("olga.hike", 1, texts)
            .shows(2, videoAt(earlier, VideoFiles.HEVC))
            .shows(23, shown)
            .html());
    clock.later(Duration.ofMinutes(1));
    othersTried();

    assertThat(field(film, "keptPosts")).isEqualTo(25);
    assertThat(places()).containsExactly("23/1");
    assertThat(field(film, "videoId")).isEqualTo(deleted ? null : videoId);
    assertThat(field(film, "videoState")).isNull();
    assertThat(internet.requests(FILE)).isEqualTo(1);
    assertThat(internet.requests(earlier)).isZero();
  }

  /** Until the rest is read nobody can say that there is no video, also when a Member asks. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aVideoInTheRestOfAThreadIsGotOnceThatIsRead(boolean asked) throws Exception {
    String[] texts = KeptPagesTest.numbered(25);
    String saved = ThreadsPage.address("olga.hike", 22);
    internet.page(saved, ThreadsPage.within("olga.hike", 22, texts).html());
    internet.answers(ThreadsPage.address("olga.hike", 7), 503, "text/html", new byte[0]);
    save(saved);
    awaitVideoState("NOT_VIDEO");
    if (asked) {
      TestDownloader.askFor(boris, film);
      othersTried();
      assertThat(field(film, "videoState")).isEqualTo("CHECKING");
    }

    internet.page(
        ThreadsPage.address("olga.hike", 7), ThreadsPage.within("olga.hike", 7, texts).html());
    internet.page(
        POST,
        ThreadsPage.within("olga.hike", 1, texts).shows(2, videoAt(FILE, VideoFiles.H264)).html());
    clock.later(Duration.ofMinutes(1));
    othersTried();

    assertPlays(awaitVideo(), VideoFiles.H264);
    assertThat(places()).containsExactly("2/1");
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }

  /** As Members could until #307: a Threads Link with a video from a phone. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aVideoFromBeforeThePageWasReadStaysAndADeletedOneIsNotReplaced(boolean deleted)
      throws Exception {
    internet.answers(POST, 404, "text/html", new byte[0]);
    save(POST);
    everyTry("SAVING", "WAITING_FOR_HOME");
    assertThat(new HomeComputer(mvc).finishNext()).isEqualTo("FAILED"); // A 404 there too.
    UUID videoId = UUID.randomUUID();
    jdbc.update(
        """
        UPDATE link SET video_id = ?, video_size = 10, video_chunk_size = 10,
          video_type = 'video/mp4', video_state = NULL WHERE id = ?
        """,
        videoId,
        film);
    if (deleted) {
      deleteVideo();
    }
    internet.page(
        POST,
        ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, VideoFiles.H264)).html());

    ask(boris, film, 204);
    awaitKept();
    othersTried();

    assertThat(field(film, "videoId")).isEqualTo(deleted ? null : videoId.toString());
    assertThat(field(film, "videoState")).isNull();
    assertThat(internet.requests(FILE)).isZero();
    assertThat(places()).containsExactly("1/1");
  }

  @ParameterizedTest
  @ValueSource(strings = {"link", "folder"})
  void aVideoWhoseLinkGoesWhileItArrivesLeavesNothing(String deleted) throws Exception {
    videos.onceWhileWriting(
        () ->
            pushApplied(
                anna, SyncRequests.delete(deleted, deleted.equals("link") ? film : cinema)));
    save(ThreadsPage.of("olga.hike", "Аптечка").shows(1, videoAt(FILE, VideoFiles.H264)));
    LockWaits.waitUntil(() -> internet.requests(FILE) == 1);

    othersTried();

    LockWaits.waitUntil(() -> videos.keys().size() == 1); // The other one's.
    clock.later(Duration.ofDays(1));
    othersTried();
    assertThat(internet.requests(FILE)).isEqualTo(1);
  }
}
