package io.github.aborgatin.familyapp.lists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.aborgatin.familyapp.MigrationSchema;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import java.util.List;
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
 * The Item history of a running installation gets each name's last Category (ticket #255), and its
 * names that differ only in ё/е become one. Tested as {@code PinMigrationTest}: in a schema of its
 * own, migrated up to the version before, filled, then migrated on.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class ItemHistoryCategoryMigrationTest {

  static final String SCHEMA = "item_history_category_migration";

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  UUID anna;
  UUID groceries;
  UUID food;

  @BeforeEach
  void anInstallationFromBefore() {
    dropSchema();
    migrateTo("45");
    anna = UUID.randomUUID();
    insert(
        "member (id, family_id, email, password_hash, display_name, grammatical_gender)",
        "?, (SELECT id FROM " + SCHEMA + ".family), 'anna@example.com', 'x', 'Анна', 'FEMININE'",
        anna);
    groceries = list("Супермаркет", "SHARED");
    food = category(groceries, "Еда", false);
  }

  @AfterEach
  void dropSchema() {
    schema().drop();
  }

  @Test
  void aNameGetsTheCategoryOfItsNewestItemDeletedOnesIncluded() {
    UUID old = category(groceries, "Старое", true);
    history("молоко", "Молоко", 1, false);
    history("хлеб", "Хлеб", 1, false);
    history("соль", "Соль", 1, false);
    item("Молоко", null, 1, false);
    item(" МОЛОКО", food, 2, true);
    item("Хлеб", food, 1, false);
    item("Хлеб", null, 2, false);
    item("Соль", old, 1, false);

    migrateTo("47");

    assertThat(jdbc.queryForList("SELECT name, category_id FROM " + SCHEMA + ".item_history"))
        .extracting(row -> row.get("name"), row -> row.get("category_id"))
        .containsExactlyInAnyOrder(tuple("Молоко", food), tuple("Хлеб", null), tuple("Соль", null));
  }

  @Test
  void namesThatDifferOnlyInYoBecomeOneWithTheLatestSpelling() {
    history("мед", "Мед", 1, false);
    history("мёд", "Мёд", 2, false);
    history("свёкла", "Свёкла", 1, false);
    history("ёжевика и лён", "Ёжевика и лён", 1, true);
    history("ёжевика и лен", "Ёжевика и лен", 2, true);
    item("Мёд", food, 1, false);

    migrateTo("47");

    assertThat(
            jdbc.queryForList(
                "SELECT name, normalized_name, category_id FROM "
                    + SCHEMA
                    + ".item_history WHERE NOT deleted"))
        .extracting(
            row -> row.get("name"),
            row -> row.get("normalized_name"),
            row -> row.get("category_id"))
        .containsExactlyInAnyOrder(tuple("Мёд", "мед", food), tuple("Свёкла", "свекла", null));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM "
                    + SCHEMA
                    + ".item_history WHERE deleted AND normalized_name = 'ежевика и лен'",
                Integer.class))
        .isEqualTo(1);
  }

  /** A device pulls what is newer than its Version. */
  @Test
  void aDeviceFromBeforeGetsTheMergedRowAndATombstoneForTheOtherPrivateListsToo() {
    UUID secret = list("Подарки", "PRIVATE");
    UUID jewels = category(secret, "Украшения", false);
    for (UUID listId : List.of(groceries, secret)) {
      history(listId, "мед", "Мед", 1, false);
      history(listId, "мёд", "Мёд", 2, false);
    }
    item(secret, "мед", jewels, 1, true);
    // Rows written from here took the public schema's sequence; an installation has only its own.
    jdbc.queryForObject(
        "SELECT setval('%1$s.version_seq', (SELECT max(version) FROM %1$s.item))".formatted(SCHEMA),
        Long.class);
    Long pulledUpTo =
        jdbc.queryForObject("SELECT max(version) FROM " + SCHEMA + ".item_history", Long.class);

    migrateTo("47");

    assertThat(
            jdbc.queryForList(
                "SELECT list_id, name, category_id, deleted FROM "
                    + SCHEMA
                    + ".item_history WHERE version > ?",
                pulledUpTo))
        .extracting(
            row -> row.get("list_id"),
            row -> row.get("name"),
            row -> row.get("category_id"),
            row -> row.get("deleted"))
        .containsExactlyInAnyOrder(
            tuple(groceries, "Мёд", null, false),
            tuple(groceries, "Мёд", null, true),
            tuple(secret, "Мёд", jewels, false),
            tuple(secret, "Мёд", null, true));
  }

  /** A name a Member removed under one spelling and still has under the other stays. */
  @Test
  void aNameRemovedInOneSpellingOnlyIsKept() {
    history("мед", "Мед", 2, true);
    history("мёд", "Мёд", 1, false);

    migrateTo("47");

    assertThat(
            jdbc.queryForList(
                "SELECT name FROM " + SCHEMA + ".item_history WHERE NOT deleted", String.class))
        .containsExactly("Мёд");
  }

  private void migrateTo(String version) {
    schema().migrateTo(version);
  }

  private MigrationSchema schema() {
    return new MigrationSchema(SCHEMA, dataSource, jdbc);
  }

  private void insert(String table, String values, Object... arguments) {
    jdbc.update("INSERT INTO " + SCHEMA + "." + table + " VALUES (" + values + ")", arguments);
  }

  /** Anna's Shopping list. */
  private UUID list(String name, String visibility) {
    UUID id = UUID.randomUUID();
    insert(
        "list (id, name, kind, visibility, owner_id, created_at)",
        "?, ?, 'SHOPPING', ?, ?, now()",
        id,
        name,
        visibility,
        anna);
    return id;
  }

  private UUID category(UUID listId, String name, boolean deleted) {
    UUID id = UUID.randomUUID();
    insert(
        "category (id, list_id, name, position, deleted)",
        "?, ?, ?, 1, ?",
        id,
        listId,
        name,
        deleted);
    return id;
  }

  /** A row of Супермаркет's history, last used at this second. */
  private void history(String normalizedName, String name, int usedAt, boolean deleted) {
    history(groceries, normalizedName, name, usedAt, deleted);
  }

  private void history(
      UUID listId, String normalizedName, String name, int usedAt, boolean deleted) {
    insert(
        "item_history (id, list_id, normalized_name, name, last_used_at, deleted)",
        "gen_random_uuid(), ?, ?, ?, to_timestamp(?), ?",
        listId,
        normalizedName,
        name,
        usedAt,
        deleted);
  }

  /** An Item of Супермаркет created at this second. */
  private void item(String text, UUID categoryId, int createdAt, boolean deleted) {
    item(groceries, text, categoryId, createdAt, deleted);
  }

  private void item(UUID listId, String text, UUID categoryId, int createdAt, boolean deleted) {
    insert(
        "item (id, list_id, text, category_id, creator_id, created_at, done, deleted)",
        "gen_random_uuid(), ?, ?, ?, (SELECT id FROM "
            + SCHEMA
            + ".member), to_timestamp(?),"
            + " FALSE, ?",
        listId,
        text,
        categoryId,
        createdAt,
        deleted);
  }
}
