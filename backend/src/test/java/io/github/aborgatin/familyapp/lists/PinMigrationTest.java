package io.github.aborgatin.familyapp.lists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.aborgatin.familyapp.MigrationSchema;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.util.UUID;
import javax.sql.DataSource;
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

  MigrationSchema schema;

  @BeforeEach
  void freshSchema() {
    schema = new MigrationSchema(SCHEMA, dataSource, jdbc);
    schema.drop();
  }

  @AfterEach
  void dropSchema() {
    schema.drop();
  }

  @Test
  void everyMemberStartsWithEverySharedShoppingListWithNoChildPinned() {
    schema.migrateTo("42");
    UUID anna = schema.member("anna@example.com");
    UUID boris = schema.member("boris@example.com");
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

    schema.migrateTo("43");

    assertThat(jdbc.queryForList("SELECT member_id, list_id, deleted FROM " + SCHEMA + ".pin"))
        .extracting(
            row -> row.get("member_id"), row -> row.get("list_id"), row -> row.get("deleted"))
        .containsExactlyInAnyOrder(
            tuple(anna, supermarket, false),
            tuple(anna, pharmacy, false),
            tuple(boris, supermarket, false),
            tuple(boris, pharmacy, false));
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
