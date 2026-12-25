package io.github.aborgatin.familyapp.links;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * How a downloader's jobs are taken and given up, videos ({@link VideoDownloads}) and pages ({@link
 * HomePages}, ticket #317) alike. A taking lapses {@link #LEASE} after the last word of it, and the
 * job can be taken again.
 */
final class Takings {

  static final Duration LEASE = Duration.ofMinutes(10);

  /** What one taking may last, whatever the downloader says. */
  static final Duration LONGEST = Duration.ofHours(3);

  /** At home a job is lost whenever the laptop is closed over it, so far more often. */
  static final int MAX_AT_HOME = 20;

  /**
   * How long a job waits for the home downloader, from when the server gave it up or the home one
   * last took it.
   */
  static final Duration WAIT_FOR_HOME = Duration.ofDays(7);

  /** How long a job waits after a taking that didn't reach the site, times its takings so far. */
  static final Duration TRY_AGAIN = Duration.ofMinutes(10);

  private Takings() {}

  /**
   * The downloader is still at the job of this table: its taking lapses later, up to {@link
   * #LONGEST}. {@code false}: it has lapsed, or there is none.
   */
  static boolean goesOn(JdbcTemplate jdbc, String table, UUID takeId, Instant now) {
    return jdbc.update(
            """
            UPDATE %s SET lapses_at = least(?, taken_at + ? * interval '1 second')
            WHERE take_id = ? AND lapses_at > ?
            """
                .formatted(table),
            Timestamp.from(now.plus(LEASE)),
            LONGEST.toSeconds(),
            takeId,
            Timestamp.from(now))
        == 1;
  }
}
