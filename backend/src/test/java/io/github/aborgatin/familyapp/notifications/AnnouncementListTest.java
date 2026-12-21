package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.notifications.AnnouncementsTest.announce;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Announcement list's read API (spec #219 "Read API", ticket #220): {@code GET
 * /api/announcements} answers the catalog entries that have arrived, in catalog order, with the
 * time each arrived. The catalog is {@link AnnouncementsTest.Catalog}; entries arrive by running
 * the scheduler step as the schedule would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({
  PostgresTestcontainer.class,
  TestClock.Config.class,
  FakePushGateway.Config.class,
  AnnouncementsTest.Catalog.class
})
class AnnouncementListTest {

  static final Instant FIRST_RELEASE = Instant.parse("2025-12-21T09:00:00Z");
  static final Instant SECOND_RELEASE = Instant.parse("2026-03-08T17:30:00Z");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;
  @Autowired FakePushGateway gateway;

  Browser anna;

  @BeforeEach
  void annaIsRegistered() throws Exception {
    FreshInstallation.reset(jdbc);
    AnnouncementsTest.Catalog.ENTRIES.clear();
    gateway.reset();
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @Test
  void arrivedEntriesComeInCatalogOrderWithTheTimeTheyArrived() throws Exception {
    Announcement avatars = announce("Аватары", "Выберите аватар.", "/settings");
    Announcement lists = announce("Списки", "Разложены по видам.", null);
    stepAt(FIRST_RELEASE);
    Announcement ideas = announce("Идеи", "Предлагайте идеи.", "/ideas");
    stepAt(SECOND_RELEASE);

    anna.get("/api/announcements")
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    [
                      {"id":"%s","title":"Аватары","body":"Выберите аватар.","url":"/settings",
                       "arrivedAt":"2025-12-21T09:00:00Z"},
                      {"id":"%s","title":"Списки","body":"Разложены по видам.",
                       "arrivedAt":"2025-12-21T09:00:00Z"},
                      {"id":"%s","title":"Идеи","body":"Предлагайте идеи.","url":"/ideas",
                       "arrivedAt":"2026-03-08T17:30:00Z"}
                    ]"""
                        .formatted(avatars.id(), lists.id(), ideas.id()),
                    JsonCompareMode.STRICT));
  }

  @Test
  void entriesNoLongerInTheCatalogAndEntriesNotYetArrivedAreLeftOut() throws Exception {
    Announcement removed = announce("Убрано", "Из каталога.", "/");
    Announcement kept = announce("Осталось", "В каталоге.", "/");
    stepAt(FIRST_RELEASE);
    AnnouncementsTest.Catalog.ENTRIES.remove(removed);
    announce("Ещё не обработано", "Следующий шаг.", "/");

    anna.get("/api/announcements")
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    [{"id":"%s","title":"Осталось","body":"В каталоге.","url":"/",
                      "arrivedAt":"2025-12-21T09:00:00Z"}]"""
                        .formatted(kept.id()),
                    JsonCompareMode.STRICT));
  }

  @Test
  void aRequestWithoutLoginIsRefused() throws Exception {
    announce("Новое", "Только для своих.", "/");
    stepAt(FIRST_RELEASE);
    Browser stranger = new Browser(mvc);
    stranger.openApp();

    stranger.get("/api/announcements").andExpect(status().isUnauthorized());
  }

  void stepAt(Instant at) {
    clock.set(at);
    step.run();
  }
}
