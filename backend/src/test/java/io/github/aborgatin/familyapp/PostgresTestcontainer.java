package io.github.aborgatin.familyapp;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * PostgreSQL 18 in a container, the same major version as production (spec #5, Testing). Import it
 * into any {@code @SpringBootTest}. The whole test run shares one server, and each test context has
 * a database of its own on it, so contexts kept in Spring's cache never see each other's rows.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainer {

  private static final AtomicInteger databases = new AtomicInteger();

  @Bean
  JdbcConnectionDetails database() {
    return newDatabase();
  }

  /** In place of production's encoder, whose cost {@link QuickPasswords} spares the tests. */
  @Bean
  @Primary
  PasswordEncoder quickPasswords() {
    return QuickPasswords.ENCODER;
  }

  /** A new, empty database on the run's server, for a test that starts the app itself. */
  public static JdbcConnectionDetails newDatabase() {
    return create("");
  }

  /**
   * A new database that starts as this one of {@link #newDatabase} is, which nobody may be
   * connected to: far quicker than to prepare one more in the same way.
   */
  public static JdbcConnectionDetails copyOf(JdbcConnectionDetails prepared) {
    return create(" TEMPLATE " + ((Database) prepared).name());
  }

  private static JdbcConnectionDetails create(String like) {
    PostgreSQLContainer<?> server = Server.STARTED;
    String name = "test_" + databases.incrementAndGet();
    execute("CREATE DATABASE " + name + like);
    return new Database(
        name,
        "jdbc:postgresql://%s:%d/%s".formatted(server.getHost(), server.getFirstMappedPort(), name),
        server.getUsername(),
        server.getPassword());
  }

  private static void execute(String sql) {
    PostgreSQLContainer<?> server = Server.STARTED;
    try (Connection admin =
            DriverManager.getConnection(
                server.getJdbcUrl(), server.getUsername(), server.getPassword());
        Statement statement = admin.createStatement()) {
      statement.execute(sql);
    } catch (SQLException e) {
      throw new IllegalStateException("Failed on the test server: " + sql, e);
    }
  }

  /**
   * Spring closes it with its context, after the pool: a context that leaves the cache takes its
   * database along, so the server's files (memory, in Docker's page cache) don't add up over a run.
   */
  private record Database(String name, String getJdbcUrl, String getUsername, String getPassword)
      implements JdbcConnectionDetails, AutoCloseable {
    @Override
    public void close() {
      execute("DROP DATABASE " + name + " WITH (FORCE)");
    }
  }

  /** Started on first use; Testcontainers removes it when the test JVM ends. */
  private static final class Server {
    static final PostgreSQLContainer<?> STARTED = start();

    private static PostgreSQLContainer<?> start() {
      PostgreSQLContainer<?> server =
          new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));
      // Each cached context has a connection pool of up to 10: together more than the default 100
      // once a test starts a second app. The write-ahead log would grow to 1 GB, most of it in
      // memory as page cache. fsync=off is Testcontainers' own default.
      server.setCommand(
          "postgres", "-c", "fsync=off", "-c", "max_connections=200", "-c", "max_wal_size=96MB");
      server.start();
      return server;
    }
  }
}
