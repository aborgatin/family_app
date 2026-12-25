package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.MigrationSchema;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * What the Downloader said of Links to Threads, which it doesn't know, goes with the update that
 * has the app get their videos itself (ticket #314). Run against a database of the version before,
 * in a schema of its own.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class PostVideoMigrationTest {

  static final String SCHEMA = "post_video_migration";

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  MigrationSchema schema;
  UUID anna;
  UUID folder;

  @BeforeEach
  void theVersionBefore() {
    schema = new MigrationSchema(SCHEMA, dataSource, jdbc);
    schema.drop();
    schema.migrateTo("67");
    anna = schema.member("anna@example.com");
    folder = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".folder (id, name, owner_id, visibility, created_at)"
            + " VALUES (?, 'Кино', ?, 'SHARED', now())",
        folder,
        anna);
  }

  @AfterEach
  void dropSchema() {
    schema.drop();
  }

  /** A Link the Downloader failed at, or is still to be given. */
  private UUID link(String address, boolean ended) {
    UUID link = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".link (id, folder_id, creator_id, address, created_at, video_state)"
            + " VALUES (?, ?, ?, ?, now(), ?)",
        link,
        folder,
        anna,
        address,
        ended ? "FAILED" : null);
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".video_download (link_id, address, wanted_at, ended) VALUES (?, ?, now(), ?)",
        link,
        address,
        ended);
    return link;
  }

  private String state(UUID link) {
    return jdbc.queryForObject(
        "SELECT video_state FROM " + SCHEMA + ".link WHERE id = ?", String.class, link);
  }

  private int jobs(UUID link) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM " + SCHEMA + ".video_download WHERE link_id = ?",
        Integer.class,
        link);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://www.threads.com/@olga.hike/post/Dpost1",
        "http://threads.net/t/abc",
        "HTTPS://WWW.Threads.Net/share/abc?x=1",
        "https://threads.com",
        "https://threads.com:443/@olga.hike",
      })
  void nothingOfTheDownloaderIsLeftOfALinkToThreads(String address) {
    UUID failed = link(address, true);
    UUID waiting = link(address, false);

    schema.migrateTo("68");

    assertThat(state(failed)).isNull();
    assertThat(jobs(failed)).isZero();
    assertThat(jobs(waiting)).isZero();
  }

  @Test
  void otherLinksStayTheDownloaders() {
    UUID failed = link("https://youtu.be/film?from=https://threads.com/", true);
    UUID alike = link("https://threads.com.example/@olga.hike/post/1", false);

    schema.migrateTo("68");

    assertThat(state(failed)).isEqualTo("FAILED");
    assertThat(jobs(failed)).isEqualTo(1);
    assertThat(jobs(alike)).isEqualTo(1);
  }
}
