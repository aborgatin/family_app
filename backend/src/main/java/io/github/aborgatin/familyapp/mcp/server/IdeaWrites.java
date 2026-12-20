package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.ideas.IdeaStatus;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Ideas write tools (spec #189 "MCP tools", ticket #197): {@code add_idea}, {@code
 * comment_idea} and {@code set_idea_status}. Each call is one {@code sync.Writes} push as the
 * Member, through the calling Assistant, so every push rule of {@code idea} and {@code
 * idea_comment} applies, and one row of the Assistant actions log, in one transaction under the
 * {@link SyncLock}. Each answers the Idea as {@code get_idea} does.
 */
@Component
class IdeaWrites {

  private final AssistantWrites writes;
  private final IdeaReads reads;
  private final AppUrls urls;

  IdeaWrites(AssistantWrites writes, IdeaReads reads, AppUrls urls) {
    this.writes = writes;
    this.reads = reads;
    this.urls = urls;
  }

  /** {@code add_idea(title, details?)}: a new Idea of the Member, «Новая». */
  @Transactional
  Map<String, Object> addIdea(ToolArguments arguments) {
    String title = arguments.requiredString("title");
    String details = arguments.optionalText("details");
    UUID memberId = writes.lockedMember();
    UUID id = UUID.randomUUID();
    Map<String, Object> fields = new HashMap<>();
    fields.put("authorId", memberId.toString());
    fields.put("title", title);
    fields.put("status", IdeaStatus.NEW.wire());
    if (details != null) {
      fields.put("details", details);
    }
    writes.push(memberId, List.of(Write.upsert("idea", id, fields)));
    Map<String, Object> idea = reads.idea(id);
    writes.log(
        memberId,
        "add_idea",
        Summaries.ideaAdded((String) idea.get("title")),
        Target.idea(id),
        urls.idea(id));
    return idea;
  }

  /**
   * {@code comment_idea(id, text, ask_author?)}: a comment in the Idea's Discussion, a Question to
   * the author with {@code ask_author}, which the author can't ask ({@code
   * idea.question_from_author}).
   */
  @Transactional
  Map<String, Object> commentIdea(ToolArguments arguments) {
    UUID id = arguments.requiredUuid("id");
    String text = arguments.requiredString("text");
    boolean asksAuthor = arguments.flag("ask_author", false);
    UUID memberId = writes.lockedMember();
    String title = (String) reads.idea(id).get("title");
    writes.push(
        memberId,
        List.of(
            Write.upsert(
                "idea_comment",
                UUID.randomUUID(),
                Map.of("ideaId", id.toString(), "text", text, "asksAuthor", asksAuthor))));
    writes.log(
        memberId,
        "comment_idea",
        Summaries.ideaCommented(title, asksAuthor),
        Target.idea(id),
        urls.idea(id));
    return reads.idea(id);
  }

  /**
   * {@code set_idea_status(id, status?, issue_url?, reason?)}: at least one of {@code status} and
   * {@code issue_url}; {@code reason} exactly with {@code declined}, written as the comment that
   * declines the Idea, as the app does. What the Idea already has writes and logs nothing.
   */
  @Transactional
  Map<String, Object> setIdeaStatus(ToolArguments arguments) {
    UUID id = arguments.requiredUuid("id");
    IdeaStatus status = arguments.choice("status", IdeaStatus.values()).orElse(null);
    String issueUrl = arguments.optionalText("issue_url");
    String reason = arguments.optionalText("reason");
    if (status == null && issueUrl == null) {
      throw ToolArguments.failed("status", FieldErrors.REQUIRED, Map.of());
    }
    if (status == IdeaStatus.DECLINED && reason == null) {
      throw ToolArguments.failed("reason", FieldErrors.REQUIRED, Map.of());
    }
    if (status != IdeaStatus.DECLINED && reason != null) {
      throw ToolArguments.failed("reason", FieldErrors.VALUE_INVALID, Map.of());
    }
    UUID memberId = writes.lockedMember();
    Map<String, Object> idea = reads.idea(id);
    boolean moves = status != null && !status.wire().equals(idea.get("status"));
    boolean links = issueUrl != null && !issueUrl.equals(idea.get("issueUrl"));
    Map<String, Object> fields = new LinkedHashMap<>();
    if (moves && status != IdeaStatus.DECLINED) {
      fields.put("status", status.wire());
    }
    if (links) {
      fields.put("issueUrl", issueUrl);
    }
    List<Write> toWrite = new ArrayList<>();
    if (!fields.isEmpty()) {
      toWrite.add(Write.upsert("idea", id, fields));
    }
    if (moves && status == IdeaStatus.DECLINED) {
      toWrite.add(
          Write.upsert(
              "idea_comment",
              UUID.randomUUID(),
              Map.of(
                  "ideaId",
                  id.toString(),
                  "text",
                  Objects.requireNonNull(reason),
                  "declines",
                  true)));
    }
    if (toWrite.isEmpty()) {
      return idea;
    }
    writes.push(memberId, toWrite);
    writes.log(
        memberId,
        "set_idea_status",
        Summaries.ideaStatusSet((String) idea.get("title"), moves ? status : null, links),
        Target.idea(id),
        urls.idea(id));
    return reads.idea(id);
  }
}
