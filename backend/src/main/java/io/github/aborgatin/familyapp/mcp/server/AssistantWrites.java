package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.actions.AssistantImports;
import io.github.aborgatin.familyapp.mcp.actions.AssistantImports.ImportedRecord;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.sync.Outcome;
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
   * illness_event:<id>}; an Assistant import's row is {@code import:<importId>} ({@link
   * #logImport}).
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

    @Override
    public String toString() {
      return kind + ":" + id;
    }
  }

  private final Writes writes;
  private final AssistantActions actions;
  private final AssistantImports imports;

  AssistantWrites(Writes writes, AssistantActions actions, AssistantImports imports) {
    this.writes = writes;
    this.actions = actions;
    this.imports = imports;
  }

  /** Pushes the writes as the Member, via the calling Assistant; each one's outcome in order. */
  List<Outcome> push(UUID memberId, List<Write> toWrite) {
    return writes.push(memberId, CallingAssistant.current().name(), toWrite);
  }

  /**
   * {@link #push}, but the writes send no Notifications: an Assistant import, or a dose dated more
   * than a day back (spec #167 "Medical write").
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
    String assistant = CallingAssistant.current().code();
    imports.record(memberId, assistant, importId, records);
    actions.logImport(
        memberId,
        assistant,
        importId,
        tool,
        summarize.apply(imports.counts(memberId, assistant, importId)),
        url);
  }

  /** Logs what the tool changed: its Russian summary, what it points at and the app screen. */
  void log(UUID memberId, String tool, String summary, Target target, String url) {
    actions.log(memberId, CallingAssistant.current().code(), tool, summary, target.toString(), url);
  }
}
