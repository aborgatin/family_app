package io.github.aborgatin.familyapp.ideas;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules may read of the Ideas (an Assistant's reads, spec #189 "MCP tools"): every
 * Idea not deleted, as every Member sees it, with its whole Discussion. Writes go through the sync
 * push only.
 */
@Service
public class Ideas {

  /** Newest activity first, ties by id, as the app's list orders them. */
  private static final Comparator<Idea> NEWEST_FIRST =
      Comparator.comparing(Idea::lastActivityAt).reversed().thenComparing(Idea::id);

  /** Oldest first, ties by id, as the app's Discussion orders them. */
  private static final Comparator<IdeaComment> OLDEST_FIRST =
      Comparator.comparing(IdeaComment::createdAt).thenComparing(IdeaComment::id);

  private final IdeaRepository ideas;
  private final IdeaCommentRepository comments;

  Ideas(IdeaRepository ideas, IdeaCommentRepository comments) {
    this.ideas = ideas;
    this.comments = comments;
  }

  /** An Idea with its Discussion, oldest first; {@code via} {@code null} from a device. */
  public record IdeaView(
      UUID id,
      UUID authorId,
      String title,
      @Nullable String details,
      IdeaStatus status,
      @Nullable String via,
      @Nullable String issueUrl,
      Instant createdAt,
      Instant lastActivityAt,
      List<CommentView> discussion) {

    /**
     * Whether it is awaiting an answer (GLOSSARY): its latest Question to the author has no later
     * comment by the author. Computed, as the app computes it.
     */
    public boolean awaitingAnswer() {
      for (CommentView comment : discussion.reversed()) {
        if (comment.authorId().equals(authorId)) {
          return false;
        }
        if (comment.asksAuthor()) {
          return true;
        }
      }
      return false;
    }
  }

  /** A comment of a Discussion: its writer, the Assistant it came through ({@code null}: none). */
  public record CommentView(
      UUID id,
      UUID authorId,
      @Nullable String via,
      String text,
      boolean asksAuthor,
      boolean declines,
      Instant createdAt) {}

  /** Every Idea not deleted, newest activity first. */
  @Transactional(readOnly = true)
  public List<IdeaView> all() {
    Map<UUID, List<IdeaComment>> discussions =
        comments.findByDeletedFalse().stream().collect(Collectors.groupingBy(IdeaComment::ideaId));
    return ideas.findByDeletedFalse().stream()
        .sorted(NEWEST_FIRST)
        .map(idea -> view(idea, discussions.getOrDefault(idea.id(), List.of())))
        .toList();
  }

  /** The Idea, empty when there is none or it is deleted. */
  @Transactional(readOnly = true)
  public Optional<IdeaView> byId(UUID id) {
    return ideas
        .findById(id)
        .filter(idea -> !idea.deleted())
        .map(idea -> view(idea, comments.findByIdeaIdAndDeletedFalse(id)));
  }

  private static IdeaView view(Idea idea, List<IdeaComment> discussion) {
    return new IdeaView(
        idea.id(),
        idea.authorId(),
        idea.title(),
        idea.details(),
        idea.status(),
        idea.via(),
        idea.issueUrl(),
        idea.createdAt(),
        idea.lastActivityAt(),
        discussion.stream().sorted(OLDEST_FIRST).map(Ideas::view).toList());
  }

  private static CommentView view(IdeaComment comment) {
    return new CommentView(
        comment.id(),
        comment.authorId(),
        comment.via(),
        comment.text(),
        comment.asksAuthor(),
        comment.declines(),
        comment.createdAt());
  }
}
