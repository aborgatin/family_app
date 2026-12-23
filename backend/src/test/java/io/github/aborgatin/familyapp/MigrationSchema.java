package io.github.aborgatin.familyapp;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A schema of its own to test a migration in: {@link #migrateTo} the version before, write an
 * installation's rows, migrate on and read what the migration made. {@link #drop} it before and
 * after each test.
 */
public final class MigrationSchema {

  private final DataSource dataSource;
  private final JdbcTemplate jdbc;
  private final String name;

  public MigrationSchema(DataSource dataSource, JdbcTemplate jdbc, String name) {
    this.dataSource = dataSource;
    this.jdbc = jdbc;
    this.name = name;
  }

  public void drop() {
    jdbc.execute("DROP SCHEMA IF EXISTS " + name + " CASCADE");
  }

  /** Runs the migrations up to this version, it included. */
  public void migrateTo(String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .schemas(name)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }

  /** Adds a Member to the schema's Family and returns their id. */
  public UUID member(String email) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO "
            + name
            + ".member (id, family_id, email, password_hash, display_name, grammatical_gender)"
            + " VALUES (?, (SELECT id FROM "
            + name
            + ".family), ?, 'x', 'Имя', 'FEMININE')",
        id,
        email);
    return id;
  }
}
