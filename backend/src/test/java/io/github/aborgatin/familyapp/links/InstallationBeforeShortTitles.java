package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.MigrationSchema;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.autoconfigure.web.servlet.SpringBootMockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * An installation of the release before short titles (ticket #283): its database is at {@code V59},
 * with Anna's Shared Folder «Кино» and the Links a test writes, as that release left them. {@link
 * #start} updates it: the app of today runs on the same database, and can be started again.
 */
final class InstallationBeforeShortTitles {

  static final String LAST_VERSION = "59";

  /** When the app runs: later than every Link was saved. */
  static final Instant START = Instant.parse("2026-12-22T10:00:00Z");

  final JdbcTemplate jdbc;
  final InMemoryFileStore files = new InMemoryFileStore();
  final UUID cinema = UUID.randomUUID();
  final UUID annaId;

  private final JdbcConnectionDetails postgres = PostgresTestcontainer.newDatabase();
  private int saved;

  InstallationBeforeShortTitles() {
    DriverManagerDataSource database =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(database);
    new MigrationSchema("public", database, jdbc).migrateTo(LAST_VERSION);
    FreshInstallation.addMember(jdbc, "anna@example.com", "secret123", "Анна", "FEMININE");
    annaId = jdbc.queryForObject("SELECT id FROM member", UUID.class);
    jdbc.update(
        """
        INSERT INTO folder (id, name, visibility, owner_id, created_at)
        VALUES (?, 'Кино', 'SHARED', ?, ?)
        """,
        cinema,
        annaId,
        Timestamp.from(START.minus(Duration.ofDays(30))));
  }

  /** A Link whose page was read, each saved a minute after the one before; its id. */
  UUID link(String address, @Nullable String pageTitle, @Nullable UUID pictureId) {
    UUID id = UUID.randomUUID();
    Instant createdAt = START.minus(Duration.ofDays(20)).plus(Duration.ofMinutes(saved++));
    jdbc.update(
        """
        INSERT INTO link (id, folder_id, creator_id, address, page_title, picture_id, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        id,
        cinema,
        annaId,
        address,
        pageTitle,
        pictureId,
        Timestamp.from(createdAt));
    return id;
  }

  /** A picture in the store, for a Link to name; what is in it doesn't matter. */
  UUID picture() {
    UUID id = UUID.randomUUID();
    files.put("link-pictures/" + id, new byte[] {1});
    return id;
  }

  /** The highest Version any row has: a device that has pulled everything knows it. */
  long version() {
    return jdbc.queryForObject("SELECT last_value FROM version_seq", Long.class);
  }

  /** Starts the app {@code later} than {@link #START}, with these sites there to be read. */
  Running start(Duration later, Consumer<FakeInternet> sites) throws Exception {
    Sites.prepare = sites;
    Sites.files = files;
    Sites.now = START.plus(later);
    ConfigurableApplicationContext app =
        HttpDevice.startApp(
            postgres,
            List.of(
                "--links.previews.enabled=true",
                "--links.previews.time-limit=3s",
                "--links.downloader.server-key=" + TestDownloader.KEY),
            TestClock.Config.class,
            Sites.class);
    DefaultMockMvcBuilder builder = MockMvcBuilders.webAppContextSetup((WebApplicationContext) app);
    new SpringBootMockMvcBuilderCustomizer((WebApplicationContext) app).customize(builder);
    MockMvc mvc = builder.build();
    return new Running(app, mvc, SyncRequests.loginAnna(mvc));
  }

  /** The app while it runs, with Anna's device. */
  record Running(ConfigurableApplicationContext app, MockMvc mvc, Browser anna)
      implements AutoCloseable {

    FakeInternet internet() {
      return app.getBean(FakeInternet.class);
    }

    TestClock clock() {
      return app.getBean(TestClock.class);
    }

    List<LinkAdded> added() {
      return app.getBean(Sites.class).added;
    }

    /** The field of the Link as a device pulls it. */
    @Nullable
    Object field(UUID link, String name) {
      try {
        return SyncRequests.fields(anna, "link", link).get(name);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }

    @Override
    public void close() {
      app.close();
    }
  }

  /** What is there before the app starts to read pages. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Sites {

    static volatile Consumer<FakeInternet> prepare;
    static volatile InMemoryFileStore files;
    static volatile Instant now;

    final List<LinkAdded> added = new CopyOnWriteArrayList<>();

    @EventListener
    void on(LinkAdded event) {
      added.add(event);
    }

    @Bean
    @Primary
    FakeInternet sites(TestClock clock) throws IOException {
      clock.set(now);
      FakeInternet internet = new FakeInternet();
      prepare.accept(internet);
      return internet;
    }

    @Bean
    @Primary
    InMemoryFileStore outlivingFiles() {
      return files;
    }
  }
}
