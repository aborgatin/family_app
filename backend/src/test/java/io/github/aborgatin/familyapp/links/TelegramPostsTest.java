package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.links.KeptPageRows.posts;
import static io.github.aborgatin.familyapp.links.TelegramPage.address;
import static io.github.aborgatin.familyapp.links.TelegramPage.embed;
import static io.github.aborgatin.familyapp.links.TelegramPage.picture;
import static io.github.aborgatin.familyapp.links.TelegramPage.roundVideo;
import static io.github.aborgatin.familyapp.links.TelegramPage.video;
import static io.github.aborgatin.familyapp.links.TelegramPage.videoAlone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The Kept page of a Link to a public channel's post in Telegram (spec #305, ticket #313). */
class TelegramPostsTest extends PreviewTest {

  @Test
  void aPostIsKeptWithTheChannelsNameAndItsLines() throws Exception {
    internet.page(
        embed(7), TelegramPage.of("<b>Пирог</b> с яблоками<br/><br/>Мука &#33;<br/>Масло").html());

    save(address(7));

    assertThat(awaitKept())
        .containsEntry("author", TelegramPage.NAME)
        .containsEntry("parts", posts("Пирог с яблоками\n\nМука !\nМасло"));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("address", address(7))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", 1)
        .containsEntry("keptPictures", 0)
        .containsEntry("keptIncomplete", false);
  }

  static Stream<Arguments> addresses() {
    return Stream.of(
        Arguments.of(
            "under words",
            "https://site.example/a?b=1&amp;c=2",
            "рецепт",
            "рецепт (https://site.example/a?b=1&c=2)"),
        Arguments.of(
            "in bold",
            "https://site.example/a",
            "<b>весь</b> рецепт",
            "весь рецепт (https://site.example/a)"),
        Arguments.of(
            "written out",
            "https://site.example/a",
            "https://site.example/a",
            "https://site.example/a"),
        Arguments.of("without https", "http://site.example/", "Site.example", "Site.example"),
        Arguments.of(
            "in Russian", "https://site.example/%D0%B0", "site.example/а", "site.example/а"),
        Arguments.of("an account", "https://t.me/anna_kino", "@anna_kino", "@anna_kino"),
        Arguments.of("a tag", "?q=%23pirog", "#pirog", "#pirog"),
        Arguments.of(
            "a letter", "mailto:anna@site.example", "anna@site.example", "anna@site.example"),
        Arguments.of("under nothing seen", "https://site.example/a", "&#8203;", ""));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void addresses(String what, String address, String shown, String kept) throws Exception {
    internet.page(
        embed(7),
        TelegramPage.of("Вот: <a href=\"" + address + "\" onclick=\"\">" + shown + "</a>!").html());

    save(address(7));

    assertThat(awaitKept()).containsEntry("parts", posts("Вот: " + kept + "!"));
  }

  @Test
  void whatIsWrittenWithEffectsIsKeptAsText() throws Exception {
    internet.page(
        embed(7),
        TelegramPage.of(
                "<tg-emoji emoji-id=\"5\"><i class=\"emoji\" style=\"background-image:url('//a/b.png')\">"
                    + "<b>🥧</b></i></tg-emoji>&nbsp;Мама:<br/><blockquote expandable>«Пеки&nbsp;час»"
                    + "</blockquote><br/><tg-spoiler>Секрет</tg-spoiler> &lt;b&gt;")
            .html());

    save(address(7));

    assertThat(awaitKept()).containsEntry("parts", posts("🥧 Мама:\n«Пеки час»\nСекрет <b>"));
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 3})
  void thePicturesAreKeptInOrderWithTheText(int pictures) throws Exception {
    String[] all = {
      picture(pictureAt(300, 200)), picture(pictureAt(20, 30)), picture(pictureAt(100, 90))
    };
    internet.page(
        embed(7), TelegramPage.of("Пирог<br/>Чай").shows(Arrays.copyOf(all, pictures)).html());

    save(address(7));

    Map<String, Object> kept = awaitKept();
    assertThat(sizes())
        .containsExactly(
            List.of("PICTURE 300×200", "PICTURE 20×30", "PICTURE 100×90").subList(0, pictures));
    assertThat(kept)
        .extracting("parts")
        .asInstanceOf(LIST)
        .first()
        .extracting("text")
        .isEqualTo("Пирог\nЧай");
    assertThat(field(film, "keptPosts")).isEqualTo(1);
    assertThat(field(film, "keptPictures")).isEqualTo(pictures);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void picturesWithoutATextAreKept() throws Exception {
    internet.page(embed(7), TelegramPage.of("").shows(picture(pictureAt(300, 200))).html());

    save(address(7));

    awaitKept();
    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200"));
  }

  @Test
  void aVideoKeepsItsPlaceByItsCoverAndThePostItsText() throws Exception {
    internet.page(
        embed(7),
        TelegramPage.of("Пирог")
            .shows(video(pictureAt(300, 200)), picture(pictureAt(20, 30)))
            .html());

    save(address(7));

    awaitKept();
    assertThat(sizes()).containsExactly(List.of("VIDEO 300×200", "PICTURE 20×30"));
    assertThat(field(film, "keptPictures")).isEqualTo(1);
  }

  @Test
  void aVideoWithoutACoverKeepsItsPlace() throws Exception {
    internet.page(embed(7), TelegramPage.of("Пирог").shows(videoAlone()).html());

    save(address(7));

    awaitKept();
    assertThat(sizes()).containsExactly(List.of("VIDEO null×null"));
  }

  @Test
  void aRoundVideoKeepsItsPlaceByItsCover() throws Exception {
    internet.page(embed(7), TelegramPage.of("").shows(roundVideo(pictureAt(200, 200))).html());

    save(address(7));

    awaitKept();
    assertThat(sizes()).containsExactly(List.of("VIDEO 200×200"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  static Stream<Arguments> notKept() {
    return Stream.of(
        Arguments.of("a file", TelegramPage.attachment("document_wrap")),
        Arguments.of("a voice message", TelegramPage.attachment("voice_player")),
        Arguments.of("a sticker", TelegramPage.attachment("sticker_wrap")),
        Arguments.of("a moving sticker", TelegramPage.attachment("tgsticker_wrap")),
        Arguments.of("a video sticker", TelegramPage.attachment("videosticker")),
        Arguments.of("a poll", TelegramPage.attachment("poll")),
        Arguments.of("a place", TelegramPage.attachment("location_wrap")),
        Arguments.of("a contact", TelegramPage.attachment("contact_wrap")),
        Arguments.of("a game", TelegramPage.attachment("game")),
        Arguments.of("something for sale", TelegramPage.attachment("invoice")),
        Arguments.of("something shown in the app alone", TelegramPage.notShown()));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("notKept")
  void aTextWithWhatIsNotKeptIsIncomplete(String what, String markup) throws Exception {
    internet.page(embed(7), TelegramPage.of("Пирог").shows(markup).html());

    save(address(7));

    assertThat(awaitKept()).containsEntry("parts", posts("Пирог"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://t.me/marina_pechet/7",
        "https://www.T.me/marina_pechet/7/",
        "https://telegram.me/marina_pechet/7",
        "https://t.me/s/marina_pechet/7",
        "https://t.me/marina_pechet/7?single",
        "https://t.me/marina_pechet/7?comment=12"
      })
  void everyFormOfAPostsAddressLeadsToIt(String address) throws Exception {
    internet.page(embed(7), TelegramPage.of("Пирог").html());

    save(address);

    assertThat(awaitKept()).containsEntry("parts", posts("Пирог"));
    assertThat(field(film, "address")).isEqualTo(address);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://t.me/marina_pechet",
        "https://t.me/s/marina_pechet",
        "https://t.me/c/1234567890/7",
        "https://t.me/+AbCdEf123",
        "https://t.me/joinchat/AbCdEf123",
        "https://t.me/",
        "https://telegram.org/marina_pechet/7",
        "https://nott.me/marina_pechet/7"
      })
  void anAddressThatIsNoPublicPostsShowsNothing(String address) throws Exception {
    save(address);

    assertThat(field(film, "pageState")).isNull();
    previewsRead();
    assertThat(field(film, "pageState")).isNull();
    assertThat(kept(boris, film)).isNull();
    assertThat(internet.requests()).noneMatch(asked -> asked.contains("embed"));
  }

  static Stream<Arguments> notGiven() {
    return Stream.of(
        Arguments.of("removed", TelegramPage.error("Post not found")),
        Arguments.of(
            "of a channel made private",
            TelegramPage.error("Channel with username <b>@marina_pechet</b> not found")),
        Arguments.of(
            "shown in the app alone", TelegramPage.of("").shows(TelegramPage.notShown()).html()),
        Arguments.of("another page", "<title>Telegram</title>"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("notGiven")
  void aPostThatIsNotGivenIsRefusedAndAskedForAgain(String what, String page) throws Exception {
    internet.page(embed(7), page);

    save(address(7));
    for (int tries = 1; tries <= 3; tries++) {
      assertThat(field(film, "pageState")).isEqualTo("SAVING");
      pagesRead();
      assertThat(internet.requests(embed(7))).isEqualTo(tries);
      clock.later(Duration.ofHours(1));
    }

    assertThat(field(film, "pageState")).isEqualTo("FAILED");
    assertThat(kept(boris, film)).isNull();
  }

  @Test
  void aPostOfWhatIsNotKeptHasNothing() throws Exception {
    internet.page(embed(7), TelegramPage.of("").shows(TelegramPage.attachment("poll")).html());

    save(address(7));

    LockWaits.waitUntil(() -> "NOTHING".equals(field(film, "pageState")));
    assertThat(kept(boris, film)).isNull();
  }
}
