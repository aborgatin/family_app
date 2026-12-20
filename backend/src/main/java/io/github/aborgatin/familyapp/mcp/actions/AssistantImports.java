package io.github.aborgatin.familyapp.mcp.actions;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assistant imports (spec #167 "Medical write"; ticket #179): which records an Assistant added to
 * Medical cards for a Member with one {@code importId}, and when, so that its undo (ticket #180)
 * deletes exactly those. An import is keyed by the Member, the Assistant and the {@code importId}
 * ({@link ImportKey}).
 */
@Component
public class AssistantImports {

  /**
   * A record of an import: its table, its id, what the log counts it as, and its Version as the
   * import left it (a higher one later means it was changed since, ticket #180).
   */
  public record ImportedRecord(String table, UUID id, String kind, long version) {}

  private final JdbcTemplate jdbc;
  private final Clock clock;

  AssistantImports(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * Records that the records were created now as part of the import. Needs the transaction of the
   * tool's push, so a record is recorded exactly when it is there.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(ImportKey key, List<ImportedRecord> records) {
    Timestamp now = Timestamp.from(clock.instant());
    for (ImportedRecord record : records) {
      jdbc.update(
          """
          INSERT INTO assistant_import_record
            (record_id, member_id, assistant, import_id, record_table, kind, created_at, version)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?)
          """,
          record.id(),
          key.memberId(),
          key.assistant(),
          key.importId(),
          record.table(),
          record.kind(),
          now,
          record.version());
    }
  }

  /**
   * Takes the records' Versions as the import's own: a later write of the import changed them
   * (ticket #180). Records of another import, or of none, are left as they are.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void rerecord(ImportKey key, List<ImportedRecord> records) {
    for (ImportedRecord record : records) {
      jdbc.update(
          """
          UPDATE assistant_import_record SET version = ?
          WHERE record_id = ? AND member_id = ? AND assistant = ? AND import_id = ?
          """,
          record.version(),
          record.id(),
          key.memberId(),
          key.assistant(),
          key.importId());
    }
  }

  /** How many records of each kind the import holds, in the order the kinds first came. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Map<String, Integer> counts(ImportKey key) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    jdbc.query(
        """
        SELECT kind, count(*) AS records FROM assistant_import_record
        WHERE member_id = ? AND assistant = ? AND import_id = ?
        GROUP BY kind ORDER BY min(created_at), kind
        """,
        row -> {
          counts.put(row.getString("kind"), row.getInt("records"));
        },
        key.memberId(),
        key.assistant(),
        key.importId());
    return counts;
  }
}
