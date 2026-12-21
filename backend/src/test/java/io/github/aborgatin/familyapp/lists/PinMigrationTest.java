package io.github.aborgatin.familyapp.lists;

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
 * The starting Pins of a running installation (spec #13 "Starting Pins", ticket #214): the
 * migration that creates {@code pin} pins every Shared, non-deleted shopping list with no Child for
 * every Member. A migration has no seam but the database, so this test runs the migrations into a
 * schema of its own up to the one before, writes an installation's rows there, runs the rest, and
 * reads the Pins it made.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class PinMigrationTest {

  static final String SCHEMA = "pin_migration";

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  @AfterEach
  void dropSchema() {
    jdbc.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
  }

  @Test
  void everyMemberStartsWithEverySharedShoppingListWithNoChildPinned() {
    migrateTo("42");
    UUID anna = member("anna@example.com");
    UUID boris = member("boris@example.com");
    UUID masha = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".child (id, family_id, name, color) VALUES (?, (SELECT id FROM "
            + SCHEMA
            + ".family), 'Маша', 'coral')",
        masha);
    UUID supermarket = list("Супермаркет", "SHOPPING", "SHARED", anna, null, false);
    UUID pharmacy = list("Аптека", "SHOPPING", "SHARED", boris, null, false);
    list("Моё", "SHOPPING", "PRIVATE", anna, null, false);
    list("Старое", "SHOPPING", "SHARED", anna, null, true);
    list("Дом", "TODO", "SHARED", anna, null, false);
    list("Подарки", "WISH", "SHARED", anna, null, false);
    list("Школа", "SHOPPING", "SHARED", anna, masha, false);

    migrateTo("43");

    assertThat(jdbc.queryForList("SELECT member_id, list_id, deleted FROM " + SCHEMA + ".pin"))
        .extracting(
            row -> row.get("member_id"), row -> row.get("list_id"), row -> row.get("deleted"))
        .containsExactlyInAnyOrder(
            tuple(anna, supermarket, false),
            tuple(anna, pharmacy, false),
            tuple(boris, supermarket, false),
            tuple(boris, pharmacy, false));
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

  private UUID member(String email) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".member (id, family_id, email, password_hash, display_name, grammatical_gender)"
            + " VALUES (?, (SELECT id FROM "
            + SCHEMA
            + ".family), ?, 'x', 'Имя', 'FEMININE')",
        id,
        email);
    return id;
  }

  private UUID list(
      String name, String kind, String visibility, UUID owner, UUID childId, boolean deleted) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + SCHEMA
            + ".list (id, name, kind, visibility, owner_id, child_id, created_at, deleted)"
            + " VALUES (?, ?, ?, ?, ?, ?, now(), ?)",
        id,
        name,
        kind,
        visibility,
        owner,
        childId,
        deleted);
    return id;
  }
}
