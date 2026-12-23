package io.github.aborgatin.familyapp;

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

  /** Runs the app's migrations up to this version. */
  public void migrateTo(String version) {
    Flyway.configure()
        .dataSource(dataSource)
        .schemas(name)
        .locations("classpath:db/migration")
        .target(version)
        .load()
        .migrate();
  }
}
