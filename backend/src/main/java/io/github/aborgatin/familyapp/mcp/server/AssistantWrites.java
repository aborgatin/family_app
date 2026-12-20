package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.actions.AssistantActions;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What every write tool does with its writes (spec #167 "Tools" Write): one {@code sync.Writes}
 * push as the Member through the calling Assistant, then one row of the Assistant actions log, both
 * in the tool's transaction.
 */
@Component
class AssistantWrites {

  /** What a log row points at: {@code list:<id>}, {@code item:<id>}, {@code child:<id>}. */
  record Target(String kind, UUID id) {

    static Target list(UUID id) {
      return new Target("list", id);
    }

    static Target item(UUID id) {
      return new Target("item", id);
    }

    static Target child(UUID id) {
      return new Target("child", id);
    }

    @Override
    public String toString() {
      return kind + ":" + id;
    }
  }

  private final Writes writes;
  private final AssistantActions actions;

  AssistantWrites(Writes writes, AssistantActions actions) {
    this.writes = writes;
    this.actions = actions;
  }

  /** Pushes the writes as the Member, via the calling Assistant; each one's outcome in order. */
  List<Outcome> push(UUID memberId, List<Write> toWrite) {
    return writes.push(memberId, CallingAssistant.current().name(), toWrite);
  }

  /** Logs what the tool changed: its Russian summary, what it points at and the app screen. */
  void log(UUID memberId, String tool, String summary, Target target, String url) {
    actions.log(memberId, CallingAssistant.current().code(), tool, summary, target.toString(), url);
  }
}
