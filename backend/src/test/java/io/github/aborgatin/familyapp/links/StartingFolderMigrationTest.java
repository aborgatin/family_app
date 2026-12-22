package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * «Моё» for the Members already there (spec #235, ticket #262): {@code V45__links.sql} on a
 * database of the release before, in a schema of its own.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class StartingFolderMigrationTest {

  static final String SCHEMA = "links_migration";

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  @AfterEach
  void dropSchema() {
    jdbc.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
  }

  @Test
  void everyMemberAlreadyThereGetsAPrivateFolderOfTheirOwn() {
    migrateTo("44");
    UUID anna = member("anna@example.com", false);
    UUID boris = member("boris@example.com", false);
    member("gone@example.com", true);

    migrateTo("45");

    assertThat(
            jdbc.queryForList(
                "SELECT owner_id, name, visibility, starting, deleted FROM " + SCHEMA + ".folder"))
        .extracting(
            row -> row.get("owner_id"),
            row -> row.get("name"),
            row -> row.get("visibility"),
            row -> row.get("starting"),
            row -> row.get("deleted"))
        .containsExactlyInAnyOrder(
            tuple(anna, "Моё", "PRIVATE", true, false),
            tuple(boris, "Моё", "PRIVATE", true, false));
  }

  private void migrateTo(String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .schemas(SCHEMA)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  private UUID member(String email, boolean deleted) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".member (id, family_id, email, password_hash, display_name, grammatical_gender,"
            + " deleted) VALUES (?, (SELECT id FROM "
            + SCHEMA
            + ".family), ?, 'x', 'Имя', 'FEMININE', ?)",
        id,
        email,
        deleted);
    return id;
  }
}
