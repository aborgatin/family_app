package io.github.aborgatin.familyapp.links;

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
 * «Моё» for the Members already there (spec #235, ticket #262): {@code V52__links.sql} on a
 * database of the release before, in a schema of its own.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class StartingFolderMigrationTest {

  static final String SCHEMA = "links_migration";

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
  void everyMemberAlreadyThereGetsAPrivateFolderOfTheirOwn() {
    schema.migrateTo("51");
    UUID anna = schema.member("anna@example.com");
    UUID boris = schema.member("boris@example.com");
    UUID gone = schema.member("gone@example.com");
    jdbc.update("UPDATE " + SCHEMA + ".member SET deleted = true WHERE id = ?", gone);

    schema.migrateTo("52");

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
}
