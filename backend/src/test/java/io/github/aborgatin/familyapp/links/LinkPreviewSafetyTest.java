package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.recipes.Photos;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What reading a stranger's page never does (spec #235, ticket #263): reach an address that isn't
 * public, or take more time or memory than allowed. Links are saved through the push; what was
 * connected to is what {@code FakeInternet} saw.
 */
class LinkPreviewSafetyTest extends PreviewTest {

  static final String PAGE = "http://site.example/page";
  static final String TITLE = "<title>Страница</title>";
  static final String WITH_PICTURE =
      TITLE + "<meta property=\"og:image\" content=\"http://pictures.example/a.jpg\">";

  /** The addresses connected to but for the marker's own. */
  List<String> connections() {
    return internet.connections().stream().limit(internet.connections().size() - 1L).toList();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "127.0.0.1",
        "127.1",
        "2130706433",
        "0.0.0.0",
        "10.1.2.3",
        "100.64.0.1",
        "169.254.169.254",
        "172.16.0.1",
        "172.31.255.255",
        "192.0.0.1",
        "192.0.2.1",
        "192.88.99.1",
        "192.168.1.1",
        "198.18.0.1",
        "198.51.100.1",
        "203.0.113.1",
        "224.0.0.1",
        "240.0.0.1",
        "255.255.255.255",
        "[::]",
        "[::1]",
        "[::ffff:10.0.0.1]",
        "[::127.0.0.1]",
        "[64:ff9b::7f00:1]",
        "[100::1]",
        "[2001::1]",
        "[2001:db8::1]",
        "[2002:7f00:1::]",
        "[3fff::1]",
        "[fc00::1]",
        "[fd12:3456::1]",
        "[fe80::1]",
        "[fec0::1]",
        "[ff02::1]"
      })
  void anAddressThatIsNotPublicIsNeverConnectedTo(String host) throws Exception {
    save("http://" + host + "/page");
    previewsRead();

    assertThat(connections()).isEmpty();
    assertThat(field(film, "pageTitle")).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"10.0.0.5", "::1", "fd00::5"})
  void aNameResolvingToOneIsRefusedAlsoWhenAnotherOfItsAddressesIsPublic(String inside)
      throws Exception {
    internet.resolves("site.example", "93.184.215.14", inside);
    internet.page(PAGE, TITLE);

    save(PAGE);
    previewsRead();

    assertThat(connections()).isEmpty();
    // Refused for good, not tried again.
    clock.set(clock.instant().plus(Duration.ofDays(1)));
    internet.resolves("site.example", "93.184.215.14");
    previewsRead();
    assertThat(field(film, "pageTitle")).isNull();
  }

  @Test
  void aPublicIpv6AddressIsRead() throws Exception {
    internet.resolves("site.example", "2606:2800:21f:cb07:6820:80da:af6b:8b2c");
    internet.page(PAGE, TITLE);

    save(PAGE);

    awaitTitle("Страница");
  }

  /** A name that is public when checked and private a moment later. */
  @Test
  void theConnectionGoesToTheAddressThatWasChecked() throws Exception {
    internet.resolvesInTurn("site.example", "93.184.215.14", "127.0.0.1");
    internet.page(PAGE, TITLE);

    save(PAGE);
    awaitTitle("Страница");

    assertThat(internet.connections()).containsExactly("93.184.215.14:80");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://127.0.0.1/admin",
        "http://inside.example/admin",
        "//inside.example/admin",
        "file:///etc/passwd",
        "ftp://site.example/file",
        "http://site.example:8080/admin",
        "http://site.example:22/",
        "http://user@site.example/admin"
      })
  void aRedirectThereIsNotFollowed(String to) throws Exception {
    internet.resolves("inside.example", "192.168.0.10");
    internet.page("http://inside.example/admin", TITLE);
    internet.page("http://site.example/admin", TITLE);
    internet.redirects(PAGE, to);

    save(PAGE);
    previewsRead();

    assertThat(connections()).containsExactly("93.184.215.14:80");
    assertThat(field(film, "pageTitle")).isNull();
  }

  /** The same name again, public for the page and private for the redirect. */
  @Test
  void everyRedirectIsCheckedAnew() throws Exception {
    internet.resolvesInTurn("site.example", "93.184.215.14", "127.0.0.1");
    internet.redirects(PAGE, "/next");
    internet.page("http://site.example/next", TITLE);

    save(PAGE);
    previewsRead();

    assertThat(connections()).containsExactly("93.184.215.14:80");
  }

  @Test
  void aFewRedirectsAreFollowed() throws Exception {
    internet.redirects(PAGE, "/2");
    internet.redirects("http://site.example/2", "?3");
    internet.redirects("http://site.example/2?3", "https://secure.example/4");
    internet.page("https://secure.example/4", TITLE);

    save(PAGE);

    awaitTitle("Страница");
    assertThat(internet.connections()).last().isEqualTo("93.184.215.14:443");
  }

  @Test
  void aRedirectLoopEnds() throws Exception {
    internet.redirects(PAGE, "/again");
    internet.redirects("http://site.example/again", PAGE);

    save(PAGE);
    previewsRead();

    assertThat(connections()).hasSize(6);
    assertThat(field(film, "pageTitle")).isNull();
  }

  @Test
  void aCertificateOfAnotherSiteIsRefused() throws Exception {
    internet.page("https://impostor.example/page", TITLE);

    save("https://impostor.example/page");
    previewsRead();

    assertThat(internet.requests("https://impostor.example/page")).isZero();
    assertThat(field(film, "pageTitle")).isNull();
  }

  /** A byte now and then keeps every single read short; the whole of it is what is limited. */
  @Test
  void aPageThatDripsIsGivenUp() throws Exception {
    internet.handles(
        PAGE,
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "text/html");
          exchange.sendResponseHeaders(200, 0);
          drip(exchange.getResponseBody());
        });

    save(PAGE);
    previewsRead();

    assertThat(field(film, "pageTitle")).isNull();
  }

  private static void drip(OutputStream out) throws IOException {
    out.write(TITLE.getBytes(StandardCharsets.UTF_8));
    try {
      while (true) { // Until the reader goes away.
        out.write(' ');
        out.flush();
        Thread.sleep(50);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** The start of it is enough for the title. */
  @Test
  void anEndlessPageIsReadOnlyAtItsStart() throws Exception {
    internet.handles(
        PAGE,
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
          exchange.sendResponseHeaders(200, 0);
          OutputStream out = exchange.getResponseBody();
          out.write(TITLE.getBytes(StandardCharsets.UTF_8));
          byte[] more = "<p>more</p>".repeat(1000).getBytes(StandardCharsets.UTF_8);
          while (true) { // Until the reader goes away.
            out.write(more);
          }
        });

    save(PAGE);

    awaitTitle("Страница");
  }

  @Test
  void aFileThatIsNotAPageIsNotRead() throws Exception {
    internet.answers(PAGE, 200, "application/pdf", TITLE.getBytes(StandardCharsets.UTF_8));

    save(PAGE);
    previewsRead();

    assertThat(field(film, "pageTitle")).isNull();
  }

  @Test
  void aPictureAtAnAddressThatIsNotPublicIsNotFetched() throws Exception {
    internet.resolves("pictures.example", "10.0.0.7");
    internet.page(PAGE, WITH_PICTURE);
    internet.answers("http://pictures.example/a.jpg", 200, "image/jpeg", Photos.jpeg(100, 100));

    save(PAGE);

    awaitTitle("Страница");
    assertThat(internet.connections()).containsExactly("93.184.215.14:80");
    assertThat(field(film, "pictureId")).isNull();
  }

  @Test
  void aPictureRedirectedInsideIsNotFetched() throws Exception {
    internet.page(PAGE, WITH_PICTURE);
    internet.redirects("http://pictures.example/a.jpg", "http://[::1]/a.jpg");
    internet.answers("http://[::1]/a.jpg", 200, "image/jpeg", Photos.jpeg(100, 100));

    save(PAGE);

    awaitTitle("Страница");
    assertThat(internet.connections()).hasSize(2);
    assertThat(field(film, "pictureId")).isNull();
  }

  @Test
  void youTubesOembedIsNotReadFromInside() throws Exception {
    internet.resolves("www.youtube.com", "192.168.0.10");

    save("https://youtu.be/dune");
    previewsRead();

    assertThat(connections()).isEmpty();
  }

  @Test
  void aPictureThatIsNotOneIsLeftOut() throws Exception {
    internet.page(PAGE, WITH_PICTURE);
    internet.answers(
        "http://pictures.example/a.jpg", 200, "image/jpeg", TITLE.getBytes(StandardCharsets.UTF_8));

    save(PAGE);

    awaitTitle("Страница");
    assertThat(field(film, "pictureId")).isNull();
    assertThat(files.keys()).isEmpty();
  }

  /** A small file that would take a hundred megabytes and more once decoded. */
  @Test
  void aPictureOfTooManyPixelsIsLeftOut() throws Exception {
    internet.page(PAGE, WITH_PICTURE);
    internet.answers("http://pictures.example/a.jpg", 200, "image/jpeg", Photos.jpeg(5000, 4000));

    save(PAGE);

    awaitTitle("Страница");
    assertThat(field(film, "pictureId")).isNull();
  }

  /** A good picture, followed by so much more that reading it whole would fill the memory. */
  @Test
  void anEndlessPictureIsLeftOut() throws Exception {
    internet.page(PAGE, WITH_PICTURE);
    internet.handles(
        "http://pictures.example/a.jpg",
        exchange -> {
          exchange.sendResponseHeaders(200, 0);
          OutputStream out = exchange.getResponseBody();
          out.write(Photos.jpeg(100, 100));
          byte[] more = new byte[64 * 1024];
          while (true) { // Until the reader goes away.
            out.write(more);
          }
        });

    save(PAGE);

    awaitTitle("Страница");
    assertThat(field(film, "pictureId")).isNull();
  }
}
