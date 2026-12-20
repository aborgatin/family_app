package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.ideas.IdeaStatus;
import io.github.aborgatin.familyapp.ideas.Ideas;
import io.github.aborgatin.familyapp.ideas.Ideas.CommentView;
import io.github.aborgatin.familyapp.ideas.Ideas.IdeaView;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The Ideas read tools (spec #189 "MCP tools", ticket #197): {@code list_ideas} and {@code
 * get_idea}, on {@code ideas.Ideas}, every Idea as every Member sees it. Statuses are their wire
 * names ({@code in_progress}), moments the installation's local {@code YYYY-MM-DDTHH:mm}, and every
 * Member a {@code {id, name}}.
 */
@Component
class IdeaReads {

  /** {@code list_ideas} without a status: the Ideas still open. */
  private static final Set<IdeaStatus> OPEN =
      EnumSet.complementOf(EnumSet.of(IdeaStatus.DONE, IdeaStatus.DECLINED));

  private static final DateTimeFormatter MINUTES =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

  private final Ideas ideas;
  private final Members members;
  private final AppUrls urls;

  IdeaReads(Ideas ideas, Members members, AppUrls urls) {
    this.ideas = ideas;
    this.members = members;
    this.urls = urls;
  }

  /**
   * {@code list_ideas(status?)}: the Ideas of that status, else every one not {@code done} or
   * {@code declined}, newest activity first.
   */
  Map<String, Object> listIdeas(ToolArguments arguments) {
    Optional<IdeaStatus> status = arguments.choice("status", IdeaStatus.values());
    Map<UUID, String> names = names();
    return Map.of(
        "ideas",
        ideas.all().stream()
            .filter(idea -> status.map(idea.status()::equals).orElse(OPEN.contains(idea.status())))
            .map(idea -> summary(idea, names))
            .toList());
  }

  /** {@code get_idea(id)}: the Idea with its whole Discussion, oldest first. */
  Map<String, Object> getIdea(ToolArguments arguments) {
    return idea(arguments.requiredUuid("id"));
  }

  /** The Idea as {@code get_idea} answers it; {@code idea.not_found} when there is none. */
  Map<String, Object> idea(UUID id) {
    IdeaView idea =
        ideas
            .byId(id)
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        ToolErrors.IDEA_NOT_FOUND,
                        Map.of("id", id.toString())));
    Map<UUID, String> names = names();
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", idea.id().toString());
    answer.put("title", idea.title());
    answer.put("details", idea.details());
    answer.put("author", member(idea.authorId(), names));
    answer.put("via", idea.via());
    answer.put("created", local(idea.createdAt()));
    answer.put("status", idea.status().wire());
    answer.put("issueUrl", idea.issueUrl());
    answer.put("awaitingAnswer", idea.awaitingAnswer());
    answer.put("lastActivity", local(idea.lastActivityAt()));
    answer.put(
        "discussion", idea.discussion().stream().map(comment -> comment(comment, names)).toList());
    answer.put("url", urls.idea(idea.id()));
    return answer;
  }

  private Map<String, Object> summary(IdeaView idea, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", idea.id().toString());
    answer.put("title", idea.title());
    answer.put("author", member(idea.authorId(), names));
    answer.put("status", idea.status().wire());
    answer.put("awaitingAnswer", idea.awaitingAnswer());
    answer.put("lastActivity", local(idea.lastActivityAt()));
    answer.put("url", urls.idea(idea.id()));
    return answer;
  }

  private static Map<String, Object> comment(CommentView comment, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("writer", member(comment.authorId(), names));
    answer.put("via", comment.via());
    answer.put("at", local(comment.createdAt()));
    answer.put("text", comment.text());
    answer.put("question", comment.asksAuthor());
    answer.put("declines", comment.declines());
    return answer;
  }

  /** Every Member's name by id; a removed Member has none. */
  private Map<UUID, String> names() {
    return members.all().stream()
        .collect(Collectors.toMap(MemberSummary::id, MemberSummary::displayName));
  }

  private static Map<String, Object> member(UUID memberId, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", memberId.toString());
    answer.put("name", names.get(memberId));
    return answer;
  }

  private static String local(Instant at) {
    return MINUTES.format(LocalDateTime.ofInstant(at, ZoneId.systemDefault()));
  }
}
