package io.github.aborgatin.familyapp;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A database schema of a test's own for testing what a migration does to a running installation: a
 * migration has no seam but the database. {@link #drop} it before and after each test, migrate it
 * up to the version before, write an installation's rows, then migrate on.
 */
public record MigrationSchema(String name, DataSource dataSource, JdbcTemplate jdbc) {

  public void drop() {
    jdbc.execute("DROP SCHEMA IF EXISTS " + name + " CASCADE");
  }

  /** Runs the app's migrations up to this version, it included. */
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
