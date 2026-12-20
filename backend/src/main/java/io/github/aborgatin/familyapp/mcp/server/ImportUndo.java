package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantImports;
import io.github.aborgatin.familyapp.mcp.actions.AssistantImports.StoredRecord;
import io.github.aborgatin.familyapp.mcp.actions.ImportKey;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.github.aborgatin.familyapp.medical.MedicalCards.RecordState;
import io.github.aborgatin.familyapp.medical.MedicalCards.RecordTable;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code undo_import(importId)} (spec #167 "Medical write"; ticket #180), the only delete in MCP:
 * deletes the records of the Member's import through the calling Assistant that are within {@link
 * #UNDOABLE_FOR} of their creation, through one quiet {@code sync.Writes} push (devices receive the
 * deletes; a deleted Document's file goes after the commit), and logs one row. It keeps, and names:
 * a record changed since the import left it (a higher Version), one past the 7 days, and one that
 * holds a record that stays (an Illness or Condition with an event from outside the import or kept,
 * a note carrying such a Document) or is on one (a Document on a note that stays).
 */
@Component
class ImportUndo {

  /** How long after its creation an imported record can be undone. */
  static final Duration UNDOABLE_FOR = Duration.ofDays(7);

  private static final String CHANGED = "changed";
  private static final String EXPIRED = "expired";
  private static final String HOLDS_OTHER_RECORDS = "holds_other_records";
  private static final String ON_KEPT_RECORD = "on_kept_record";

  private final Members members;
  private final MedicalCards cards;
  private final AssistantImports imports;
  private final AssistantWrites writes;
  private final SyncLock lock;
  private final AppUrls urls;
  private final Clock clock;

  ImportUndo(
      Members members,
      MedicalCards cards,
      AssistantImports imports,
      AssistantWrites writes,
      SyncLock lock,
      AppUrls urls,
      Clock clock) {
    this.members = members;
    this.cards = cards;
    this.imports = imports;
    this.writes = writes;
    this.lock = lock;
    this.urls = urls;
    this.clock = clock;
  }

  /**
   * Undoes the import: {@code medical.not_found} ({@code params.importId}) when the Member has no
   * import of that id through this Assistant, {@code medical.import_expired} (409) when every
   * record is older than 7 days. Answers {@code {importId, deleted, kept [{id, kind, reason,
   * url}]}}.
   */
  @Transactional
  Map<String, Object> undo(ToolArguments arguments) {
    String importId = arguments.importId("importId");
    if (importId == null) {
      throw ToolArguments.failed("importId", FieldErrors.REQUIRED, Map.of());
    }
    UUID memberId = members.current().id();
    lock.lock();
    ImportKey key = new ImportKey(memberId, CallingAssistant.current().code(), importId);
    List<StoredRecord> records = imports.records(key);
    if (records.isEmpty()) {
      throw new ApiException(
          HttpStatus.NOT_FOUND, "medical.not_found", Map.of("importId", importId));
    }
    Instant since = clock.instant().minus(UNDOABLE_FOR);
    if (records.stream().allMatch(stored -> stored.createdAt().isBefore(since))) {
      throw new ApiException(
          HttpStatus.CONFLICT, ToolErrors.IMPORT_EXPIRED, Map.of("importId", importId));
    }
    Map<UUID, RecordState> states =
        cards
            .records(memberId, records.stream().map(stored -> stored.record().id()).toList())
            .stream()
            .collect(Collectors.toMap(RecordState::id, Function.identity()));
    Map<UUID, String> kinds = new LinkedHashMap<>();
    Map<UUID, String> kept = new LinkedHashMap<>();
    Set<UUID> toDelete = new HashSet<>();
    List<UUID> gone = new ArrayList<>();
    for (StoredRecord stored : records) {
      UUID id = stored.record().id();
      kinds.put(id, stored.record().kind());
      RecordState state = states.get(id);
      if (state == null || state.deleted()) {
        gone.add(id); // deleted already, by the Member or with what held it
      } else if (state.version() != stored.record().version()) {
        kept.put(id, CHANGED);
      } else if (stored.createdAt().isBefore(since)) {
        kept.put(id, EXPIRED);
      } else {
        toDelete.add(id);
      }
    }
    keepWhatStays(toDelete, kept, states);
    List<Write> deletes = new ArrayList<>();
    for (RecordTable table :
        List.of(RecordTable.DOCUMENT, RecordTable.ILLNESS_EVENT, RecordTable.ILLNESS)) {
      records.stream()
          .map(StoredRecord::record)
          .filter(record -> record.table().equals(table.code()) && toDelete.contains(record.id()))
          .forEach(record -> deletes.add(Write.delete(table.code(), record.id())));
    }
    writes.pushQuietly(memberId, deletes);
    List<UUID> forgotten = new ArrayList<>(gone);
    forgotten.addAll(toDelete);
    imports.forget(key, forgotten);
    RecordState first = states.get(records.get(0).record().id());
    String url = urls.medicalCard(first == null ? null : first.childId());
    writes.log(
        memberId,
        "undo_import",
        Summaries.undone(toDelete.size(), kept.size()),
        AssistantWrites.Target.importUndo(importId),
        url);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("importId", importId);
    answer.put("deleted", toDelete.size());
    answer.put(
        "kept",
        kept.entrySet().stream()
            .map(
                entry -> {
                  Map<String, Object> record = new LinkedHashMap<>();
                  record.put("id", entry.getKey().toString());
                  record.put("kind", kinds.get(entry.getKey()));
                  record.put("reason", entry.getValue());
                  record.put("url", url(states.get(entry.getKey())));
                  return record;
                })
            .toList());
    answer.put("url", url);
    return answer;
  }

  /**
   * Takes out of {@code toDelete}, into {@code kept}, every record that holds one that stays, or is
   * a Document on an event that stays, until nothing more moves: a kept note keeps its Condition, a
   * kept Document its note and that note's Illness.
   */
  private static void keepWhatStays(
      Set<UUID> toDelete, Map<UUID, String> kept, Map<UUID, RecordState> states) {
    boolean moved = true;
    while (moved) {
      moved = false;
      for (UUID id : List.copyOf(toDelete)) {
        RecordState state = states.get(id);
        String reason = null;
        if (!toDelete.containsAll(state.holds())) {
          reason = HOLDS_OTHER_RECORDS;
        } else if (state.table() == RecordTable.DOCUMENT
            && state.on() != null
            && !toDelete.contains(state.on())) {
          reason = ON_KEPT_RECORD;
        }
        if (reason != null) {
          toDelete.remove(id);
          kept.put(id, reason);
          moved = true;
        }
      }
    }
  }

  @Nullable
  private String url(@Nullable RecordState state) {
    if (state == null) {
      return null;
    }
    return switch (state.table()) {
      case ILLNESS -> urls.illness(state.childId(), state.id());
      case ILLNESS_EVENT -> urls.illness(state.childId(), state.on());
      case DOCUMENT -> urls.document(state.childId(), state.id());
    };
  }
}
