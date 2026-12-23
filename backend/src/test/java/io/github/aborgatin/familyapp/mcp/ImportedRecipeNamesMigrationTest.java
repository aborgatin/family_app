package io.github.aborgatin.familyapp.mcp;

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
 * Recipes imported before V51 get the name and source they have then, deleted ones too, so running
 * their import again makes no duplicates (spec #218).
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class ImportedRecipeNamesMigrationTest {

  static final String SCHEMA = "imported_recipe_names_migration";

  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void anInstallationFromBefore() {
    dropSchema();
    schema().migrateTo("50");
    insert(
        "member (id, family_id, email, password_hash, display_name, grammatical_gender)",
        "gen_random_uuid(), (SELECT id FROM "
            + SCHEMA
            + ".family), 'anna@example.com', 'x', 'Анна', 'FEMININE'");
  }

  @AfterEach
  void dropSchema() {
    schema().drop();
  }

  @Test
  void anImportedRecipeGetsItsNameAndSourceAndAMedicalRecordNone() {
    imported("recipe", recipe("Борщ", "Тетрадь", false));
    imported("recipe", recipe("Плов", null, true));
    imported("illness", UUID.randomUUID());

    schema().migrateTo("51");

    assertThat(
            jdbc.queryForList(
                "SELECT record_table, created_name, created_source FROM "
                    + SCHEMA
                    + ".assistant_import_record"))
        .extracting(
            row -> row.get("record_table"),
            row -> row.get("created_name"),
            row -> row.get("created_source"))
        .containsExactlyInAnyOrder(
            tuple("recipe", "Борщ", "Тетрадь"),
            tuple("recipe", "Плов", null),
            tuple("illness", null, null));
  }

  private MigrationSchema schema() {
    return new MigrationSchema(SCHEMA, dataSource, jdbc);
  }

  private void insert(String table, String values, Object... arguments) {
    jdbc.update("INSERT INTO " + SCHEMA + "." + table + " VALUES (" + values + ")", arguments);
  }

  private UUID recipe(String name, String source, boolean deleted) {
    UUID id = UUID.randomUUID();
    insert(
        "recipe (id, name, source, created_at, deleted)",
        "?, ?, ?, now(), ?",
        id,
        name,
        source,
        deleted);
    return id;
  }

  private void imported(String table, UUID id) {
    insert(
        "assistant_import_record (record_id, member_id, assistant, import_id, record_table, kind,"
            + " created_at, version)",
        "?, (SELECT id FROM " + SCHEMA + ".member), 'claude', 'chat', ?, ?, now(), 1",
        id,
        table,
        table);
  }
}
