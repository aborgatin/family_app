package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.LinkOperations;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Links' pictures and Recipes' covers are made by the same code, but don't wait for each other
 * (ticket #263): a stranger's picture must not keep a Member's upload waiting.
 */
class PreviewsAndCoversTest extends PreviewTest {

  static final byte[] SLOW_PICTURE = "a slow picture".getBytes(StandardCharsets.US_ASCII);

  final CountDownLatch decoding = new CountDownLatch(1);
  final CountDownLatch decoded = new CountDownLatch(1);
  final SlowFormat slowFormat = new SlowFormat();

  @BeforeEach
  void aFormatThatTakesItsTime() {
    IIORegistry.getDefaultInstance().registerServiceProvider(slowFormat);
  }

  @AfterEach
  void noMoreOfIt() {
    decoded.countDown();
    IIORegistry.getDefaultInstance().deregisterServiceProvider(slowFormat);
  }

  @Test
  void aCoverIsUploadedWhileALinksPictureIsStillDecoded() throws Exception {
    internet.page(
        "http://site.example/page",
        "<title>Страница</title><meta property=\"og:image\" content=\"/slow.png\">");
    internet.answers("http://site.example/slow.png", 200, "image/png", SLOW_PICTURE);
    UUID borsch = UUID.randomUUID();
    pushApplied(anna, SyncRequests.upsert("recipe", borsch, "{\"name\":\"Борщ\"}"));
    save("http://site.example/page");
    assertThat(decoding.await(10, TimeUnit.SECONDS)).isTrue();

    int status = CompletableFuture.supplyAsync(() -> uploadCover(borsch)).get(10, TimeUnit.SECONDS);

    assertThat(status).isEqualTo(201);
    assertThat(field(film, "pageTitle")).isNull();
    decoded.countDown();
    awaitTitle("Страница");
  }

  /** Spec #305, ticket #310. */
  @Test
  void aCoverAndAPreviewsPictureAreMadeWhileAPostsPictureIsStillDecoded() throws Exception {
    String slow = "http://pictures.example/slow.jpg?n=1";
    String post = ThreadsPage.address("olga.hike", 1);
    internet.answers(slow, 200, "image/jpeg", SLOW_PICTURE);
    internet.page(
        post, ThreadsPage.of("olga.hike", "Раз").shows(1, ThreadsPage.picture(slow)).html());
    internet.page(
        "http://site.example/page",
        "<title>Страница</title><meta property=\"og:image\" content=\"/small.jpg\">");
    internet.answers("http://site.example/small.jpg", 200, "image/jpeg", Photos.jpeg(100, 100));
    UUID borsch = UUID.randomUUID();
    pushApplied(anna, SyncRequests.upsert("recipe", borsch, "{\"name\":\"Борщ\"}"));
    pushApplied(anna, LinkOperations.link(UUID.randomUUID(), cinema, post));
    assertThat(decoding.await(10, TimeUnit.SECONDS)).isTrue();

    save("http://site.example/page");
    int status = CompletableFuture.supplyAsync(() -> uploadCover(borsch)).get(10, TimeUnit.SECONDS);

    assertThat(status).isEqualTo(201);
    awaitTitle("Страница");
    assertThat(field(film, "pictureId")).isNotNull();
    assertThat(SyncRequests.changes(anna, "kept_page")).isEmpty();
  }

  int uploadCover(UUID recipe) {
    try {
      return anna.postMultipart(
              "/api/recipes/" + recipe + "/cover",
              Map.of(),
              new MockMultipartFile("file", "a.jpg", "image/jpeg", Photos.jpeg(100, 100)))
          .andReturn()
          .getResponse()
          .getStatus();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** Reads {@link #SLOW_PICTURE} only, as a PNG of one pixel, once {@link #decoded} says so. */
  final class SlowFormat extends ImageReaderSpi {

    SlowFormat() {
      super(
          "test",
          "1",
          new String[] {"png"},
          null,
          null,
          SlowReader.class.getName(),
          new Class<?>[] {ImageInputStream.class},
          null,
          false,
          null,
          null,
          null,
          null,
          false,
          null,
          null,
          null,
          null);
    }

    @Override
    public boolean canDecodeInput(Object source) throws IOException {
      ImageInputStream in = (ImageInputStream) source;
      byte[] start = new byte[SLOW_PICTURE.length];
      in.mark();
      int read = in.read(start);
      in.reset();
      return read == start.length && Arrays.equals(start, SLOW_PICTURE);
    }

    @Override
    public ImageReader createReaderInstance(Object extension) {
      return new SlowReader(this);
    }

    @Override
    public String getDescription(Locale locale) {
      return "A slow picture";
    }
  }

  private final class SlowReader extends ImageReader {

    SlowReader(SlowFormat format) {
      super(format);
    }

    @Override
    public int getNumImages(boolean allowSearch) {
      return 1;
    }

    @Override
    public int getWidth(int index) {
      return 1;
    }

    @Override
    public int getHeight(int index) {
      return 1;
    }

    @Override
    public Iterator<ImageTypeSpecifier> getImageTypes(int index) {
      throw new UnsupportedOperationException();
    }

    @Override
    public IIOMetadata getStreamMetadata() {
      throw new UnsupportedOperationException();
    }

    @Override
    public IIOMetadata getImageMetadata(int index) {
      throw new UnsupportedOperationException();
    }

    @Override
    public BufferedImage read(int index, ImageReadParam param) throws IOException {
      decoding.countDown();
      try {
        if (!decoded.await(30, TimeUnit.SECONDS)) {
          throw new IOException("never let go");
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    }
  }
}
