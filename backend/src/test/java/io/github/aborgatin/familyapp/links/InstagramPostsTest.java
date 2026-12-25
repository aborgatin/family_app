package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.links.InstagramPage.picture;
import static io.github.aborgatin.familyapp.links.InstagramPage.video;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.lang.Nullable;

/**
 * The Kept page of a Link to an Instagram post (spec #305, ticket #312), read from the page the
 * site has of it for other sites to show.
 */
class InstagramPostsTest extends PreviewTest {

  static final String CODE = "Cpost1-_";
  static final String POST = "http://www.instagram.com/p/Cpost1-_/";
  static final String PAGE = InstagramPage.address(CODE);

  void awaitKept() throws Exception {
    LockWaits.waitUntil(() -> kept(boris, film) != null);
  }

  /** The text of the one part of the Kept page of «film». */
  @SuppressWarnings("unchecked")
  Object text() {
    List<Map<String, Object>> parts = (List<Map<String, Object>>) kept(boris, film).get("parts");
    assertThat(parts).hasSize(1);
    return parts.get(0).get("text");
  }

  @Test
  void aCarouselIsKeptWithItsCaptionItsAccountAndEverySlideInFull() throws Exception {
    internet.page(
        PAGE,
        InstagramPage.carousel(
                "anna.kino",
                "Зимние мультфильмы\n\nДля всей семьи <3 #зима",
                picture(pictureAt(300, 200)),
                picture(pictureAt(200, 300)),
                picture(pictureAt(100, 100)))
            .html());

    save(POST);
    awaitKept();

    assertThat(kept(boris, film)).containsEntry("author", "anna.kino");
    assertThat(text()).isEqualTo("Зимние мультфильмы\n\nДля всей семьи <3 #зима");
    assertThat(sizes())
        .containsExactly(List.of("PICTURE 300×200", "PICTURE 200×300", "PICTURE 100×100"));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("address", POST)
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", 1)
        .containsEntry("keptPictures", 3)
        .containsEntry("keptIncomplete", false);
  }

  @Test
  void aVideoInACarouselIsItsCoverInItsPlace() throws Exception {
    internet.page(
        PAGE,
        InstagramPage.carousel(
                "anna.kino",
                "На катке",
                video(pictureAt(200, 300)),
                picture(pictureAt(300, 200)),
                video(pictureAt(100, 100)))
            .html());

    save(POST);
    awaitKept();

    assertThat(sizes())
        .containsExactly(List.of("VIDEO 200×300", "PICTURE 300×200", "VIDEO 100×100"));
    assertThat(field(film, "keptPictures")).isEqualTo(1);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Лес за городом\n\nПервый снег <3 & тишина\n#лес @petr.primer",
        "#лес",
        "anna.kino",
        ""
      })
  void aSinglePictureIsKeptWithTheCaptionThePageShows(String caption) throws Exception {
    internet.page(PAGE, InstagramPage.single("anna.kino", caption, pictureAt(300, 200)).html());

    save(POST);
    awaitKept();

    assertThat(kept(boris, film)).containsEntry("author", "anna.kino");
    assertThat(text()).isEqualTo(caption);
    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void aCarouselWhosePageDoesNotGiveItsSlidesIsKeptInPart() throws Exception {
    internet.page(
        PAGE,
        InstagramPage.carousel(
                "anna.kino",
                "Зимние мультфильмы",
                picture(pictureAt(300, 200)),
                picture(pictureAt(200, 300)))
            .withoutData()
            .html());

    save(POST);
    awaitKept();

    assertThat(text()).isEqualTo("Зимние мультфильмы");
    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void aPostThatIsOnlyAVideoHasNothingToKeep() throws Exception {
    internet.page(
        PAGE, InstagramPage.onlyVideo("anna.kino", "На катке", pictureAt(200, 300)).html());

    save(POST);

    awaitState("NOTHING");
    assertThat(kept(boris, film)).isNull();
    assertThat(field(film, "keptPosts")).isNull();
  }

  /** So that no failure of the site leaves a message on a video's Link. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.instagram.com/reel/Cpost1-_/?igsh=abc",
        "http://www.instagram.com/reels/Cpost1-_/",
        "http://www.instagram.com/anna.kino/reel/Cpost1-_/",
        "http://www.instagram.com/tv/Cpost1-_",
        "http://www.instagram.com/share/reel/BAabc/"
      })
  void aReelHasNothingToKeepWhateverItsPageSays(String address) throws Exception {
    internet.answers(PAGE, 503, "text/html", new byte[0]);

    save(address);

    awaitState("NOTHING");
    assertThat(internet.requests(PAGE)).isZero();
    assertThat(kept(boris, film)).isNull();
  }

  static Stream<Arguments> refusals() {
    return Stream.of(
        Arguments.of("a post that is gone or private", InstagramPage.broken()),
        Arguments.of("a page that only names the site", "<title>Instagram</title>"),
        Arguments.of(
            "another post",
            InstagramPage.single("anna.kino", "Другой", "http://pictures.example/1.jpg")
                .of("Cother")
                .html()),
        Arguments.of(
            "a post without its author",
            InstagramPage.single("", "Лес", "http://pictures.example/1.jpg").html()),
        Arguments.of(
            "a post without its picture", InstagramPage.single("anna.kino", "Лес", "").html()));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("refusals")
  void whatIsNotThePostIsARefusal(String what, String html) throws Exception {
    internet.page(PAGE, html);

    save(POST);

    refusedToTheEnd();
  }

  @Test
  void aLoginPageInsteadOfThePostIsARefusal() throws Exception {
    internet.redirects(PAGE, "/accounts/login/?next=1");
    internet.page(InstagramPage.SITE + "/accounts/login/?next=1", "<title>Login</title>");

    save(POST);

    refusedToTheEnd();
  }

  /** «film» is asked for again, and after the last try has failed. */
  void refusedToTheEnd() throws Exception {
    pagesRead();
    assertThat(state()).isEqualTo("SAVING");
    clock.later(Duration.ofMinutes(1));
    pagesRead();
    clock.later(Duration.ofHours(1));
    pagesRead();
    assertThat(state()).isEqualTo("FAILED");
    assertThat(kept(boris, film)).isNull();
  }

  /** The page of the post is there, with one picture. */
  void hasPost() {
    internet.page(PAGE, InstagramPage.single("anna.kino", "Лес", pictureAt(300, 200)).html());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.instagram.com/p/Cpost1-_/?img_index=3&igsh=abc%3D%3D",
        "http://www.instagram.com/p/Cpost1-_?utm_source=ig_web_copy_link#a",
        "http://instagram.com/anna.kino/p/Cpost1-_/",
        "http://m.instagram.com/p/Cpost1-_/",
        "http://Instagr.am/p/Cpost1-_/"
      })
  void everyFormOfAPostsAddressIsRecognised(String address) throws Exception {
    hasPost();

    save(address);
    awaitKept();

    assertThat(text()).isEqualTo("Лес");
    assertThat(field(film, "address")).isEqualTo(address);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.instagram.com/share/p/BAabc/",
        "http://www.instagram.com/share/BAabc",
        "http://instagram.com/share/BAabc/?igsh=1"
      })
  void aSharedAddressLeadsToThePost(String shared) throws Exception {
    hasPost();
    internet.redirects(shared, POST + "?img_index=2");
    internet.page(POST + "?img_index=2", "<title>Instagram</title>");

    save(shared);
    awaitKept();

    assertThat(text()).isEqualTo("Лес");
    assertThat(field(film, "address")).isEqualTo(shared);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/anna.kino/", "/reel/Cpost1-_/"})
  void aSharedAddressOfSomethingElseHasNothingToKeep(String to) throws Exception {
    String shared = "http://www.instagram.com/share/BAabc/";
    internet.redirects(shared, to);
    internet.page("http://www.instagram.com" + to, "<title>Instagram</title>");

    save(shared);

    awaitState("NOTHING");
    assertThat(kept(boris, film)).isNull();
  }

  static Stream<Arguments> astray() {
    return Stream.of(
        Arguments.of("nowhere", null),
        Arguments.of("to a login page", "http://www.instagram.com/accounts/login/?next=1"),
        Arguments.of("to another site", "http://other.example/p/Cpost1-_/"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("astray")
  void aSharedAddressThatDoesNotLeadToInstagramsPostIsARefusal(String what, @Nullable String to)
      throws Exception {
    String shared = "http://www.instagram.com/share/BAabc/";
    hasPost();
    if (to != null) {
      internet.redirects(shared, to);
    }
    internet.page(to == null ? shared : to, "<title>Instagram</title>");

    save(shared);

    refusedToTheEnd();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.instagram.com/",
        "http://www.instagram.com/anna.kino/",
        "http://www.instagram.com/stories/anna.kino/123/",
        "http://www.instagram.com/reels/",
        "http://www.instagram.com/reels/audio/123/",
        "http://notinstagram.com/p/Cpost1-_/"
      })
  void whatIsNoPostIsLeftAlone(String address) throws Exception {
    hasPost();

    save(address);

    assertThat(state()).isNull();
    pagesRead();
    assertThat(internet.requests(PAGE)).isZero();
    assertThat(kept(boris, film)).isNull();
  }
}
