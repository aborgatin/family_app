package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.imports.AssistantImports;
import io.github.aborgatin.familyapp.mcp.imports.AssistantImports.ImportedRecord;
import io.github.aborgatin.familyapp.mcp.imports.AssistantImports.StoredRecord;
import io.github.aborgatin.familyapp.mcp.imports.ImportKey;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * What every write tool does with its writes (spec #167 "Tools" Write): one {@code sync.Writes}
 * push as the Member through the calling Assistant, then one row of the Assistant actions log, both
 * in the tool's transaction.
 */
@Component
class AssistantWrites {

  /**
   * What a log row points at: {@code list:<id>}, {@code item:<id>}, {@code child:<id>}, {@code
   * goal:<id>}, {@code habit:<id>}, {@code month:<YYYY-MM>}, {@code illness:<id>}, {@code
   * illness_event:<id>}, {@code document:<id>}, {@code idea:<id>}, {@code folder:<id>}, {@code
   * link:<id>}, {@code recipe:<id>}, {@code course:<id>}, {@code import_undo:<importId>}; an
   * Assistant import's row is {@code import:<importId>} ({@link #logImport}).
   */
  record Target(String kind, String id) {

    static Target list(UUID id) {
      return new Target("list", id.toString());
    }

    static Target item(UUID id) {
      return new Target("item", id.toString());
    }

    static Target child(UUID id) {
      return new Target("child", id.toString());
    }

    static Target goal(UUID id) {
      return new Target("goal", id.toString());
    }

    static Target habit(UUID id) {
      return new Target("habit", id.toString());
    }

    /** A month of the Member's Goals: its Area ratings and Monthly review. */
    static Target month(YearMonth month) {
      return new Target("month", month.toString());
    }

    /** An Illness or Condition on a Medical card. */
    static Target illness(UUID id) {
      return new Target("illness", id.toString());
    }

    static Target illnessEvent(UUID id) {
      return new Target("illness_event", id.toString());
    }

    /** A Document an Assistant uploaded outside an import (#180). */
    static Target document(UUID id) {
      return new Target("document", id.toString());
    }

    /** An Idea: added, commented on, its status or issue link set (#197). */
    static Target idea(UUID id) {
      return new Target("idea", id.toString());
    }

    /** A Folder: created, or Links added to it (#265). */
    static Target folder(UUID id) {
      return new Target("folder", id.toString());
    }

    /** A Link: changed or moved (#265). */
    static Target link(UUID id) {
      return new Target("link", id.toString());
    }

    /** A Recipe: created, changed, its cover uploaded (#254). */
    static Target recipe(UUID id) {
      return new Target("recipe", id.toString());
    }

    /** A Course: a Payment recorded, a Lesson changed or added (#340). */
    static Target course(UUID id) {
      return new Target("course", id.toString());
    }

    /** The undo of an Assistant import: a row of its own, apart from the import's. */
    static Target importUndo(String importId) {
      return new Target("import_undo", importId);
    }

    @Override
    public String toString() {
      return kind + ":" + id;
    }
  }

  private final Members members;
  private final SyncLock lock;
  private final Writes writes;
  private final AssistantActions actions;
  private final AssistantImports imports;

  AssistantWrites(
      Members members,
      SyncLock lock,
      Writes writes,
      AssistantActions actions,
      AssistantImports imports) {
    this.members = members;
    this.lock = lock;
    this.writes = writes;
    this.actions = actions;
    this.imports = imports;
  }

  /**
   * How every write tool starts, after checking its arguments: takes the sync lock (so its reads
   * and its push see no other write in between) and gives the current Member's id. Needs the tool's
   * transaction.
   */
  UUID lockedMember() {
    UUID memberId = members.current().id();
    lock.lock();
    return memberId;
  }

  /** Pushes the writes as the Member, via the calling Assistant; each one's outcome in order. */
  List<Outcome> push(UUID memberId, List<Write> toWrite) {
    return writes.push(memberId, CallingAssistant.current().name(), toWrite);
  }

  /**
   * {@link #push}, but the writes send no Notifications: an Assistant import (spec #167 "Medical
   * write").
   */
  List<Outcome> pushQuietly(UUID memberId, List<Write> toWrite) {
    return writes.pushQuietly(memberId, CallingAssistant.current().name(), toWrite);
  }

  /**
   * Records the records as part of the calling Assistant's import, and logs the import as one row
   * with the summary {@code summarize} makes of all its records' counts by kind.
   */
  void logImport(
      UUID memberId,
      String importId,
      List<ImportedRecord> records,
      String tool,
      Function<Map<String, Integer>, String> summarize,
      String url) {
    logImport(
        new ImportKey(memberId, CallingAssistant.current().code(), importId),
        records,
        tool,
        summarize,
        url);
  }

  /**
   * {@link #logImport(UUID, String, List, String, Function, String)} for an import named in full:
   * outside an {@code /mcp} call (an upload URL's PUT, which has no calling Assistant).
   */
  void logImport(
      ImportKey key,
      List<ImportedRecord> records,
      String tool,
      Function<Map<String, Integer>, String> summarize,
      String url) {
    imports.record(key, records);
    actions.logImport(key, tool, summarize.apply(imports.counts(key)), url);
  }

  /**
   * The Versions of records of the calling Assistant's import that a write of the same import just
   * changed (a Document put on its Note event): no change since the import, for its undo.
   */
  void importedAgain(UUID memberId, String importId, List<ImportedRecord> records) {
    imports.rerecord(new ImportKey(memberId, CallingAssistant.current().code(), importId), records);
  }

  /** The records of the calling Assistant's import that are Recipes, oldest first. */
  List<ImportedRecord> importedRecipes(UUID memberId, String importId) {
    return imports
        .records(new ImportKey(memberId, CallingAssistant.current().code(), importId))
        .stream()
        .map(StoredRecord::record)
        .filter(record -> record.table().equals(RecipeWrites.TABLE))
        .toList();
  }

  /** What the import did to a record it made, no change since it for its undo. */
  void importMovedOn(ImportKey key, UUID id, long versionBefore, long version) {
    imports.moveOn(key, id, versionBefore, version);
  }

  /** Logs what the tool changed: its Russian summary, what it points at and the app screen. */
  void log(UUID memberId, String tool, String summary, Target target, String url) {
    log(memberId, CallingAssistant.current().code(), tool, summary, target, url);
  }

  /**
   * {@link #log(UUID, String, String, Target, String)} by an Assistant's code, outside an {@code
   * /mcp} call.
   */
  void log(
      UUID memberId, String assistant, String tool, String summary, Target target, String url) {
    actions.log(memberId, assistant, tool, summary, target.toString(), url);
  }
}
