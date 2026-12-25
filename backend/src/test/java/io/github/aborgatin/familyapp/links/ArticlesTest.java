package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.links.ArticlePage.ADDRESS;
import static io.github.aborgatin.familyapp.links.ArticlePage.FIRST;
import static io.github.aborgatin.familyapp.links.ArticlePage.SECOND;
import static io.github.aborgatin.familyapp.links.ArticlePage.TITLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonCompareMode;

/**
 * Keeping an article when a Member asks (spec #305, ticket #319), with the trial on. Off: {@link
 * ArticlesOffTest}.
 */
@TestPropertySource(
    properties = {
      "links.articles.enabled=true",
      "links.downloader.server-key=" + TestDownloader.KEY,
      "links.downloader.home-key=" + TestDownloader.HOME_KEY,
    })
class ArticlesTest extends PreviewTest {

  @Autowired Links links;

  /** «film» is a Link to this page, and Boris asks for its text. */
  private void askFor(ArticlePage page) throws Exception {
    internet.page(ADDRESS, page.html());
    save(ADDRESS);
    ask(boris, film, 204);
  }

  /** The parts of the Kept page of «film», each as «KIND text». */
  private List<String> keptParts() throws Exception {
    return parts(awaitKept()).stream()
        .map(part -> (part.get("kind") + " " + part.get("text")).strip())
        .toList();
  }

  /** The parts of {@link ArticlePage#with} an article, these between its paragraphs. */
  private static List<String> around(String... between) {
    return Stream.of(
            List.of("HEADING " + TITLE, "PARAGRAPH " + FIRST),
            List.of(between),
            List.of("PARAGRAPH " + SECOND))
        .flatMap(List::stream)
        .toList();
  }

  @Test
  void theTextAloneIsKeptWhenAMemberAsks() throws Exception {
    askFor(ArticlePage.with("<h2>Рама и&nbsp;колёса</h2>"));

    assertThat(keptParts()).isEqualTo(around("HEADING Рама и колёса"));
    assertThat(awaitKept()).containsEntry("author", ArticlePage.AUTHOR);
    // No posts: that is how the Link says that it is an article.
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("pageReadable", false)
        .containsEntry("keptPosts", 0)
        .containsEntry("keptPictures", 0)
        .containsEntry("keptIncomplete", false);
  }

  @Test
  void nothingIsGotByItself() throws Exception {
    internet.page(ADDRESS, ArticlePage.with("").html());

    save(ADDRESS);

    previewsRead();
    pagesRead();
    assertThat(state()).isNull();
    assertThat(kept(boris, film)).isNull();
    assertThat(internet.requests(ADDRESS)).isEqualTo(1); // For its preview.
  }

  @Test
  void theDevicesLearnThatTheTrialIsOn() throws Exception {
    boris
        .get("/api/links/kept-pages")
        .andExpect(status().isOk())
        .andExpect(content().json("{\"articles\":true}", JsonCompareMode.STRICT));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://www.instagram.com/olga.hike/",
        "https://www.threads.com/@olga.hike",
        "https://t.me/marina_pechet",
      })
  void aKnownSourceHasNoArticles(String address) throws Exception {
    save(address);

    ask(boris, film, 409);

    assertThat(state()).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://youtu.be/dune",
        "https://www.youtube.com/watch?v=dune",
        "https://YouTube.com/shorts/dune",
        "https://m.youtube.com/watch?v=dune",
      })
  void aYouTubePageHoldsAVideoNotAnArticle(String address) throws Exception {
    save(address);

    ask(boris, film, 409);

    assertThat(state()).isNull();
  }

  /** One asked for before the app left YouTube out. */
  @Test
  void aYouTubePageStillQueuedIsNotRead() throws Exception {
    String video = "https://www.youtube.com/watch?v=dune";
    internet.page(video, ArticlePage.with("").html());
    save(video);
    KeptPageRows.queue(jdbc, film, video, PageState.SAVING);

    pagesRead();

    assertThat(state()).isEqualTo("NOTHING");
    assertThat(kept(boris, film)).isNull();
    assertThat(internet.requests(video)).isZero();
  }

  @Test
  void aSiteThatOnlySoundsLikeYouTubeMayHaveArticles() throws Exception {
    String page = "http://notyoutube.com/a";
    internet.page(page, ArticlePage.with("").html());
    save(page);

    ask(boris, film, 204);

    assertThat(keptParts()).isEqualTo(around());
  }

  // What is taken of the page

  static Stream<Arguments> taken() {
    return Stream.of(
        Arguments.of(
            "a list",
            "<ul><li>Рама</li><li>Колёса<ul><li>12 дюймов</li></ul></li></ul>",
            "PARAGRAPH • Рама\n• Колёса\n  • 12 дюймов"),
        Arguments.of(
            "a list by numbers",
            "<ol><li>Измерьте рост</li><li>Сравните с <b>таблицей</b></li></ol>",
            "PARAGRAPH 1. Измерьте рост\n2. Сравните с таблицей"),
        Arguments.of(
            "a table",
            "<table><tr><th>Рост</th><th>Колёса</th></tr><tr><td>100 см</td><td>14</td></tr></table>",
            "PARAGRAPH Рост | Колёса\n100 см | 14"),
        Arguments.of("lines", "<p>Рост<br>\n   и возраст</p>", "PARAGRAPH Рост\nи возраст"),
        Arguments.of(
            "words with links and signs",
            "<p>Смотрите <a href=\"/x\">таблицу</a> &lt;b&gt; и <i>меряйте</i>.</p>",
            "PARAGRAPH Смотрите таблицу <b> и меряйте."),
        Arguments.of("a quote", "<blockquote>Не спешите</blockquote>", "PARAGRAPH Не спешите"),
        Arguments.of(
            "text without paragraphs",
            "<div>Не спешите<br><br>Меряйте</div>",
            "PARAGRAPH Не спешите\n\nМеряйте"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void taken(String what, String markup, String part) throws Exception {
    askFor(ArticlePage.with(markup));

    assertThat(keptParts()).isEqualTo(around(part));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "<script>var a = 'Скрипт';</script>",
        "<style>p { color: red }</style>",
        "<p style=\"color:red; display: none\">Скрытый текст</p>",
        "<div style=\"visibility:hidden\"><p>Скрытый текст</p></div>",
        "<p hidden>Скрытый текст</p>",
        "<p aria-hidden=\"true\">Скрытый текст</p>",
        "<span class=\"visually-hidden\">Скрытый текст</span>",
        "<!-- Скрытый текст -->",
        "<div class=\"ad-block advert\"><p>Купите самокат со скидкой, только сегодня.</p></div>",
        "<p>Реклама</p>",
        "<aside><p>Подпишитесь на нашу рассылку, чтобы ничего не пропустить.</p></aside>",
        "<nav><p>Велосипеды и самокаты</p></nav>",
        "<h3>Читайте также</h3><ul><li><a href=\"/c\">Как выбрать самокат</a></li></ul>",
        "<p><a href=\"/c\">Как выбрать самокат</a></p>",
        "<form><p>Ваш адрес</p><input value=\"почта\"><button>Отправить</button></form>",
        "<iframe src=\"https://ads.example/\">Реклама тут</iframe>",
        "<div class=\"comments\"><article><p>А мы взяли на вырост.</p></article></div>",
      })
  void whatIsNoTextOfTheArticleIsLeftOut(String markup) throws Exception {
    askFor(ArticlePage.with(markup));

    assertThat(keptParts()).isEqualTo(around());
  }

  @Test
  void thePicturesAreKeptInTheirPlacesWithTheirCaptions() throws Exception {
    askFor(
        ArticlePage.with(
            "<figure><img src=\"%s\"><figcaption>Рама</figcaption></figure><p>Посередине.</p><img src=\"data:image/gif;base64,AA\" data-src=\"%s\">"
                .formatted(pictureAt(300, 200), pictureAt(20, 30))));

    assertThat(keptParts()).isEqualTo(around("PICTURE Рама", "PARAGRAPH Посередине.", "PICTURE"));
    assertThat(sizes())
        .containsExactly(
            List.of(),
            List.of(),
            List.of("PICTURE 300×200"),
            List.of(),
            List.of("PICTURE 20×30"),
            List.of());
    assertThat(field(film, "keptPictures")).isEqualTo(2);
    assertThat(field(film, "keptPosts")).isEqualTo(0);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  static Stream<Arguments> pictures() {
    return Stream.of(
        Arguments.of(
            "of several sizes one wide enough",
            "<img src=\"small.jpg\" srcset=\"/a.jpg 400w, /wide.jpg 1700w, /b.jpg 4000w\">"),
        Arguments.of(
            "of several sizes written close",
            "<img srcset=\"/a,b.jpg 400w,/wide.jpg 1700w,/b.jpg 4000w\">"),
        Arguments.of("of the only size", "<img srcset=\"/wide.jpg\">"),
        Arguments.of(
            "not of a new format",
            "<picture><source srcset=\"/new.webp 1700w\"><img src=\"/wide.jpg\"></picture>"),
        Arguments.of("larger where it leads", "<a href=\"/full.jpg\"><img src=\"/wide.jpg\"></a>"),
        Arguments.of("written twice", "<img src=\"/wide.jpg\"><img src=\"/wide.jpg\">"),
        Arguments.of(
            "beside a counter and an icon",
            "<img src=\"/dot.png\" width=\"1\" height=\"1\"><img src=\"/i.svg\"><img src=\"/wide.jpg\">"),
        Arguments.of(
            "beside one of another article",
            "<a href=\"/c\"><img src=\"/c.jpg\"></a><img src=\"/wide.jpg\">"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void pictures(String what, String markup) throws Exception {
    internet.answers("http://velo.example/wide.jpg", 200, "image/jpeg", Photos.jpeg(300, 200));

    askFor(ArticlePage.with(markup));

    assertThat(keptParts()).isEqualTo(around("PICTURE"));
    assertThat(sizes()).contains(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  // Limits

  private static String numbered(int paragraphs) {
    return IntStream.rangeClosed(1, paragraphs)
        .mapToObj(n -> "<p>Абзац номер " + n + ".</p>")
        .collect(Collectors.joining());
  }

  @Test
  void anArticleOfMoreThanAHundredParagraphsIsWhole() throws Exception {
    askFor(ArticlePage.with(numbered(150)));

    assertThat(keptParts()).hasSize(153).contains("PARAGRAPH Абзац номер 150.");
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void anArticleOverTheCharactersIsCutAndIncomplete() throws Exception {
    askFor(ArticlePage.with("<p>" + "Длинно. ".repeat(15_000) + "</p>"));

    List<String> parts = keptParts();
    assertThat(parts).hasSize(3);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void theHundredAndFirstPictureMakesItIncomplete() throws Exception {
    String pictures =
        IntStream.rangeClosed(1, 101)
            .mapToObj(n -> "<img src=\"" + pictureAt(100 + n, 100) + "\">")
            .collect(Collectors.joining());

    askFor(ArticlePage.with(pictures));

    assertThat(keptParts()).contains("PARAGRAPH " + SECOND);
    assertThat(field(film, "keptPictures")).isEqualTo(100);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void aMissingPictureMakesItIncomplete() throws Exception {
    askFor(ArticlePage.with("<img src=\"/none.jpg\">"));

    awaitKept();
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  /** The pages of all others wait meanwhile. */
  @Test
  void aListOfCountlessListsIsReadAsSoonAsAnyPage() throws Exception {
    askFor(ArticlePage.with("<ul><li>Рама" + "<ul></ul>".repeat(300_000) + "</li></ul>"));

    assertThat(keptParts()).isEqualTo(around("PARAGRAPH • Рама"));
  }

  // Without an article

  @Test
  void aPageWithTooLittleTextHasNoArticle() throws Exception {
    askFor(ArticlePage.of("<p>Скоро здесь будет статья о велосипедах.</p>"));

    awaitState("NOTHING");
    assertThat(kept(boris, film)).isNull();
    assertThat(home().downloader.takePage()).isNull();
  }

  @Test
  void aFileIsNoArticle() throws Exception {
    internet.answers(
        ADDRESS,
        200,
        "application/pdf",
        ArticlePage.with("").html().getBytes(StandardCharsets.UTF_8));
    save(ADDRESS);

    ask(boris, film, 204);

    awaitState("NOTHING");
  }

  @Test
  void anArticleCanBeAskedForAgainAfterNoneWasFound() throws Exception {
    askFor(ArticlePage.of("<p>Скоро.</p>"));
    awaitState("NOTHING");
    internet.page(ADDRESS, ArticlePage.with("").html());

    ask(boris, film, 204);

    assertThat(keptParts()).isEqualTo(around());
  }

  @Test
  void aRefusedPageComesFromTheHomeDownloaderAsAPostDoes() throws Exception {
    internet.answers(ADDRESS, 403, "text/html", new byte[0]);
    save(ADDRESS);
    ask(boris, film, 204);
    everyTry("SAVING", "WAITING_FOR_HOME");
    HomeComputer home = home();
    home.gives(ADDRESS, ArticlePage.with("").html());

    assertThat(home.finishNext()).isEqualTo("KEPT");

    assertThat(keptParts()).isEqualTo(around());
  }

  private HomeComputer home() {
    return new HomeComputer(mvc);
  }

  // Afterwards

  @Test
  void gettingItAgainTakesTheOldOnesPlace() throws Exception {
    askFor(ArticlePage.with(""));
    awaitKept();
    internet.page(ADDRESS, ArticlePage.with("<p>Дополнено.</p>").html());

    ask(anna, film, 204);
    pagesRead();

    assertThat(keptParts()).isEqualTo(around("PARAGRAPH Дополнено."));
  }

  @Test
  void theServerFindsItByItsWords() throws Exception {
    askFor(ArticlePage.with("<p>Берите с запасом седла.</p>"));
    awaitKept();

    assertThat(links.search(UUID.fromString(SyncRequests.memberId(boris)), "запасом СЕДЛА"))
        .extracting(SavedLink::id)
        .containsExactly(film);
  }
}
