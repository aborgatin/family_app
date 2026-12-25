package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.links.InstagramPage.picture;
import static io.github.aborgatin.familyapp.links.InstagramPage.video;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
    List<Map<String, Object>> parts =
        (List<Map<String, Object>>) kept(boris, film).get("parts");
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
    internet.page(
        PAGE, InstagramPage.single("anna.kino", caption, pictureAt(300, 200)).html());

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
}
