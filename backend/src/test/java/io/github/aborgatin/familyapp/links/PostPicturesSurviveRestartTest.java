package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.LinkOperations;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * No picture of a post stays behind when the app stops between an object and its row (spec #305,
 * ticket #310): neither one of a deleted Link nor one got for a page that wasn't kept yet. The
 * database and the store outlive the runs of the app.
 */
class PostPicturesSurviveRestartTest {

  static final JdbcConnectionDetails postgres = PostgresTestcontainer.newDatabase();
  static final InMemoryFileStore store = new InMemoryFileStore();
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
  static final String DELETED = ThreadsPage.address("olga.hike", 1);
  static final String BEING_READ = ThreadsPage.address("olga.hike", 5);
  static final String SLOW = "http://pictures.example/slow.jpg?e=1";

  static final CountDownLatch beingRead = new CountDownLatch(1);

  /** The sites; in the first run one picture never comes. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Sites {

    @Bean
    @Primary
    InMemoryFileStore store() {
      return store;
    }

    @Bean
    @Primary
    FakeInternet sites() throws IOException {
      FakeInternet internet = new FakeInternet();
      String quick = "http://pictures.example/quick.jpg?e=1";
      internet.answers(quick, 200, "image/jpeg", Photos.jpeg(30, 20));
      internet.answers(SLOW, 200, "image/jpeg", Photos.jpeg(40, 20));
      if (beingRead.getCount() > 0) {
        internet.handles(
            SLOW,
            exchange -> {
              beingRead.countDown();
              try {
                Thread.sleep(TimeUnit.MINUTES.toMillis(1));
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
            });
      }
      internet.page(
          DELETED, ThreadsPage.of("olga.hike", "Раз").shows(1, ThreadsPage.picture(quick)).html());
      internet.page(
          BEING_READ,
          ThreadsPage.at("olga.hike", 5, "Два")
              .shows(5, ThreadsPage.picture(quick), ThreadsPage.picture(SLOW))
              .html());
      return internet;
    }
  }

  /** The app was stopped for a day. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Later {

    @Bean
    Instant movedOn(TestClock clock) {
      clock.set(START.plusSeconds(86_400));
      return clock.instant();
    }
  }

  @Test
  void picturesNothingNamesGoAfterTheAppStartsAgain() throws Exception {
    HttpDevice anna = new HttpDevice();
    UUID folder = UUID.randomUUID();
    UUID deleted = UUID.randomUUID();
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
      push(anna, LinkOperations.link(deleted, folder, DELETED));
      LockWaits.waitUntil(() -> pictures(anna).size() == 1);
      store.failDeletes();
      push(anna, SyncRequests.delete("link", deleted));
      push(anna, LinkOperations.link(UUID.randomUUID(), folder, BEING_READ));
      assertThat(beingRead.await(10, TimeUnit.SECONDS)).isTrue();
      assertThat(store.keys()).hasSize(2);
    }
    Set<String> left = store.keys();
    store.allowDeletes();

    try (ConfigurableApplicationContext app = startApp(Later.class)) {
      anna.at(app);
      LockWaits.waitUntil(() -> pictures(anna).size() == 2);
      LockWaits.waitUntil(() -> store.keys().equals(pictures(anna)));
      assertThat(store.keys()).doesNotContainAnyElementsOf(left);
    }
  }

  /** The keys of the pictures the Kept pages name. */
  private static Set<String> pictures(HttpDevice device) {
    try {
      String body = device.send("GET", "/api/sync/pull?since=0", null).body();
      List<String> ids =
          JsonPath.read(body, "$.changes[?(@.table=='kept_page')]..media[*].pictureId");
      return ids.stream().map(id -> "post-pictures/" + id).collect(Collectors.toSet());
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
        Stream.concat(Stream.of(Sites.class, TestClock.Config.class), Arrays.stream(more))
            .toArray(Class<?>[]::new);
    return HttpDevice.startApp(postgres, List.of("--links.previews.enabled=true"), all);
  }
}
