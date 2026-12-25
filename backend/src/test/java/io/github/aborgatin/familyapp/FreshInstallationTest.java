package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** The reset between tests, while something the test before left running still reads. */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class FreshInstallationTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate transactions;

  @BeforeEach
  void oneMember() {
    FreshInstallation.reset(jdbc);
    FreshInstallation.addMember(jdbc, "anna@example.com", "password", "Анна", "FEMININE");
  }

  @Test
  void aDeadlockWithABackgroundReadDoesNotStopIt() throws Exception {
    CompletableFuture<Void> hasRead = new CompletableFuture<>();
    CompletableFuture<Void> background =
        CompletableFuture.runAsync(
            () ->
                transactions.executeWithoutResult(
                    status -> {
                      // The reset finds the deadlock first, so it is the one PostgreSQL stops.
                      jdbc.execute("SET LOCAL deadlock_timeout = '1min'");
                      count("link");
                      hasRead.complete(null);
                      awaitTheReset();
                      count("member");
                    }));
    hasRead.get(10, TimeUnit.SECONDS);

    FreshInstallation.removeMembersOnly(jdbc);

    background.get(10, TimeUnit.SECONDS);
    assertThat(count("member")).isZero();
  }

  private void awaitTheReset() {
    try {
      LockWaits.waitUntil(() -> LockWaits.transactionsWaitingOnALock(jdbc) > 0);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private int count(String table) {
    Integer rows = jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    return rows == null ? 0 : rows;
  }
}
