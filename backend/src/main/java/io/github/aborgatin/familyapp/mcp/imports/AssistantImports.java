package io.github.aborgatin.familyapp.mcp.imports;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assistant imports (spec #167 "Medical write"; ticket #179): which records an Assistant added to
 * Medical cards, or which Recipes (spec #218, ticket #254), for a Member with one {@code importId},
 * and when, so that its undo (ticket #180) deletes exactly those. An import is keyed by the Member,
 * the Assistant and the {@code importId} ({@link ImportKey}).
 */
@Component
public class AssistantImports {

  /**
   * A record of an import: its table, its id, what the log counts it as, its Version as the import
   * left it (a higher one later means it was changed since, ticket #180), and, of a Recipe, what
   * the import created it as.
   */
  public record ImportedRecord(
      String table, UUID id, String kind, long version, @Nullable CreatedAs createdAs) {}

  /** The name and source a Recipe was created with, whatever a Member made of it since. */
  public record CreatedAs(String name, @Nullable String source) {}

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
      CreatedAs createdAs = record.createdAs();
      jdbc.update(
          """
          INSERT INTO assistant_import_record
            (record_id, member_id, assistant, import_id, record_table, kind, created_at, version,
             created_name, created_source)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
          """,
          record.id(),
          key.memberId(),
          key.assistant(),
          key.importId(),
          record.table(),
          record.kind(),
          now,
          record.version(),
          createdAs == null ? null : createdAs.name(),
          createdAs == null ? null : createdAs.source());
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

  /**
   * Takes the record's Version {@code to} as the import's own, when it was still as the import left
   * it at {@code from}: a write of the import itself changed it (a Recipe's cover, ticket #254). A
   * record changed since stays so.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void moveOn(ImportKey key, UUID id, long from, long to) {
    jdbc.update(
        """
        UPDATE assistant_import_record SET version = ?
        WHERE record_id = ? AND version = ?
          AND member_id = ? AND assistant = ? AND import_id = ?
        """,
        to,
        id,
        from,
        key.memberId(),
        key.assistant(),
        key.importId());
  }

  /** A record as the import keeps it: also when it was created. */
  public record StoredRecord(ImportedRecord record, Instant createdAt) {}

  /** The import's records, oldest first; none for an import that isn't there. */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<StoredRecord> records(ImportKey key) {
    return jdbc.query(
        """
        SELECT record_table, record_id, kind, version, created_at, created_name, created_source
        FROM assistant_import_record
        WHERE member_id = ? AND assistant = ? AND import_id = ?
        ORDER BY created_at, record_id
        """,
        (row, index) ->
            new StoredRecord(
                new ImportedRecord(
                    row.getString("record_table"),
                    row.getObject("record_id", UUID.class),
                    row.getString("kind"),
                    row.getLong("version"),
                    createdAs(row.getString("created_name"), row.getString("created_source"))),
                row.getTimestamp("created_at").toInstant()),
        key.memberId(),
        key.assistant(),
        key.importId());
  }

  @Nullable
  private static CreatedAs createdAs(@Nullable String name, @Nullable String source) {
    return name == null ? null : new CreatedAs(name, source);
  }

  /** Forgets these records of the import: they are deleted (its undo, ticket #180). */
  @Transactional(propagation = Propagation.MANDATORY)
  public void forget(ImportKey key, Collection<UUID> ids) {
    for (UUID id : ids) {
      jdbc.update(
          """
          DELETE FROM assistant_import_record
          WHERE record_id = ? AND member_id = ? AND assistant = ? AND import_id = ?
          """,
          id,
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
