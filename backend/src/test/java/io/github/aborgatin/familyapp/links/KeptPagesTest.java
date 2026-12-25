package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.KeptPageRows.posts;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.SyncRequests;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.lang.Nullable;

/**
 * The Kept page of a Link to a Threads post (spec #305, ticket #308): the author's thread, read
 * some time after the Link is saved, through the push and the pull.
 */
class KeptPagesTest extends PreviewTest {

  static final String POST = ThreadsPage.address("olga.hike", 1);

  /** The requests of the readers of Kept pages; a preview's, of the same page, are others. */
  final List<Map<String, List<String>>> reads = new CopyOnWriteArrayList<>();

  @BeforeEach
  void noReads() {
    reads.clear();
  }

  /** The site answers the address so, and {@link #reads} has what the readers asked. */
  void answers(String address, int status, String html) {
    internet.answers(
        address, status, "text/html; charset=\"utf-8\"", html.getBytes(StandardCharsets.UTF_8));
    internet.beforeAnswering(
        address,
        exchange -> {
          if ("FamilyAppLinkPreview/1.0"
              .equals(exchange.getRequestHeaders().getFirst("User-Agent"))) {
            reads.add(Map.copyOf(exchange.getRequestHeaders()));
          }
        });
  }

  /** The Kept page of «film» as the device pulls it; {@code null} without one. */
  @Nullable
  Map<String, Object> kept(Browser device) {
    return kept(device, film);
  }

  @Test
  void anAuthorsThreadIsKeptWholeInOrderWithoutAnyonesReplies() throws Exception {
    answers(
        POST,
        200,
        ThreadsPage.of("olga.hike", "Аптечка в поход", "1/ Пластыри\nтрёх размеров", "2/ Градусник")
            .reply("petr.primer", "А йод?", "Йод тоже")
            .suggests("anna.kino", "Мультфильмы")
            .html());

    save(POST);

    assertThat(awaitKept())
        .containsEntry("linkId", film.toString())
        .containsEntry("author", "olga.hike")
        .containsEntry(
            "parts", posts("Аптечка в поход", "1/ Пластыри\nтрёх размеров", "2/ Градусник"))
        .containsOnlyKeys("linkId", "author", "parts");
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", 3)
        .containsEntry("keptPictures", 0)
        .containsEntry("keptIncomplete", false);
  }

  /** Boris asks for the page of «film», and it answers so once {@code answer} is counted down. */
  void askedWhileHeld(String address, ThreadsPage page, CountDownLatch answer) throws Exception {
    CountDownLatch asked = new CountDownLatch(1);
    internet.heldPage(address, page.html(), asked, answer);
    ask(boris, film, 204);
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
  }

  /** The page answers with a thread of two once {@code answer} is counted down. */
  void savedWhileHeld(CountDownLatch answer) throws Exception {
    CountDownLatch asked = new CountDownLatch(1);
    internet.heldPage(POST, ThreadsPage.of("olga.hike", "Раз", "Два").html(), asked, answer);
    save(POST);
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  void aPostOfSomeoneElseAmongTheContinuationsIsLeftOut() throws Exception {
    answers(
        POST, 200, ThreadsPage.of("olga.hike", "Раз", "Два").joined("petr.primer", "Чужое").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("Раз", "Два"));
  }

  @Test
  void aSinglePostIsKeptToo() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "Одна мысль").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("Одна мысль"));
    assertThat(field(film, "keptPosts")).isEqualTo(1);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void aPageIsAskedForAsTextByTheAppsOwnNameWithoutALogin() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "Одна мысль").html());

    save(POST);
    awaitKept();

    assertThat(reads).hasSize(1);
    assertThat(reads.get(0))
        .containsEntry("Accept", List.of("text/html"))
        .containsEntry("User-agent", List.of("FamilyAppLinkPreview/1.0"))
        .containsOnlyKeys("Accept", "Accept-language", "User-agent", "Host", "Connection");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://threads.net/t/Dpost1-_",
        "http://www.threads.net/share/BAabc",
        "http://threads.com/share/BAabc/?xmt=1"
      })
  void aSharedAddressLeadsToThePost(String shared) throws Exception {
    internet.redirects(shared, POST + "?xmt=AQF");
    answers(POST + "?xmt=AQF", 200, ThreadsPage.of("olga.hike", "Раз", "Два").html());

    save(shared);

    assertThat(awaitKept()).containsEntry("parts", posts("Раз", "Два"));
    assertThat(field(film, "address")).isEqualTo(shared);
  }

  @Test
  void aSharedAddressOfAnAccountHasNothingToKeep() throws Exception {
    internet.redirects("http://threads.com/share/BAabc", "https://www.threads.com/@olga.hike");
    answers("https://www.threads.com/@olga.hike", 200, "<title>Ольга</title>");

    save("http://threads.com/share/BAabc");

    awaitState("NOTHING");
    assertThat(kept(boris)).isNull();
    clock.later(Duration.ofDays(1));
    pagesRead();
    assertThat(reads).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.threads.com/@olga.hike",
        "http://www.threads.com/",
        "http://threads.example/@olga.hike/post/abc",
        "http://notthreads.com/@olga.hike/post/abc"
      })
  void anAddressThatIsNoPostOfAKnownSourceIsLeftAlone(String address) throws Exception {
    answers(address, 200, ThreadsPage.of("olga.hike", "Раз").html());

    save(address);
    assertThat(state()).isNull();
    pagesRead();

    assertThat(reads).isEmpty();
    assertThat(kept(boris)).isNull();
  }

  static Stream<ThreadsPage> partOfAThread() {
    return Stream.of(
        ThreadsPage.of("olga.hike", "Раз", "Два").more(),
        ThreadsPage.of("olga.hike", "Раз", "Два").withoutContinuations(),
        ThreadsPage.of("olga.hike", "Раз", "Два").withoutThoseAbove());
  }

  @ParameterizedTest
  @MethodSource
  void partOfAThread(ThreadsPage page) throws Exception {
    answers(POST, 200, page.html());

    save(POST);

    assertThat((List<?>) awaitKept().get("parts")).isNotEmpty();
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void anAnswerUnderSomeoneElsesPostIsWholeWithoutTheirs() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "Мой ответ").under("petr.primer").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("Мой ответ"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  static String[] numbered(int posts) {
    return numbered(1, posts);
  }

  static String[] numbered(int first, int last) {
    return IntStream.rangeClosed(first, last).mapToObj(n -> "№" + n).toArray(String[]::new);
  }

  /** The site has the thread: the page of each of its posts, as Threads gives it. */
  void hasThread(String... texts) {
    hasThreadUnder(new String[0], texts);
  }

  /** The same thread, answering a post of the last of these accounts. */
  void hasThreadUnder(String[] accounts, String... texts) {
    for (int n = 1; n <= texts.length; n++) {
      answers(
          ThreadsPage.address("olga.hike", n),
          200,
          ThreadsPage.within("olga.hike", n, texts)
              .under(accounts)
              .reply("petr.primer", "Чужой ответ", "Ответ автора")
              .html());
    }
  }

  @ParameterizedTest
  @CsvSource({"2,2", "8,25", "22,25", "25,25", "100,100"})
  void aThreadSavedFromItsMiddleIsKeptWholeFromItsFirstPost(int saved, int there) throws Exception {
    hasThread(numbered(there));
    String address = ThreadsPage.address("olga.hike", saved);

    save(address);

    assertThat(awaitKept()).containsEntry("parts", posts(numbered(there)));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("address", address)
        .containsEntry("keptPosts", there)
        .containsEntry("keptIncomplete", false);
  }

  @Test
  void theWayUpAThreadEndsAndWhatWasFoundIsKeptInOrder() throws Exception {
    hasThread(numbered(200));

    save(ThreadsPage.address("olga.hike", 200));

    List<Map<String, Object>> parts = parts(awaitKept());
    assertThat(parts).hasSizeGreaterThan(50);
    int first = Integer.parseInt(((String) parts.get(0).get("text")).substring(1));
    assertThat(first).isGreaterThan(1);
    assertThat(parts).isEqualTo(posts(numbered(first, first + parts.size() - 1)));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    assertThat(reads).hasSizeLessThan(10);
  }

  /** «film», saved at post 22 of 25: kept from the 7th on, as that one's page answers so. */
  void savedInPart(int status) throws Exception {
    hasThread(numbered(25));
    answers(ThreadsPage.address("olga.hike", 7), status, "");
    save(ThreadsPage.address("olga.hike", 22));
    pagesRead();
    assertKept(true, numbered(7, 25));
  }

  /** As the Link's row says it too: a post that is there, whatever is still to be read of it. */
  void assertKept(boolean incomplete, String... texts) throws Exception {
    assertThat(kept(boris)).containsEntry("parts", posts(texts));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", texts.length)
        .containsEntry("keptIncomplete", incomplete);
  }

  @ParameterizedTest
  @ValueSource(ints = {403, 429, 503})
  void whatWasFoundIsKeptAtOnceAndTheRestGotOnALaterTry(int status) throws Exception {
    savedInPart(status);
    UUID page = keptPageId(boris, film);
    hasThread(numbered(25));

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertKept(false, numbered(25));
    assertThat(keptPageId(boris, film)).isEqualTo(page);
    reads.clear();
    clock.later(Duration.ofDays(1));
    pagesRead();
    assertThat(reads).isEmpty();
  }

  @Test
  void whatWasFoundIsAllThereIsWhenAPostAboveIsGone() throws Exception {
    savedInPart(404);
    reads.clear();

    clock.later(Duration.ofDays(1));
    pagesRead();

    assertThat(reads).isEmpty();
    assertKept(true, numbered(7, 25));
  }

  @ParameterizedTest
  @ValueSource(ints = {7, 22})
  void whatWasFoundStaysAsItIsWhenEveryTryFails(int unread) throws Exception {
    savedInPart(503);
    answers(ThreadsPage.address("olga.hike", unread), 503, "");
    long before = version(boris);
    reads.clear();

    for (int i = 0; i < 4; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }

    // Two more tries, each of the page of post 22 and, when it answers, of the one above.
    assertThat(reads).hasSize(unread == 22 ? 2 : 4);
    assertKept(true, numbered(7, 25));
    assertThat(SyncRequests.change(boris, before, "link", film)).isNull();
    assertThat(changedSince(before)).isEmpty();
  }

  /** The Kept page of «film», if it was written after this Version, even if nothing changed. */
  List<Map<String, Object>> changedSince(long version) throws Exception {
    return SyncRequests.changes(boris, "kept_page").stream()
        .filter(change -> film.toString().equals(SyncRequests.fieldsOf(change).get("linkId")))
        .filter(change -> ((Number) change.get("version")).longValue() > version)
        .toList();
  }

  @Test
  void aLaterTryThatFindsMoreButNotAllReplacesWhatWasFound() throws Exception {
    hasThread(numbered(40));
    answers(ThreadsPage.address("olga.hike", 25), 503, "");
    save(ThreadsPage.address("olga.hike", 40));
    pagesRead();
    assertKept(true, numbered(25, 40));
    hasThread(numbered(40));
    answers(ThreadsPage.address("olga.hike", 10), 503, "");

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertKept(true, numbered(10, 40));
  }

  @Test
  void aLaterTryThatFindsLessLeavesWhatWasFound() throws Exception {
    hasThread(numbered(40));
    answers(ThreadsPage.address("olga.hike", 10), 503, "");
    save(ThreadsPage.address("olga.hike", 40));
    pagesRead();
    answers(ThreadsPage.address("olga.hike", 25), 503, "");

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertKept(true, numbered(10, 40));
  }

  @Test
  void theEndOfAThreadIsGotOnALaterTry() throws Exception {
    hasThread(numbered(5));
    answers(
        ThreadsPage.address("olga.hike", 3),
        200,
        ThreadsPage.within("olga.hike", 3, numbered(4)).more().html());
    answers(POST, 503, "");
    save(ThreadsPage.address("olga.hike", 3));
    pagesRead();
    assertKept(true, numbered(4));
    answers(POST, 200, ThreadsPage.of("olga.hike", numbered(5)).html());

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertKept(false, numbered(5));
  }

  @Test
  void whatWasFoundAndDeletedWhileItsRestIsReadDoesNotComeBack() throws Exception {
    savedInPart(503);
    CountDownLatch asked = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    internet.heldPage(
        ThreadsPage.address("olga.hike", 22),
        ThreadsPage.within("olga.hike", 22, numbered(25)).html(),
        asked,
        answer);
    clock.later(Duration.ofMinutes(1));
    // A new Link has the pages due read at once.
    pushApplied(anna, link(UUID.randomUUID(), cinema, ThreadsPage.address("olga.hike", 1)));
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();

    pushApplied(boris, SyncRequests.delete("kept_page", keptPageId(boris, film)));
    answer.countDown();
    pagesRead();

    assertThat(kept(boris)).isNull();
    assertThat(field(film, "keptPosts")).isNull();
  }

  @Test
  void whatWasFoundAndDeletedDoesNotComeBack() throws Exception {
    savedInPart(503);
    hasThread(numbered(25));

    pushApplied(boris, SyncRequests.delete("kept_page", keptPageId(boris, film)));
    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertThat(kept(boris)).isNull();
    assertThat(state()).isNull();
  }

  @Test
  void aThreadWhoseFirstPostWasSeenIsWholeWithoutItsOwnPage() throws Exception {
    hasThread(numbered(5));
    answers(POST, 503, "");

    save(ThreadsPage.address("olga.hike", 3));

    assertThat(awaitKept()).containsEntry("parts", posts(numbered(5)));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  /** As when the author went on from one post twice, or the thread is longer than a page has. */
  @Test
  void theSavedPostIsKeptWhenTheFirstPostsPageDoesNotHaveIt() throws Exception {
    hasThread("Раз", "Два", "Три");
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз", "Другое").html());

    save(ThreadsPage.address("olga.hike", 3));

    assertThat(awaitKept()).containsEntry("parts", posts("Раз", "Два", "Три"));
  }

  @Test
  void theEndOfAThreadIsKeptWhenOnlyTheSavedPostsPageHasIt() throws Exception {
    hasThread(numbered(5));
    answers(POST, 200, ThreadsPage.of("olga.hike", numbered(3)).more().html());

    save(ThreadsPage.address("olga.hike", 3));

    assertThat(awaitKept()).containsEntry("parts", posts(numbered(5)));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void anAnswerToAReplyInTheAuthorsOwnThreadIsKeptAlone() throws Exception {
    answers(
        POST,
        200,
        ThreadsPage.of("olga.hike", "Мой ответ").under("olga.hike", "petr.primer").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("Мой ответ"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void anAnswerInTwoPostsUnderSomeoneElsesIsKeptFromItsOwnFirst() throws Exception {
    hasThreadUnder(new String[] {"petr.primer"}, "Мой ответ", "И ещё");

    save(ThreadsPage.address("olga.hike", 2));

    assertThat(awaitKept()).containsEntry("parts", posts("Мой ответ", "И ещё"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @ParameterizedTest
  @CsvSource({"100,100,false", "101,100,true"})
  void aThreadIsKeptUpToAHundredPosts(int there, int kept, boolean incomplete) throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", numbered(there)).html());

    save(POST);

    assertThat((List<?>) awaitKept().get("parts"))
        .hasSize(kept)
        .last()
        .isEqualTo(Map.of("kind", "POST", "text", "№" + kept));
    assertThat(field(film, "keptPosts")).isEqualTo(kept);
    assertThat(field(film, "keptIncomplete")).isEqualTo(incomplete);
  }

  @Test
  void aThreadIsKeptUpToAHundredThousandCharacters() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "я".repeat(99_999), "🎒", "Не вошло").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("я".repeat(99_999), "🎒"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void aPostOverTheLimitIsCutBetweenCharacters() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "я".repeat(99_999), "🎒🎒").html());

    save(POST);

    assertThat(awaitKept()).containsEntry("parts", posts("я".repeat(99_999), "🎒"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void markupInAPostIsItsTextAndWhatNoTextCanHaveIsLeftOut() throws Exception {
    answers(
        POST,
        200,
        ThreadsPage.of("olga.hike", " <b>Раз</b><script>alert(1)</script>\u0000 &amp; \"два\"\n\n")
            .html());

    save(POST);

    assertThat(awaitKept())
        .containsEntry("parts", posts("<b>Раз</b><script>alert(1)</script> &amp; \"два\""));
  }

  @ParameterizedTest
  @CsvSource({"3000000,true", "6000000,false"})
  void aPageMayBeLargerThanAPreviewsButNotAnySize(int bytes, boolean read) throws Exception {
    answers(
        POST, 200, "<!--" + "x".repeat(bytes) + "-->" + ThreadsPage.of("olga.hike", "Раз").html());

    save(POST);
    pagesRead();

    assertThat(kept(boris) != null).isEqualTo(read);
  }

  static Stream<Arguments> failures() {
    return Stream.of(
        Arguments.of("trouble at the site", 503, ""),
        Arguments.of("no such post", 404, "<title>Not found</title>"),
        Arguments.of("a page without its data", 200, "<title>Threads</title>"),
        Arguments.of("another post", 200, ThreadsPage.at("olga.hike", 5, "Другой").html()),
        Arguments.of(
            "broken data",
            200,
            "<script type=\"application/json\">{\"text_post_app_info\":</script>"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("failures")
  void whatIsNotGivenIsAskedForAgainAfterAMinuteAndAnHourAndThenHasFailed(
      String what, int status, String html) throws Exception {
    answers(POST, status, html);
    save(POST);
    assertThat(state()).isEqualTo("SAVING");
    pagesRead();
    assertThat(reads).hasSize(1);

    clock.later(Duration.ofSeconds(50));
    pagesRead();
    assertThat(reads).hasSize(1);
    clock.later(Duration.ofSeconds(10));
    pagesRead();
    assertThat(reads).hasSize(2);

    clock.later(Duration.ofMinutes(58));
    pagesRead();
    assertThat(reads).hasSize(2);
    assertThat(state()).isEqualTo("SAVING");
    clock.later(Duration.ofMinutes(2));
    pagesRead();
    assertThat(reads).hasSize(3);
    assertThat(state()).isEqualTo("FAILED");

    clock.later(Duration.ofDays(2));
    pagesRead();
    assertThat(reads).hasSize(3);
    assertThat(kept(boris)).isNull();
  }

  @Test
  void aLoginPageInsteadOfThePostIsARefusal() throws Exception {
    internet.redirects(POST, "/login/?next=1");
    answers(ThreadsPage.SITE + "/login/?next=1", 200, "<title>Log in</title>");

    save(POST);
    pagesRead();

    assertThat(state()).isEqualTo("SAVING");
    assertThat(kept(boris)).isNull();
  }

  @Test
  void aPageGivenOnTheSecondTryIsKept() throws Exception {
    answers(POST, 503, "");
    save(POST);
    pagesRead();
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз").html());

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertThat(kept(boris)).containsEntry("parts", posts("Раз"));
    assertThat(state()).isNull();
  }

  /** «film» whose page was tried in vain to the end. */
  void failed() throws Exception {
    answers(POST, 503, "");
    save(POST);
    triedInVainToTheEnd();
    reads.clear();
  }

  @Test
  void aFailedOneIsGotAgainWhenAMemberAsks() throws Exception {
    failed();
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз").html());

    ask(boris, film, 204);

    assertThat(awaitKept()).containsEntry("parts", posts("Раз"));
    assertThat(state()).isNull();
    assertThat(added.events).filteredOn(event -> event.linkId().equals(film)).hasSize(1);
  }

  @Test
  void aKeptPageIsGotAgainWhenAMemberAsksAndReplacedOnceItIsRead() throws Exception {
    UUID page = savedThread();
    CountDownLatch answer = new CountDownLatch(1);

    askedWhileHeld(POST, ThreadsPage.of("olga.hike", "Иначе"), answer);
    assertThat(state()).isEqualTo("SAVING");
    assertThat(kept(anna)).containsEntry("parts", posts("Раз", "Два"));
    assertThat(field(film, "keptPosts")).isEqualTo(2);
    answer.countDown();
    pagesRead();

    assertKept(false, "Иначе");
    assertThat(keptPageId(boris, film)).isEqualTo(page);
    assertThat(added.events).filteredOn(event -> event.linkId().equals(film)).hasSize(1);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("failures")
  void aKeptPageThatCanNotBeGotAgainStaysAndTheLinkSaysSo(String what, int status, String html)
      throws Exception {
    savedThread();
    answers(POST, status, html);
    reads.clear();

    ask(boris, film, 204);
    pagesRead();
    ask(anna, film, 204);
    pagesRead();
    assertThat(reads).hasSize(1);
    assertThat(state()).isEqualTo("SAVING");
    for (int i = 0; i < 3; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }

    assertThat(reads).hasSize(3);
    assertStayed(false, "Раз", "Два");

    answers(POST, 200, ThreadsPage.of("olga.hike", "Иначе").html());
    ask(boris, film, 204);
    pagesRead();
    assertKept(false, "Иначе");
  }

  /** The Kept page there was is as it was, and the Link says that getting it again failed. */
  private void assertStayed(boolean incomplete, String... texts) throws Exception {
    assertThat(kept(boris)).containsEntry("parts", posts(texts));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", "FAILED")
        .containsEntry("keptPosts", texts.length)
        .containsEntry("keptIncomplete", incomplete);
  }

  /** «film», whose thread goes on beyond what its page gives, was asked for again. */
  void gotAgainInPart(String... texts) throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз", "Два").more().html());
    save(POST);
    pagesRead();
    assertKept(true, "Раз", "Два");
    answers(POST, 200, ThreadsPage.of("olga.hike", texts).more().html());

    ask(boris, film, 204);
    pagesRead();
  }

  @Test
  void anIncompleteOneAMemberAskedForReplacesAnIncompleteOneWithAsManyPosts() throws Exception {
    gotAgainInPart("Раз", "Иначе");

    assertKept(true, "Раз", "Иначе");
  }

  @Test
  void anIncompleteOneWithFewerPostsReplacesNoneEvenWhenAMemberAsked() throws Exception {
    gotAgainInPart("Иначе");

    assertStayed(true, "Раз", "Два");
  }

  @Test
  void anIncompleteOneNeverReplacesACompleteOne() throws Exception {
    savedThread();
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз", "Два", "Три").more().html());

    ask(boris, film, 204);
    pagesRead();

    assertStayed(false, "Раз", "Два");
  }

  /** Its rest may come on a later try, so the Link says that it failed only after the last. */
  @Test
  void anIncompleteOneWhoseRestMayComeNeverReplacesACompleteOne() throws Exception {
    hasThread(numbered(25));
    save(ThreadsPage.address("olga.hike", 22));
    pagesRead();
    assertKept(false, numbered(25));
    answers(ThreadsPage.address("olga.hike", 7), 503, "");

    ask(boris, film, 204);
    pagesRead();
    assertThat(state()).isEqualTo("SAVING");
    assertThat(kept(boris)).containsEntry("parts", posts(numbered(25)));
    for (int i = 0; i < 2; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }

    assertStayed(false, numbered(25));
  }

  @Test
  void aKeptPageStaysWhenItsSourceHasNothingToKeepAnyMore() throws Exception {
    savedThread();
    internet.redirects(POST, "https://www.threads.com/@olga.hike");
    answers("https://www.threads.com/@olga.hike", 200, "<title>Ольга</title>");

    ask(boris, film, 204);
    pagesRead();

    assertStayed(false, "Раз", "Два");
  }

  @Test
  void askingForOneKeptInPartHasItReadNowWithAllItsTriesHoweverOften() throws Exception {
    savedInPart(503);

    for (int i = 0; i < 2; i++) {
      ask(boris, film, 204);
      pagesRead();
      assertKept(true, numbered(7, 25));
    }
    reads.clear();
    for (int i = 0; i < 4; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }

    // Two more tries, each of the page of post 22 and of the one above.
    assertThat(reads).hasSize(4);
    assertKept(true, numbered(7, 25));
  }

  @Test
  void askingForOneKeptInPartOnceMoreBeforeItIsReadChangesNothing() throws Exception {
    savedInPart(503);
    answers(ThreadsPage.address("olga.hike", 22), 503, "");
    reads.clear();

    ask(boris, film, 204);
    pagesRead();
    ask(anna, film, 204);
    pagesRead();
    assertThat(reads).hasSize(1);
    assertThat(state()).isEqualTo("SAVING");
    for (int i = 0; i < 3; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }

    assertThat(reads).hasSize(3);
    assertStayed(true, numbered(7, 25));
  }

  /** The try under way is the last of those that come by themselves; the Member's are others. */
  @Test
  void askingForOneKeptInPartWhileItsLastTryFailsHasItReadAgain() throws Exception {
    savedInPart(503);
    clock.later(Duration.ofMinutes(1));
    pagesRead();
    String address = ThreadsPage.address("olga.hike", 22);
    answers(address, 503, "");
    CountDownLatch asked = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    internet.held(address, asked, answer);
    clock.later(Duration.ofHours(1));
    // A new Link has the pages due read at once.
    pushApplied(anna, link(UUID.randomUUID(), cinema, POST));
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();

    ask(boris, film, 204);
    hasThread(numbered(25));
    answer.countDown();
    pagesRead();

    assertKept(false, numbered(25));
  }

  @Test
  void askingForOneKeptInPartWhileItsRestIsBeingReadChangesNothing() throws Exception {
    savedInPart(503);
    CountDownLatch answer = new CountDownLatch(1);
    askedWhileHeld(
        ThreadsPage.address("olga.hike", 22),
        ThreadsPage.within("olga.hike", 22, numbered(25)),
        answer);

    ask(anna, film, 204);
    answer.countDown();
    pagesRead();

    // The page of the rest is asked for once a try.
    assertThat(internet.requests(ThreadsPage.address("olga.hike", 7))).isEqualTo(2);
    assertKept(true, numbered(7, 25));
    hasThread(numbered(25));
    clock.later(Duration.ofHours(1));
    pagesRead();
    assertKept(false, numbered(25));
  }

  @Test
  void aKeptPageDeletedWhileItIsGotAgainDoesNotComeBack() throws Exception {
    UUID page = savedThread();
    CountDownLatch answer = new CountDownLatch(1);
    askedWhileHeld(POST, ThreadsPage.of("olga.hike", "Иначе"), answer);

    pushApplied(boris, SyncRequests.delete("kept_page", page));
    answer.countDown();
    pagesRead();

    assertThat(kept(boris)).isNull();
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", null);
  }

  @Test
  void aDeletedOneIsGotAgainOnlyWhenAMemberAsks() throws Exception {
    UUID page = savedThread();
    pushApplied(boris, SyncRequests.delete("kept_page", page));
    reads.clear();
    clock.later(Duration.ofDays(1));
    pagesRead();
    assertThat(reads).isEmpty();

    ask(anna, film, 204);
    pagesRead();

    assertKept(false, "Раз", "Два");
    assertThat(keptPageId(boris, film)).isNotEqualTo(page);
  }

  @ParameterizedTest
  @CsvSource({
    "http://www.threads.com/@olga.hike/post/Dpost1-_,true",
    "http://www.threads.com/@olga.hike,false",
    "http://nowhere.example/,false"
  })
  void aLinkSaysWhetherItsPageCanBeKept(String address, boolean readable) throws Exception {
    save(address);

    assertThat(field(film, "pageReadable")).isEqualTo(readable);
  }

  @Test
  void askedForAgainItHasAllItsTriesAndAskingMeanwhileChangesNothing() throws Exception {
    failed();

    ask(boris, film, 204);
    pagesRead();
    assertThat(state()).isEqualTo("SAVING");
    ask(anna, film, 204);
    pagesRead();
    assertThat(reads).hasSize(1);

    for (int i = 0; i < 3; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }
    assertThat(reads).hasSize(3);
    assertThat(state()).isEqualTo("FAILED");
  }

  @Test
  void onlyALinkTheMemberSeesOfAKnownSourceIsAskedFor() throws Exception {
    save("http://nowhere.example/");
    UUID own = UUID.randomUUID();
    pushApplied(anna, link(own, annasOwn, POST));

    boris
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("link.source_unknown"));
    boris
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(own))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("link.not_found"));
    ask(anna, UUID.randomUUID(), 404);
    anna.postJson("/api/links/kept-pages", "{}").andExpect(status().isBadRequest());
  }

  @Test
  void otherWritesGoOnWhileThePageIsRead() throws Exception {
    CountDownLatch answer = new CountDownLatch(1);
    savedWhileHeld(answer);

    pushApplied(boris, SyncRequests.upsert("link", film, "{\"note\":\"В поход\"}"));
    pushApplied(anna, link(UUID.randomUUID(), annasOwn, "http://nowhere.example/"));
    assertThat(state()).isEqualTo("SAVING");
    answer.countDown();

    assertThat(awaitKept()).containsEntry("parts", posts("Раз", "Два"));
    assertThat(field(film, "note")).isEqualTo("В поход");
    // Nor is it a Link added, nor the Folder used last.
    assertThat(added.events).hasSize(2);
    assertThat(SyncRequests.changes(anna, "last_folder"))
        .singleElement()
        .extracting(row -> row.get("fields"))
        .isEqualTo(Map.of("folderId", annasOwn.toString()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"link", "folder"})
  void aLinkDeletedWhileItsPageIsReadKeepsNothing(String deleted) throws Exception {
    CountDownLatch answer = new CountDownLatch(1);
    savedWhileHeld(answer);
    long before = version(anna);

    pushApplied(anna, SyncRequests.delete(deleted, deleted.equals("link") ? film : cinema));
    Map<String, Object> tombstone = SyncRequests.change(anna, before, "link", film);
    assertThat(tombstone).containsEntry("deleted", true);
    answer.countDown();
    UUID other = UUID.randomUUID();
    pushApplied(anna, folder(other, "Другая", "SHARED"));
    pagesRead(other);

    assertThat(kept(anna)).isNull();
    // Not even written again, as it would be with a Kept page.
    assertThat(SyncRequests.change(anna, before, "link", film)).isEqualTo(tombstone);
  }

  UUID savedThread() throws Exception {
    answers(POST, 200, ThreadsPage.of("olga.hike", "Раз", "Два").html());
    save(POST);
    awaitKept();
    return keptPageId(boris, film);
  }

  /** What the device pulls of the Kept page since then: its tombstone, no text. */
  void assertGone(Browser device, long since, UUID page) throws Exception {
    assertThat(SyncRequests.change(device, since, "kept_page", page))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    assertThat(kept(device)).isNull();
  }

  static long version(Browser device) throws Exception {
    return SyncRequests.version(SyncRequests.pull(device, 0));
  }

  @Test
  void aKeptPageIsSeenAsItsLinkIsWhenTheLinkMoves() throws Exception {
    UUID page = savedThread();
    long before = version(boris);

    pushApplied(anna, move(film, annasOwn));
    assertGone(boris, before, page);
    assertThat(kept(anna)).containsEntry("parts", posts("Раз", "Два"));

    before = version(boris);
    pushApplied(anna, move(film, cinema));
    assertThat(SyncRequests.fieldsOf(SyncRequests.change(boris, before, "kept_page", page)))
        .containsEntry("parts", posts("Раз", "Два"));
  }

  @Test
  void aKeptPageIsSeenAsItsFolderIsWhenItsVisibilityChanges() throws Exception {
    UUID page = savedThread();
    long before = version(boris);

    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));
    assertGone(boris, before, page);
    assertThat(kept(anna)).isNotNull();

    before = version(boris);
    pushApplied(anna, folderVisibility(cinema, "SHARED"));
    assertThat(SyncRequests.fieldsOf(SyncRequests.change(boris, before, "kept_page", page)))
        .containsEntry("author", "olga.hike");
  }

  @ParameterizedTest
  @ValueSource(strings = {"link", "folder"})
  void aKeptPageGoesWithItsLinkAndFolder(String deleted) throws Exception {
    UUID page = savedThread();
    long before = version(boris);

    pushApplied(anna, SyncRequests.delete(deleted, deleted.equals("link") ? film : cinema));

    assertGone(boris, before, page);
    assertGone(anna, before, page);
  }

  @Test
  void aPushCanOnlyDeleteAKeptPageAndLeavesTheLink() throws Exception {
    UUID page = savedThread();
    long before = version(anna);

    SyncRequests.push(
            boris,
            SyncRequests.upsert("kept_page", page, "{\"author\":\"boris\"}"),
            SyncRequests.upsert(
                "kept_page",
                UUID.randomUUID(),
                "{\"linkId\":\"%s\",\"author\":\"boris\",\"parts\":[]}".formatted(film)))
        .andExpect(jsonPath("$.results[*].code", contains("sync.read_only", "sync.read_only")));
    pushApplied(
        boris, SyncRequests.upsert("link", film, "{\"keptPosts\":7,\"pageState\":\"FAILED\"}"));
    assertThat(kept(anna)).containsEntry("author", "olga.hike");
    assertThat(field(film, "keptPosts")).isEqualTo(2);
    assertThat(state()).isNull();

    pushApplied(boris, SyncRequests.delete("kept_page", page));

    assertGone(anna, before, page);
    assertThat(SyncRequests.fields(anna, "link", film))
        .containsEntry("address", POST)
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", null)
        .containsEntry("keptPictures", null)
        .containsEntry("keptIncomplete", null);
    SyncRequests.push(boris, SyncRequests.delete("kept_page", page))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
    pagesRead();
    assertThat(kept(anna)).isNull();
  }

  @Test
  void aKeptPageOfAPrivateFolderIsNotDeletedByAnotherMember() throws Exception {
    UUID page = savedThread();
    pushApplied(anna, folderVisibility(cinema, "PRIVATE"));

    SyncRequests.push(boris, SyncRequests.delete("kept_page", page))
        .andExpect(jsonPath("$.results[*].code", contains("folder.not_found")));

    assertThat(kept(anna)).isNotNull();
  }
}
