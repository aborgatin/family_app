package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.LinkOperations;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A post's video the app was stopped at is got after the next start (spec #305, ticket #314). The
 * database and the store outlive the runs of the app.
 */
class PostVideoSurvivesRestartTest {

  static final JdbcConnectionDetails postgres = PostgresTestcontainer.newDatabase();
  static final InMemoryLargeFileStore store = new InMemoryLargeFileStore();
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
  static final String POST = ThreadsPage.address("olga.hike", 1);
  static final String COVER = "http://pictures.example/a.jpg?e=1";
  static final String FILE = "http://video.example/first.mp4?e=1";

  static final CountDownLatch beingGot = new CountDownLatch(1);

  /** The sites; in the first run the video never comes. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Sites {

    @Bean
    @Primary
    InMemoryLargeFileStore store() {
      return store;
    }

    @Bean
    @Primary
    FakeInternet sites() throws IOException {
      FakeInternet internet = new FakeInternet();
      internet.answers(COVER, 200, "image/jpeg", Photos.jpeg(30, 20));
      internet.answers(FILE, 200, "video/mp4", VideoFiles.H264);
      if (beingGot.getCount() > 0) {
        internet.neverAnswers(FILE, beingGot);
      }
      internet.page(
          POST,
          ThreadsPage.of("olga.hike", "Раз").shows(1, ThreadsPage.video(COVER, FILE)).html());
      return internet;
    }
  }

  /** The app was stopped for a while. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Later {

    @Bean
    Instant movedOn(TestClock clock) {
      clock.set(START.plusSeconds(600));
      return clock.instant();
    }
  }

  @Test
  void aVideoTheAppWasStoppedAtIsGotAfterItStartsAgain() throws Exception {
    HttpDevice anna = new HttpDevice();
    UUID folder = UUID.randomUUID();
    try (ConfigurableApplicationContext app = startApp()) {
      app.getBean(TestClock.class).set(START);
      anna.at(app).send("GET", "/api/auth/session", null);
      anna.send(
          "POST",
          "/api/auth/bootstrap",
          """
          {"email":"anna@example.com","password":"secret123","displayName":"Анна",
           "grammaticalGender":"FEMININE"}
          """);
      anna.pushApplied(LinkOperations.folder(folder, "Кино", "PRIVATE"));
      anna.pushApplied(LinkOperations.link(UUID.randomUUID(), folder, POST));
      assertThat(beingGot.await(10, TimeUnit.SECONDS)).isTrue();
    }
    assertThat(store.keys()).isEmpty();

    try (ConfigurableApplicationContext app = startApp(Later.class)) {
      anna.at(app);
      LockWaits.waitUntil(() -> videoIds(anna).size() == 1);
      assertThat(store.keys()).containsExactly("links/" + videoIds(anna).get(0));
    }
  }

  private static List<String> videoIds(HttpDevice device) {
    try {
      String body = device.send("GET", "/api/sync/pull?since=0", null).body();
      List<String> ids = JsonPath.read(body, "$.changes[?(@.table=='link')].fields.videoId");
      return ids.stream().filter(Objects::nonNull).toList();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static ConfigurableApplicationContext startApp(Class<?>... more) {
    Class<?>[] all =
        Stream.concat(
                Stream.of(Sites.class, InMemoryFileStore.Config.class, TestClock.Config.class),
                Arrays.stream(more))
            .toArray(Class<?>[]::new);
    return HttpDevice.startApp(postgres, List.of("--links.previews.enabled=true"), all);
  }
}
