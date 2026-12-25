package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.KeptPageRows.posts;
import static io.github.aborgatin.familyapp.links.KeptPagesTest.numbered;
import static io.github.aborgatin.familyapp.links.ThreadsPage.picture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * With a home downloader set up (spec #305, ticket #317), a page the server can't get for its Kept
 * page waits for it. Without one: {@link KeptPagesTest}.
 */
@TestPropertySource(
    properties = {
      "links.downloader.server-key=" + TestDownloader.KEY,
      "links.downloader.home-key=" + TestDownloader.HOME_KEY,
    })
@ExtendWith(OutputCaptureExtension.class)
class HomePagesTest extends PreviewTest {

  static final String POST = ThreadsPage.address("olga.hike", 1);
  static final String WAITING = "WAITING_FOR_HOME";
  static final String[] TEXTS = numbered(25);

  @Autowired HomePages pages;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping endpoints;

  HomeComputer home;

  @BeforeEach
  void aComputerAtHome() {
    home = new HomeComputer(mvc);
  }

  /** «film», whose post refuses the server. */
  void refusedHere(String address) throws Exception {
    internet.answers(address, 403, "text/html", new byte[0]);
    save(address);
    everyTry("SAVING", WAITING);
  }

  /** «film», a post of a source whose page has another address than the post. */
  void telegramRefusedHere() throws Exception {
    internet.answers(TelegramPage.embed(7), 403, "text/html", new byte[0]);
    save(TelegramPage.address(7));
    everyTry("SAVING", WAITING);
  }

  @Test
  void afterTheServersLastTryThePageWaitsForHome() throws Exception {
    refusedHere(POST);

    long asked = internet.requests(POST);
    clock.later(Duration.ofDays(1));
    pagesRead();
    assertThat(internet.requests(POST)).isEqualTo(asked);
    assertThat(state()).isEqualTo(WAITING);
  }

  @Test
  void aPageBroughtFromHomeIsKept() throws Exception {
    refusedHere(POST);
    home.gives(POST, ThreadsPage.of("olga.hike", "Аптечка в поход", "1/ Пластыри").html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(kept(boris, film)).containsEntry("parts", posts("Аптечка в поход", "1/ Пластыри"));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", 2)
        .containsEntry("keptIncomplete", false);
    assertThat(home.asked).containsExactly(POST);
    assertThat(home.downloader.takePage()).isNull();
    assertThat(added.events).filteredOn(event -> event.linkId().equals(film)).hasSize(1);
  }

  /** What the program is told: where to ask, how to, and no word of the Link. */
  @Test
  void aJobSaysOnlyWhatToAskTheSite() throws Exception {
    refusedHere(POST);

    Map<String, Object> job = home.downloader.takePage();

    assertThat(job)
        .containsOnlyKeys("id", "step", "address", "headers", "maxBytes")
        .containsEntry("address", POST)
        .containsEntry("maxBytes", 5 * 1024 * 1024)
        .containsEntry(
            "headers",
            Map.of(
                "User-Agent", "FamilyAppLinkPreview/1.0",
                "Accept", "text/html",
                "Accept-Language", "ru,en;q=0.7"));
  }

  @Test
  void aThreadFromItsMiddleIsReadPageByPageAtHome() throws Exception {
    String saved = ThreadsPage.address("olga.hike", 22);
    refusedHere(saved);
    for (int n : new int[] {22, 7, 1}) {
      home.gives(
          ThreadsPage.address("olga.hike", n), ThreadsPage.within("olga.hike", n, TEXTS).html());
    }

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(kept(boris, film)).containsEntry("parts", posts(TEXTS));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    assertThat(home.asked).containsExactly(saved, ThreadsPage.address("olga.hike", 7), POST);
  }

  @Test
  void aSharedAddressIsReadWhereItLedAtHome() throws Exception {
    String shared = "https://www.threads.com/share/BAabc";
    refusedHere(shared);
    home.leads(shared, POST + "?xmt=1", ThreadsPage.of("olga.hike", "Раз").html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз"));
  }

  @Test
  void everySourceIsReadAtHomeByTheSameReaders() throws Exception {
    telegramRefusedHere();
    home.gives(TelegramPage.embed(7), TelegramPage.of("Чем кормить синиц").html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(kept(boris, film))
        .containsEntry("author", TelegramPage.NAME)
        .containsEntry("parts", posts("Чем кормить синиц"));
  }

  // The pictures

  @Test
  void picturesTheServerIsRefusedComeFromHomeAndTheOthersFromTheServer() throws Exception {
    refusedHere(POST);
    String refused = "http://pictures.example/refused.jpg";
    internet.answers(refused, 403, "text/plain", new byte[0]);
    home.gives(refused, "image/jpeg", Photos.jpeg(200, 300));
    home.gives(
        POST,
        ThreadsPage.of("olga.hike", "Раз")
            .shows(1, picture(pictureAt(300, 200)), picture(refused), picture(pictureAt(100, 100)))
            .html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(sizes())
        .containsExactly(List.of("PICTURE 300×200", "PICTURE 200×300", "PICTURE 100×100"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    assertThat(home.asked).containsExactly(POST, refused);
  }

  @ParameterizedTest
  @ValueSource(strings = {"404", "403", "REFUSED", "not a picture"})
  void aPictureNotToBeHadAtHomeEitherMakesThePageIncomplete(String said) throws Exception {
    refusedHere(POST);
    String refused = "http://pictures.example/refused.jpg";
    internet.answers(refused, 403, "text/plain", new byte[0]);
    if (said.equals("not a picture")) {
      home.gives(refused, "image/jpeg", "<html>".getBytes(StandardCharsets.UTF_8));
    } else {
      home.says(refused, said);
    }
    home.gives(
        POST,
        ThreadsPage.of("olga.hike", "Раз")
            .shows(1, picture(refused), picture(pictureAt(300, 200)))
            .html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    clock.later(Duration.ofDays(1));
    assertThat(home.downloader.takePage()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"NO_CONNECTION", "503", "429"})
  void aPictureThatGivesNoAnswerAtHomeIsAskedForAgainAfterAWhile(String said) throws Exception {
    home.gives(POST, readHereWithAPicture(403, "text/plain"));
    home.says(PICTURE, said);

    assertThat(home.finishNext()).isEqualTo("LATER");

    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200")); // What there is, meanwhile.
    assertThat(state()).isNull();
    clock.later(Duration.ofMinutes(10).minusSeconds(1));
    assertThat(home.downloader.takePage()).isNull();
    clock.later(Duration.ofSeconds(1));
    home.gives(PICTURE, "image/jpeg", Photos.jpeg(200, 300));
    assertThat(home.finishNext()).isEqualTo("KEPT");
    assertThat(sizes()).containsExactly(List.of("PICTURE 200×300", "PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    clock.later(Duration.ofDays(1));
    assertThat(home.downloader.takePage()).isNull();
  }

  @Test
  void aPictureThatNeverAnswersAtHomeIsGivenUpAfterTwentyTries() throws Exception {
    home.gives(POST, readHereWithAPicture(403, "text/plain"));
    home.says(PICTURE, "NO_CONNECTION");
    for (int tried = 1; tried <= 20; tried++) {
      assertThat(home.finishNext()).isEqualTo(tried < 20 ? "LATER" : "FAILED");
      clock.later(Duration.ofMinutes(10L * tried)); // Each wait is longer.
    }

    assertThat(home.downloader.takePage()).isNull();
    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    assertThat(state()).isNull();
  }

  private static final String PICTURE = "http://pictures.example/one.jpg";

  /** «film», whose page the server reads, and whose one picture of two answers it so. */
  private String readHereWithAPicture(int status, String type) throws Exception {
    internet.answers(PICTURE, status, type, new byte[0]);
    String html =
        ThreadsPage.of("olga.hike", "Раз")
            .shows(1, picture(PICTURE), picture(pictureAt(300, 200)))
            .html();
    internet.page(POST, html);
    save(POST);
    pagesRead();
    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    assertThat(state()).isNull();
    return html;
  }

  @ParameterizedTest
  @ValueSource(ints = {403, 429, 503})
  void aPictureTheServerIsRefusedOfAPageItReadComesFromHome(int status) throws Exception {
    String html = readHereWithAPicture(status, "text/plain");
    long asked = internet.requests(POST);
    home.gives(POST, html);
    home.gives(PICTURE, "image/jpeg", Photos.jpeg(200, 300));

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(sizes()).containsExactly(List.of("PICTURE 200×300", "PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    clock.later(Duration.ofDays(1));
    pagesRead();
    assertThat(internet.requests(POST)).isEqualTo(asked);
  }

  @Test
  void aPictureRefusedAtHomeTooLeavesThePageAsItIs() throws Exception {
    home.gives(POST, readHereWithAPicture(403, "text/plain"));
    home.says(PICTURE, "403");

    home.finishNext();

    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(state()).isNull();
    assertThat(home.downloader.takePage()).isNull();
  }

  @ParameterizedTest
  @ValueSource(ints = {404, 410, 200})
  void aPictureThatIsGoneOrIsNoneIsNotAskedForAtHome(int status) throws Exception {
    readHereWithAPicture(status, "image/jpeg");

    assertThat(home.downloader.takePage()).isNull();
  }

  @Test
  void aGonePictureOfAPageFromHomeIsNotAskedForThere() throws Exception {
    refusedHere(POST);
    internet.answers(PICTURE, 404, "text/plain", new byte[0]);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").shows(1, picture(PICTURE)).html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(home.asked).containsExactly(POST);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void aWholePageGotAgainWithoutARefusedPictureStaysUntilHomeBringsIt() throws Exception {
    internet.page(POST, ThreadsPage.of("olga.hike", "Раз").html());
    save(POST);
    awaitKept();
    internet.answers(PICTURE, 403, "text/plain", new byte[0]);
    String html = ThreadsPage.of("olga.hike", "Иначе").shows(1, picture(PICTURE)).html();
    internet.page(POST, html);

    ask(boris, film, 204);
    pagesRead();

    assertThat(state()).isEqualTo(WAITING);
    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз"));
    home.gives(POST, html);
    home.says(PICTURE, "NO_CONNECTION");
    assertThat(home.finishNext()).isEqualTo("LATER");
    assertThat(state()).isEqualTo(WAITING);
    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз"));
    clock.later(Duration.ofMinutes(10));
    home.gives(PICTURE, "image/jpeg", Photos.jpeg(200, 300));
    assertThat(home.finishNext()).isEqualTo("KEPT");
    assertThat(sizes()).containsExactly(List.of("PICTURE 200×300"));
    assertThat(state()).isNull();
  }

  /** The program waits for each answer, so the server gets only a few pictures within one. */
  @Test
  void theManyPicturesOfAPostAreGotOverSeveralAnswers() throws Exception {
    refusedHere(POST);
    String[] pictures =
        IntStream.rangeClosed(1, 10)
            .mapToObj(n -> picture(pictureAt(100 + n, 100)))
            .toArray(String[]::new);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").shows(1, pictures).html());
    Map<String, Object> page = home.downloader.takePage();

    Map<String, Object> next = HomeComputer.next(home.answer(page, home.answerTo(page)));

    assertThat(next).containsEntry("address", null);
    assertThat(kept(boris, film)).isNull();
    assertThat(home.finish(next)).isEqualTo("KEPT");
    assertThat(field(film, "keptPictures")).isEqualTo(10);
  }

  // Not to be had

  @ParameterizedTest
  @ValueSource(strings = {"403", "404", "302", "REFUSED", "too large", "another page", "elsewhere"})
  void whatIsRefusedAtHomeTooHasFailed(String what) throws Exception {
    refusedHere(POST);
    String thread = ThreadsPage.of("olga.hike", "Раз").html();
    switch (what) {
      case "too large" -> home.gives(POST, thread + " ".repeat(5 * 1024 * 1024));
      case "another page" -> home.gives(POST, "<title>Threads</title>");
      case "elsewhere" -> home.leads(POST, "https://nowhere.example/@olga.hike/post/1", thread);
      default -> home.says(POST, what);
    }

    assertThat(home.finishNext()).isEqualTo("FAILED");

    assertThat(state()).isEqualTo("FAILED");
    assertThat(kept(boris, film)).isNull();
    clock.later(Duration.ofDays(1));
    assertThat(home.downloader.takePage()).isNull();
  }

  @Test
  void whatHasNothingToKeepSaysNothing() throws Exception {
    String shared = "https://www.threads.com/share/BAabc";
    refusedHere(shared);
    home.leads(shared, "https://www.threads.com/@olga.hike", "<title>Ольга</title>");

    assertThat(home.finishNext()).isEqualTo("NOTHING");

    assertThat(state()).isEqualTo("NOTHING");
  }

  @ParameterizedTest
  @ValueSource(strings = {"NO_CONNECTION", "503", "429"})
  void aSiteThatGivesNoAnswerIsAskedAgainFromHomeAfterAWhile(String said) throws Exception {
    refusedHere(POST);
    home.says(POST, said);

    assertThat(home.finishNext()).isEqualTo("LATER");

    assertThat(state()).isEqualTo(WAITING);
    clock.later(Duration.ofMinutes(10).minusSeconds(1));
    assertThat(home.downloader.takePage()).isNull();
    clock.later(Duration.ofSeconds(1));
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").html());
    assertThat(home.finishNext()).isEqualTo("KEPT");
    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз"));
  }

  @Test
  void aSiteThatNeverAnswersAtHomeHasFailedAfterTwentyTries() throws Exception {
    refusedHere(POST);
    home.says(POST, "NO_CONNECTION");
    for (int tried = 1; tried <= 20; tried++) {
      assertThat(state()).isEqualTo(WAITING);
      assertThat(home.finishNext()).isEqualTo(tried < 20 ? "LATER" : "FAILED");
      clock.later(Duration.ofMinutes(10L * tried)); // Each wait is longer.
    }

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.downloader.takePage()).isNull();
  }

  // The computer asleep

  @Test
  void aJobTheComputerFellAsleepOverIsGivenOutAgain() throws Exception {
    refusedHere(POST);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").html());
    for (int i = 0; i < 5; i++) {
      Map<String, Object> lost = home.downloader.takePage();
      assertThat(home.downloader.takePage()).isNull(); // Given out once.
      clock.later(Duration.ofMinutes(10));
      home.downloader.answerPage(lost, home.answerTo(lost)).andExpect(status().isGone());
      assertThat(state()).isEqualTo(WAITING);
    }

    assertThat(home.finishNext()).isEqualTo("KEPT");
  }

  @Test
  void aJobLostTwentyTimesHasFailed() throws Exception {
    refusedHere(POST);
    for (int i = 0; i < 20; i++) {
      assertThat(home.downloader.takePage()).isNotNull();
      clock.later(Duration.ofMinutes(10));
    }

    assertThat(home.downloader.takePage()).isNull();
    assertThat(state()).isEqualTo("FAILED");
  }

  /** A word of the job is every answer: a thread with many pictures takes longer than that. */
  @Test
  void aJobStaysTheComputersWhileItGoesOn() throws Exception {
    String saved = ThreadsPage.address("olga.hike", 2);
    refusedHere(saved);
    home.gives(saved, ThreadsPage.within("olga.hike", 2, "Раз", "Два").html());
    home.gives(POST, ThreadsPage.within("olga.hike", 1, "Раз", "Два").html());
    Map<String, Object> first = home.downloader.takePage();
    clock.later(Duration.ofMinutes(9));
    Map<String, Object> second = HomeComputer.next(home.answer(first, home.answerTo(first)));
    clock.later(Duration.ofMinutes(9));

    assertThat(home.finish(second)).isEqualTo("KEPT");
  }

  @Test
  void aJobIsTheComputersForThreeHoursAtMost() throws Exception {
    refusedHere(POST);
    String[] pictures =
        IntStream.rangeClosed(1, 30)
            .mapToObj(n -> picture("http://pictures.example/refused" + n + ".jpg"))
            .toArray(String[]::new);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").shows(1, pictures).html());
    Map<String, Object> step = home.downloader.takePage();
    for (int minutes = 0; minutes + 9 < 180; minutes += 9) {
      clock.later(Duration.ofMinutes(9));
      step = HomeComputer.next(home.answer(step, home.answerTo(step)));
    }
    clock.later(Duration.ofMinutes(9));

    home.downloader.answerPage(step, home.answerTo(step)).andExpect(status().isGone());

    assertThat(home.downloader.takePage()).isNotNull();
  }

  @Test
  void whatNobodyAtHomeTookForSevenDaysHasFailed() throws Exception {
    refusedHere(POST);
    clock.later(Duration.ofDays(7).minusSeconds(1));
    pages.endLost(); // What the app does by itself every few minutes.
    assertThat(state()).isEqualTo(WAITING);
    clock.later(Duration.ofSeconds(1));

    pages.endLost();

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.downloader.takePage()).isNull();
  }

  // What changes while it waits

  @Test
  void askingWhileItWaitsForHomeChangesNothing() throws Exception {
    refusedHere(POST);
    long asked = internet.requests(POST);

    ask(boris, film, 204);
    pagesRead();

    assertThat(state()).isEqualTo(WAITING);
    assertThat(internet.requests(POST)).isEqualTo(asked);
    assertThat(home.downloader.takePage()).isNotNull();
  }

  @Test
  void askingAfterItFailedStartsFromTheServer() throws Exception {
    refusedHere(POST);
    home.says(POST, "403");
    home.finishNext();

    ask(boris, film, 204);

    assertThat(state()).isEqualTo("SAVING");
    assertThat(home.downloader.takePage()).isNull();
    everyTry("SAVING", WAITING);
    assertThat(state()).isEqualTo(WAITING);
  }

  @Test
  void aLinkDeletedWhileItsPageIsGotAtHomeKeepsNothing() throws Exception {
    refusedHere(POST);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").html());
    Map<String, Object> job = home.downloader.takePage();

    pushApplied(anna, SyncRequests.delete("link", film));

    home.downloader.answerPage(job, home.answerTo(job)).andExpect(status().isGone());
    assertThat(kept(anna, film)).isNull();
    assertThat(home.downloader.takePage()).isNull();
  }

  /** «film», kept from its 7th post on, as the page of that one refuses the server to the end. */
  private void keptInPart() throws Exception {
    String saved = ThreadsPage.address("olga.hike", 22);
    internet.page(saved, ThreadsPage.within("olga.hike", 22, TEXTS).html());
    internet.answers(ThreadsPage.address("olga.hike", 7), 403, "text/html", new byte[0]);
    save(saved);
    everyTry(null, null);
    assertKept(true, numbered(7, 25));
  }

  @Test
  void aPageKeptInPartStaysAsItIsWhileItsRestWaitsForHome() throws Exception {
    keptInPart();
    for (int n : new int[] {22, 7, 1}) {
      home.gives(
          ThreadsPage.address("olga.hike", n), ThreadsPage.within("olga.hike", n, TEXTS).html());
    }

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertKept(false, TEXTS);
  }

  @Test
  void aPageKeptInPartWhoseRestIsRefusedAtHomeTooStaysAsItIs() throws Exception {
    keptInPart();
    home.gives(
        ThreadsPage.address("olga.hike", 22), ThreadsPage.within("olga.hike", 22, TEXTS).html());
    home.says(ThreadsPage.address("olga.hike", 7), "403");

    assertThat(home.finishNext()).isEqualTo("FAILED");

    assertKept(true, numbered(7, 25));
    assertThat(home.downloader.takePage()).isNull();
  }

  /** «film» as {@link #keptInPart}, once a Member asked for it again. */
  private void keptInPartAndAskedFor() throws Exception {
    keptInPart();
    long asked = internet.requests(ThreadsPage.address("olga.hike", 22));

    ask(boris, film, 204);
    pagesRead();

    assertThat(state()).isEqualTo(WAITING);
    assertThat(kept(boris, film)).containsEntry("parts", posts(numbered(7, 25)));
    assertThat(internet.requests(ThreadsPage.address("olga.hike", 22))).isEqualTo(asked);
  }

  @Test
  void askingForAPageKeptInPartWhoseRestWaitsForHomeSaysThatItComesLater() throws Exception {
    keptInPartAndAskedFor();
    for (int n : new int[] {22, 7, 1}) {
      home.gives(
          ThreadsPage.address("olga.hike", n), ThreadsPage.within("olga.hike", n, TEXTS).html());
    }

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertKept(false, TEXTS);
  }

  @Test
  void aPageKeptInPartAskedForThatIsRefusedAtHomeSaysSo() throws Exception {
    keptInPartAndAskedFor();
    home.says(ThreadsPage.address("olga.hike", 22), "403");

    assertThat(home.finishNext()).isEqualTo("FAILED");

    assertThat(state()).isEqualTo("FAILED");
    assertThat(kept(boris, film)).containsEntry("parts", posts(numbered(7, 25)));
  }

  // The trial of articles, which is off

  @Test
  void anArticleStillToBeReadWhenTheTrialEndedDoesNotWaitForHome() throws Exception {
    save(ArticlePage.ADDRESS);
    KeptPageRows.queue(jdbc, film, ArticlePage.ADDRESS, PageState.SAVING);

    pagesRead();

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.downloader.takePage()).isNull();
  }

  @Test
  void anArticleThatWaitedForHomeWhenTheTrialEndedHasFailedWhetherOrNotAnyoneIsThere()
      throws Exception {
    save(ArticlePage.ADDRESS);
    KeptPageRows.queue(jdbc, film, ArticlePage.ADDRESS, PageState.WAITING_FOR_HOME);

    pages.endLost(); // What the app does by itself every few minutes.

    assertThat(state()).isEqualTo("FAILED");
    assertThat(home.downloader.takePage()).isNull();
  }

  /** A Member asked for it, wherever it then comes from: its text may be another. */
  @Test
  void anIncompleteOneAskedForReplacesOneWithAsMuchAlsoFromHome() throws Exception {
    internet.page(POST, ThreadsPage.of("olga.hike", "Раз").more().html());
    save(POST);
    pagesRead();
    assertKept(true, "Раз");
    internet.answers(POST, 403, "text/html", new byte[0]);
    ask(boris, film, 204);
    everyTry("SAVING", WAITING);
    home.gives(POST, ThreadsPage.of("olga.hike", "Иначе").more().html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertKept(true, "Иначе");
  }

  /** The Member's tries are new ones, here first. */
  @Test
  void askingWhileTheServersLastTryFailsHasItReadHereAgain() throws Exception {
    String saved = ThreadsPage.address("olga.hike", 22);
    internet.page(saved, ThreadsPage.within("olga.hike", 22, TEXTS).html());
    internet.answers(ThreadsPage.address("olga.hike", 7), 403, "text/html", new byte[0]);
    save(saved);
    pagesRead();
    clock.later(Duration.ofMinutes(1));
    pagesRead();
    internet.answers(saved, 403, "text/html", new byte[0]);
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    internet.held(saved, reading, answer);
    clock.later(Duration.ofHours(1));
    // A new Link has the pages due read at once.
    pushApplied(anna, link(UUID.randomUUID(), cinema, POST));
    assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();

    ask(boris, film, 204);
    answer.countDown();
    pagesRead();

    assertThat(state()).isEqualTo("SAVING");
    assertThat(home.downloader.takePage()).isNull();
  }

  @Test
  void aKeptPageStaysWhileANewOneWaitsForHome() throws Exception {
    internet.page(POST, ThreadsPage.of("olga.hike", "Раз").html());
    save(POST);
    awaitKept();
    internet.answers(POST, 403, "text/html", new byte[0]);

    ask(boris, film, 204);
    everyTry("SAVING", WAITING);

    assertThat(state()).isEqualTo(WAITING);
    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз"));
    home.gives(POST, ThreadsPage.of("olga.hike", "Иначе").html());
    assertThat(home.finishNext()).isEqualTo("KEPT");
    assertThat(kept(boris, film)).containsEntry("parts", posts("Иначе"));
    assertThat(state()).isNull();
  }

  // Only what it was asked

  @Test
  void anAnswerSentTwiceCountsOnce() throws Exception {
    String saved = ThreadsPage.address("olga.hike", 2);
    refusedHere(saved);
    home.gives(saved, ThreadsPage.within("olga.hike", 2, "Раз", "Два").html());
    home.gives(POST, ThreadsPage.within("olga.hike", 1, "Раз", "Два").html());
    Map<String, Object> first = home.downloader.takePage();
    Map<String, Object> said = home.answer(first, home.answerTo(first));

    // As when the app's answer was lost on the way.
    assertThat(home.answer(first, home.answerTo(first))).isEqualTo(said);

    assertThat(home.finish(HomeComputer.next(said))).isEqualTo("KEPT");
    assertThat(kept(boris, film)).containsEntry("parts", posts("Раз", "Два"));
  }

  @Test
  void answersForAJobNotGivenOutAreRefused() throws Exception {
    refusedHere(POST);
    HomeComputer.Answer page =
        new HomeComputer.Answer(
            "200",
            POST,
            "text/html",
            ThreadsPage.of("olga.hike", "Чужое").html().getBytes(StandardCharsets.UTF_8));
    Map<String, Object> madeUp = Map.of("id", UUID.randomUUID(), "step", 1);
    home.downloader.answerPage(madeUp, page).andExpect(status().isGone());

    Map<String, Object> job = home.downloader.takePage();
    TestDownloader.of(mvc).answerPage(job, page).andExpect(status().isGone());
    assertThat(home.finish(job)).isEqualTo("FAILED"); // The site has nothing: a 404.
    home.downloader.answerPage(job, page).andExpect(status().isGone());

    assertThat(kept(boris, film)).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "200 OK", "KEPT", "99999999999"})
  void anAnswerThatCannotBeReadIsNone(String said) throws Exception {
    refusedHere(POST);
    Map<String, Object> job = home.downloader.takePage();

    home.downloader
        .answerPage(job, new HomeComputer.Answer(said, POST, null, new byte[0]))
        .andExpect(status().isBadRequest());

    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").html());
    assertThat(home.finish(job)).isEqualTo("KEPT"); // It is still the computer's.
  }

  @Test
  void theHomeKeyOpensNothingButItsJobs() throws Exception {
    TestDownloader program = home.downloader;

    assertThat(
            KeyedCalls.assertOpensNothingBut(
                "/api/downloader/", program.key(), program.ip(), mvc, endpoints))
        .contains("GET /api/sync/pull", "POST /api/links/kept-pages");
    anna.postJson(TestDownloader.PAGES, "{}").andExpect(status().isUnauthorized());
  }

  /** Nor does a program from before page jobs get one: it asks only there. */
  @Test
  void aPageIsNoVideoJobAndTheServersDownloaderGetsNone() throws Exception {
    telegramRefusedHere();
    TestDownloader server = TestDownloader.of(mvc);
    server.result(server.takeId(), "FAILED"); // The post's video, which has jobs of its own.

    assertThat(server.takePage()).isNull();
    assertThat(home.downloader.take())
        .containsOnlyKeys("id", "address", "maxSeconds", "maxBytes")
        .containsEntry("address", TelegramPage.address(7));
    assertThat(home.downloader.take()).isNull();
    assertThat(home.downloader.takePage()).isNotNull(); // Neither waits for the other.
  }

  @Test
  void theAddressIsNotLogged(CapturedOutput output) throws Exception {
    refusedHere(POST);
    home.gives(POST, ThreadsPage.of("olga.hike", "Раз").html());
    home.finishNext();

    assertThat(output).doesNotContain("olga.hike").doesNotContain(TestDownloader.HOME_KEY);
  }
}
