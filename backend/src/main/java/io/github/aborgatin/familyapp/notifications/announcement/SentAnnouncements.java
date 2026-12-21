package io.github.aborgatin.familyapp.notifications.announcement;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The catalog entries that have arrived, each with the time it arrived ({@code announcement_sent},
 * V19, its {@code sent_at}): recorded by the scheduler step, which sends it then, or keeps it
 * unsent on a fresh database's first step. A row is never deleted.
 */
@Repository
class SentAnnouncements {

  private final JdbcTemplate jdbc;

  SentAnnouncements(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Records the entry {@code id} as arrived at {@code arrivedAt}, in the caller's transaction;
   * {@code false} when it already had.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean recordIfNew(String id, Instant arrivedAt) {
    return jdbc.update(
            "INSERT INTO announcement_sent (id, sent_at) VALUES (?, ?) ON CONFLICT DO NOTHING",
            id,
            Timestamp.from(arrivedAt))
        == 1;
  }

  /** Every arrived entry's id with the time it arrived. */
  @Transactional(readOnly = true)
  Map<String, Instant> arrivals() {
    Map<String, Instant> arrivedAt = new HashMap<>();
    jdbc.query(
        "SELECT id, sent_at FROM announcement_sent",
        row -> {
          arrivedAt.put(row.getString("id"), row.getTimestamp("sent_at").toInstant());
        });
    return arrivedAt;
  }
}
