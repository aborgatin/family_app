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
 * ticket #310): neither one of a deleted Link, nor one of a Kept page replaced since, nor one got
 * for a page that wasn't kept yet. The database and the store outlive the runs of the app.
 */
class PostPicturesSurviveRestartTest {

  static final JdbcConnectionDetails postgres = PostgresTestcontainer.newDatabase();
  static final InMemoryFileStore store = new InMemoryFileStore();
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");
  static final String DELETED = ThreadsPage.address("olga.hike", 1);
  static final String BEING_READ = ThreadsPage.address("olga.hike", 5);
  static final String QUICK = "http://pictures.example/quick.jpg?e=1";
  static final String SLOW = "http://pictures.example/slow.jpg?e=1";

  /** The first post of a thread, whose page isn't got at first, and the second, which is saved. */
  static final String FIRST = ThreadsPage.address("petr.primer", 1);

  static final String REPLACED = ThreadsPage.address("petr.primer", 2);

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
      internet.answers(QUICK, 200, "image/jpeg", Photos.jpeg(30, 20));
      internet.answers(SLOW, 200, "image/jpeg", Photos.jpeg(40, 20));
      if (beingRead.getCount() > 0) {
        internet.neverAnswers(SLOW, beingRead);
      }
      internet.page(
          DELETED, ThreadsPage.of("olga.hike", "Раз").shows(1, ThreadsPage.picture(QUICK)).html());
      internet.page(
          BEING_READ,
          ThreadsPage.at("olga.hike", 5, "Два")
              .shows(5, ThreadsPage.picture(QUICK), ThreadsPage.picture(SLOW))
              .html());
      internet.answers(FIRST, 503, "text/html", new byte[0]);
      internet.page(REPLACED, thread(2).more().html());
      return internet;
    }
  }

  /** The page of this post of a thread of two, each with a picture. */
  private static ThreadsPage thread(int number) {
    return ThreadsPage.within("petr.primer", number, "Раз", "Два")
        .shows(1, ThreadsPage.picture(QUICK))
        .shows(2, ThreadsPage.picture(QUICK));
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
    Set<String> replacing;
    Set<String> left;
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
      anna.pushApplied(LinkOperations.link(deleted, folder, DELETED));
      anna.pushApplied(LinkOperations.link(UUID.randomUUID(), folder, REPLACED));
      LockWaits.waitUntil(() -> pictures(anna).size() == 3);
      store.failDeletes();
      anna.pushApplied(SyncRequests.delete("link", deleted));
      Set<String> replaced = pictures(anna);
      app.getBean(FakeInternet.class).page(FIRST, thread(1).html());
      // Late enough for the thread's second try, which comes before the new Link's first.
      app.getBean(TestClock.class).set(START.plusSeconds(90));
      anna.pushApplied(LinkOperations.link(UUID.randomUUID(), folder, BEING_READ));
      assertThat(beingRead.await(10, TimeUnit.SECONDS)).isTrue();
      replacing = pictures(anna);
      assertThat(replacing).hasSize(2).doesNotContainAnyElementsOf(replaced);
      left = store.keys();
      assertThat(left).hasSize(6).containsAll(replacing).containsAll(replaced);
    }
    store.allowDeletes();

    try (ConfigurableApplicationContext app = startApp(Later.class)) {
      anna.at(app);
      LockWaits.waitUntil(() -> pictures(anna).size() == 4);
      LockWaits.waitUntil(() -> store.keys().equals(pictures(anna)));
      assertThat(store.keys()).filteredOn(left::contains).hasSameElementsAs(replacing);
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

  private static ConfigurableApplicationContext startApp(Class<?>... more) {
    Class<?>[] all =
        Stream.concat(Stream.of(Sites.class, TestClock.Config.class), Arrays.stream(more))
            .toArray(Class<?>[]::new);
    return HttpDevice.startApp(postgres, List.of("--links.previews.enabled=true"), all);
  }
}
