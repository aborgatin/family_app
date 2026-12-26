package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.MigrationSchema;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.autoconfigure.web.servlet.SpringBootMockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * An installation of an earlier release: its database is at that release's version, with Anna's
 * Shared Folder «Кино» and the Links a test writes, as that release left them. {@link #start}
 * updates it: the app of today runs on the same database, and can be started again.
 */
final class EarlierInstallation {

  /** When the app runs: later than every Link was saved. */
  static final Instant START = RestartedApp.START;

  final JdbcTemplate jdbc;
  final InMemoryFileStore files = new InMemoryFileStore();
  final UUID cinema;
  final UUID annaId;

  /** An empty database of each version, migrated once: its tests start from copies of it. */
  private static final Map<String, JdbcConnectionDetails> EMPTY = new ConcurrentHashMap<>();

  private final JdbcConnectionDetails postgres;
  private int saved;

  /** {@code databaseVersion}: of the last migration that release had. */
  EarlierInstallation(String databaseVersion) {
    postgres =
        PostgresTestcontainer.copyOf(
            EMPTY.computeIfAbsent(databaseVersion, EarlierInstallation::emptyDatabase));
    jdbc = new JdbcTemplate(dataSource(postgres));
    FreshInstallation.addMember(jdbc, "anna@example.com", "secret123", "Анна", "FEMININE");
    annaId = jdbc.queryForObject("SELECT id FROM member", UUID.class);
    cinema = folder("Кино", "SHARED");
  }

  private static JdbcConnectionDetails emptyDatabase(String version) {
    JdbcConnectionDetails empty = PostgresTestcontainer.newDatabase();
    DriverManagerDataSource database = dataSource(empty);
    new MigrationSchema("public", database, new JdbcTemplate(database)).migrateTo(version);
    return empty;
  }

  private static DriverManagerDataSource dataSource(JdbcConnectionDetails postgres) {
    return new DriverManagerDataSource(
        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
  }

  /** A Folder of Anna's; its id. */
  UUID folder(String name, String visibility) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO folder (id, name, visibility, owner_id, created_at) VALUES (?, ?, ?, ?, ?)
        """,
        id,
        name,
        visibility,
        annaId,
        Timestamp.from(START.minus(Duration.ofDays(30))));
    return id;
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

  /** The Folder Anna saved into last. */
  void lastFolder(UUID folder) {
    jdbc.update(
        "INSERT INTO last_folder (id, member_id, folder_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        annaId,
        folder);
  }

  void delete(UUID link) {
    jdbc.update("UPDATE link SET deleted = true WHERE id = ?", link);
  }

  /** The Link has a Kept video. */
  void video(UUID link) {
    jdbc.update(
        """
        UPDATE link SET video_id = gen_random_uuid(), video_size = 1, video_chunk_size = 1,
          video_type = 'video/mp4' WHERE id = ?
        """,
        link);
  }

  /** The Link has only a Kept video, no address. */
  void onlyVideo(UUID link) {
    video(link);
    jdbc.update("UPDATE link SET address = NULL WHERE id = ?", link);
  }

  /** A Link whose page is still to be read, after so many attempts, a minute before the start. */
  UUID waitingLink(String address, int attempts) {
    UUID id = link(address, null, null);
    jdbc.update(
        """
        INSERT INTO pending_link_preview (link_id, address, attempts, due_at) VALUES (?, ?, ?, ?)
        """,
        id,
        address,
        attempts,
        Timestamp.from(START.minus(Duration.ofMinutes(1))));
    return id;
  }

  /** A picture in the store, for a Link to name; what is in it doesn't matter. */
  UUID picture() {
    UUID id = UUID.randomUUID();
    files.put("link-pictures/" + id, new byte[] {1});
    return id;
  }

  /** From now on the database refuses every change of the Link, and counts them. */
  void refuseChanges(UUID link) {
    jdbc.execute("CREATE SEQUENCE refused_change");
    jdbc.execute(
        """
        CREATE FUNCTION refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
        BEGIN
          PERFORM nextval('refused_change');
          RAISE EXCEPTION 'refused';
        END $$
        """);
    jdbc.execute(
        """
        CREATE TRIGGER link_refuse_change BEFORE UPDATE ON link
        FOR EACH ROW WHEN (OLD.id = '%s') EXECUTE FUNCTION refuse_change()
        """
            .formatted(link));
  }

  /** How many changes were refused: a sequence keeps its count over a rollback. */
  long refusedChanges() {
    return jdbc.queryForObject(
        "SELECT CASE WHEN is_called THEN last_value ELSE 0 END FROM refused_change", Long.class);
  }

  /** The highest Version any row has: a device that has pulled everything knows it. */
  long version() {
    return jdbc.queryForObject("SELECT last_value FROM version_seq", Long.class);
  }

  /**
   * Starts the app {@code later} than {@link #START}, with these sites there to be read, and with
   * these {@code settings} besides the usual ones.
   */
  Running start(Duration later, Consumer<FakeInternet> sites, String... settings) throws Exception {
    Sites.prepare = sites;
    Sites.files = files;
    Sites.now = START.plus(later);
    ConfigurableApplicationContext app =
        HttpDevice.startApp(
            postgres,
            Stream.concat(
                    Stream.of(
                        "--links.previews.enabled=true",
                        "--links.previews.time-limit=3s",
                        "--links.downloader.server-key=" + TestDownloader.KEY),
                    Arrays.stream(settings))
                .toList(),
            TestClock.Config.class,
            PreviewTest.AddedLinks.class,
            InMemoryLargeFileStore.Config.class,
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
      return app.getBean(PreviewTest.AddedLinks.class).events;
    }

    /** The field of the Link as a device pulls it. */
    @Nullable
    Object field(UUID link, String name) {
      return PreviewTest.field(anna, link, name);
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
