package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.LinkOperations;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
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
 * Which pages are still to be read is in the database (ticket #263), so a Link saved just before
 * the app stops gets its preview once it runs again, and its Kept page (spec #305). The database
 * outlives the runs of the app.
 */
class PreviewsSurviveRestartTest {

  static final JdbcConnectionDetails postgres = PostgresTestcontainer.newDatabase();
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
  static final String WAITING = "http://site.example/waiting";
  static final String BEING_READ = "http://site.example/being-read";

  static final String THREAD_WAITING = ThreadsPage.address("olga.hike", 1);
  static final String THREAD_BEING_READ = ThreadsPage.address("olga.hike", 5);

  static final CountDownLatch beingRead = new CountDownLatch(1);
  static final CountDownLatch threadBeingRead = new CountDownLatch(1);

  /** The sites, there before the app starts to read them; at first one never answers. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Sites {

    @Bean
    @Primary
    FakeInternet sites() throws IOException {
      FakeInternet internet = new FakeInternet();
      internet.page(WAITING, "<title>Ждала</title>");
      internet.page(THREAD_WAITING, ThreadsPage.of("olga.hike", "Ждал").html());
      if (beingRead.getCount() > 0) {
        neverAnswers(internet, BEING_READ, beingRead);
        neverAnswers(internet, THREAD_BEING_READ, threadBeingRead);
      } else {
        internet.page(THREAD_BEING_READ, ThreadsPage.at("olga.hike", 5, "Читался").html());
        internet.page(BEING_READ, "<title>Читалась</title>");
      }
      return internet;
    }
  }

  private static void neverAnswers(FakeInternet internet, String address, CountDownLatch asked) {
    internet.handles(
        address,
        exchange -> {
          asked.countDown();
          try {
            Thread.sleep(TimeUnit.MINUTES.toMillis(1));
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
  }

  /** The app was stopped for some minutes. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Later {

    @Bean
    Instant movedOn(TestClock clock) {
      clock.set(START.plusSeconds(300));
      return clock.instant();
    }
  }

  @Test
  void linksStillWaitingWhenTheAppStopsGetTheirPreviewAndKeptPageAfterItStartsAgain()
      throws Exception {
    HttpDevice anna = new HttpDevice();
    UUID folder = UUID.randomUUID();
    UUID read = UUID.randomUUID();
    UUID waiting = UUID.randomUUID();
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
      push(anna, LinkOperations.folder(folder, "Кино", "PRIVATE"));
      push(anna, LinkOperations.link(read, folder, BEING_READ));
      assertThat(beingRead.await(10, TimeUnit.SECONDS)).isTrue();
      push(anna, LinkOperations.link(waiting, folder, WAITING));
      push(anna, LinkOperations.link(UUID.randomUUID(), folder, THREAD_BEING_READ));
      assertThat(threadBeingRead.await(10, TimeUnit.SECONDS)).isTrue();
      push(anna, LinkOperations.link(UUID.randomUUID(), folder, THREAD_WAITING));
    }

    try (ConfigurableApplicationContext app = startApp(Later.class)) {
      anna.at(app);
      LockWaits.waitUntil(() -> pageTitles(anna).containsAll(List.of("Ждала", "Читалась")));
      LockWaits.waitUntil(() -> keptTexts(anna).equals(List.of("Ждал", "Читался")));
    }
  }

  private static List<String> pageTitles(HttpDevice device) {
    return pulled(device, "$.changes[?(@.table=='link')].fields.pageTitle");
  }

  private static List<String> keptTexts(HttpDevice device) {
    return pulled(device, "$.changes[?(@.table=='kept_page')].fields.parts[0].text");
  }

  private static List<String> pulled(HttpDevice device, String path) {
    try {
      String body = device.send("GET", "/api/sync/pull?since=0", null).body();
      List<String> texts = JsonPath.read(body, path);
      return texts.stream().map(String::valueOf).sorted().toList();
    } catch (IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void push(HttpDevice device, String operation) throws Exception {
    assertThat(device.send("POST", "/api/sync/push", "{\"operations\":[" + operation + "]}").body())
        .contains("\"applied\"");
  }

  private static ConfigurableApplicationContext startApp(Class<?>... more) {
    Class<?>[] all =
        Stream.concat(
                Stream.of(Sites.class, TestClock.Config.class, InMemoryFileStore.Config.class),
                Arrays.stream(more))
            .toArray(Class<?>[]::new);
    return HttpDevice.startApp(postgres, List.of("--links.previews.enabled=true"), all);
  }
}
