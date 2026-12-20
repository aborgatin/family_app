package io.github.aborgatin.familyapp.mcp.actions;

import io.github.aborgatin.familyapp.mcp.imports.ImportKey;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Assistant actions log (spec #167 "Assistant actions log"): what each Assistant changed for a
 * Member, written by a write tool in the transaction of its push, read by Settings, kept {@link
 * #KEPT}.
 */
@Component
public class AssistantActions {

  /** How long a row is kept: older ones go at the daily prune. */
  public static final Duration KEPT = Duration.ofDays(180);

  /** Rows per page of {@code GET /api/assistants/actions}. */
  static final int PAGE = 50;

  /** One logged action, newest first in a page. */
  record Action(UUID id, String assistant, Instant at, String tool, String summary, String url) {}

  private final JdbcTemplate jdbc;
  private final Clock clock;

  AssistantActions(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * Logs an action of the Member through the Assistant (its code), now: {@code target} names what
   * it changed ({@code list:<id>}…), {@code url} is the app screen that shows it. Needs the
   * transaction of the tool's push, so the row is there exactly when the write is.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void log(
      UUID memberId, String assistant, String tool, String summary, String target, String url) {
    jdbc.update(
        """
        INSERT INTO assistant_action (id, member_id, assistant, at, tool, summary, target, url)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        memberId,
        assistant,
        Timestamp.from(clock.instant()),
        tool,
        summary,
        target,
        url);
  }

  /**
   * Logs an Assistant import's latest write (ticket #179): an import is one row, {@code target}
   * {@code import:<importId>}, so the import's first write inserts it and each later one replaces
   * its summary, tool, url and time («Импорт: 1 наблюдение, 23 заметки»). Needs the transaction of
   * the tool's push, like {@link #log}; the push's lock keeps two writes of one import apart.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void logImport(ImportKey key, String tool, String summary, String url) {
    String target = "import:" + key.importId();
    Timestamp now = Timestamp.from(clock.instant());
    int updated =
        jdbc.update(
            """
            UPDATE assistant_action SET at = ?, tool = ?, summary = ?, url = ?
            WHERE member_id = ? AND assistant = ? AND target = ?
            """,
            now,
            tool,
            summary,
            url,
            key.memberId(),
            key.assistant(),
            target);
    if (updated == 0) {
      log(key.memberId(), key.assistant(), tool, summary, target, url);
    }
  }

  /** The Member's own rows, newest first, {@link #PAGE} from page {@code page} (from 0). */
  @Transactional(readOnly = true)
  List<Action> page(UUID memberId, int page) {
    return jdbc.query(
        """
        SELECT id, assistant, at, tool, summary, url FROM assistant_action
        WHERE member_id = ?
        ORDER BY at DESC, id
        LIMIT ? OFFSET ?
        """,
        (row, i) ->
            new Action(
                row.getObject("id", UUID.class),
                row.getString("assistant"),
                row.getTimestamp("at").toInstant(),
                row.getString("tool"),
                row.getString("summary"),
                row.getString("url")),
        memberId,
        PAGE + 1,
        (long) page * PAGE);
  }

  /** Whether the Member's log has a row (Settings shows «Действия ассистентов» then). */
  @Transactional(readOnly = true)
  public boolean hasRows(UUID memberId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM assistant_action WHERE member_id = ?)",
            Boolean.class,
            memberId));
  }

  /** Deletes the rows older than {@link #KEPT} by the app's clock; the daily job calls it. */
  @Transactional
  public int prune() {
    return jdbc.update(
        "DELETE FROM assistant_action WHERE at < ?", Timestamp.from(clock.instant().minus(KEPT)));
  }
}
