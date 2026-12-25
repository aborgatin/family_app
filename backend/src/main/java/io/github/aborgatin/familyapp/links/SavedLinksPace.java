package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.downloader.Downloader;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * How often a page of a Link saved before Kept pages ({@code pending_kept_page.saved_at}, ticket
 * #318) is begun: at most one a minute, every try counted, over a restart too ({@code
 * saved_links_pace}). The server and the home downloader each have their own, or the server's many
 * would leave the other no turn.
 */
@Component
class SavedLinksPace {

  /** Which job is next, of those due: any other before these, then that of the newest Link. */
  static final String ORDER = "saved_at DESC NULLS FIRST, due_at, link_id";

  private static final Duration PAUSE = Duration.ofMinutes(1);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  SavedLinksPace(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Whether one may be begun now. */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean allows(Downloader downloader) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT NOT EXISTS (SELECT 1 FROM saved_links_pace WHERE for_home = ? AND next_at > ?)",
            Boolean.class,
            downloader == Downloader.HOME,
            Timestamp.from(clock.instant())));
  }

  /** One is begun now. */
  @Transactional(propagation = Propagation.MANDATORY)
  void begun(Downloader downloader) {
    jdbc.update(
        """
        INSERT INTO saved_links_pace (for_home, next_at) VALUES (?, ?)
        ON CONFLICT (for_home) DO UPDATE SET next_at = EXCLUDED.next_at
        """,
        downloader == Downloader.HOME,
        Timestamp.from(clock.instant().plus(PAUSE)));
  }
}
