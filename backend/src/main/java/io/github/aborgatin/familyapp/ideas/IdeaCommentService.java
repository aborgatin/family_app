package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The {@code idea_comment} table of the sync push and pull (spec #189 "Push rules", ticket #192):
 * an Idea's Discussion, every comment pulled by every Member. Comments are append-only. A Question
 * to the author comes only from another Member; a comment that declines the Idea sets its status to
 * {@code declined}, after the comment. Each comment is the Idea's latest activity.
 */
@Service
class IdeaCommentService implements SyncableTable {

  static final int TEXT_MAX = 4000;

  private final IdeaCommentRepository comments;
  private final IdeaRepository ideas;
  private final Clock clock;
  private final ApplicationEventPublisher publisher;

  IdeaCommentService(
      IdeaCommentRepository comments,
      IdeaRepository ideas,
      Clock clock,
      ApplicationEventPublisher publisher) {
    this.comments = comments;
    this.ideas = ideas;
    this.clock = clock;
    this.publisher = publisher;
  }

  @Override
  public String name() {
    return "idea_comment";
  }

  /**
   * An upsert of an unknown id writes the comment by the pushing Member on {@code ideaId} (an Idea
   * that exists, {@code value.invalid} otherwise; on a deleted one it is ignored): {@code text}
   * trimmed and non-blank ({@code required}), at most 4000 characters ({@code idea.too_long});
   * {@code asksAuthor} not from the Idea's author ({@code idea.question_from_author}). An upsert of
   * a known id changes nothing; a delete is {@code sync.read_only}. Delete wins.
   */
  @Override
  public Outcome apply(Operation operation) {
    return Outcome.deleteWins(
        operation, comments.findById(operation.id()), this::upsert, IdeaCommentService::delete);
  }

  /** Comments are never deleted by a push, only with their Idea ({@link #deleteCommentsOf}). */
  private static Outcome delete(IdeaComment comment) {
    throw new ApiException(HttpStatus.BAD_REQUEST, "sync.read_only");
  }

  private Outcome upsert(Operation operation, Optional<IdeaComment> existing) {
    if (existing.isPresent()) {
      return Outcome.APPLIED;
    }
    FieldErrors errors = new FieldErrors();
    UUID ideaId = errors.requiredUuid("ideaId", operation.text("ideaId"));
    String text = operation.trimmedText("text");
    if (text == null) {
      errors.add("text", FieldErrors.REQUIRED);
    }
    errors.throwIfAny();
    Idea idea =
        ideas
            .findById(ideaId)
            .orElseThrow(() -> FieldErrors.of("ideaId", FieldErrors.VALUE_INVALID));
    if (idea.deleted()) {
      return Outcome.IGNORED;
    }
    boolean asksAuthor = Boolean.TRUE.equals(operation.bool("asksAuthor"));
    if (asksAuthor && idea.authorId().equals(operation.memberId())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.question_from_author");
    }
    boolean declines = Boolean.TRUE.equals(operation.bool("declines"));
    Instant now = clock.instant();
    comments.saveAndFlush(
        new IdeaComment(
            operation.id(),
            ideaId,
            operation.memberId(),
            TextLimit.within(text, TEXT_MAX),
            asksAuthor,
            declines,
            operation.via(),
            now));
    // After the comment, so the reason comes before the status it sets (a lower Version).
    idea.commented(now);
    if (declines) {
      idea.move(IdeaStatus.DECLINED, now);
    }
    ideas.saveAndFlush(idea);
    publisher.publishEvent(
        new IdeaCommented(
            ideaId,
            idea.title(),
            idea.authorId(),
            participants(idea),
            text,
            asksAuthor,
            declines,
            operation.memberId(),
            operation.via()));
    return Outcome.APPLIED;
  }

  /** The Idea's author and every Member who has commented on it, each once. */
  private List<UUID> participants(Idea idea) {
    return Stream.concat(
            Stream.of(idea.authorId()),
            comments.findByIdeaIdAndDeletedFalse(idea.id()).stream().map(IdeaComment::authorId))
        .distinct()
        .toList();
  }

  /** Soft-deletes the Idea's comments: called by {@code IdeaService} when it deletes the Idea. */
  void deleteCommentsOf(UUID ideaId) {
    for (IdeaComment comment : comments.findByIdeaIdAndDeletedFalse(ideaId)) {
      comment.markDeleted();
      comments.saveAndFlush(comment);
    }
  }

  /** Every comment, to every Member. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        comments.findByVersionGreaterThan(version),
        (comment, fields) -> {
          fields.put("ideaId", comment.ideaId());
          fields.put("authorId", comment.authorId());
          fields.put("text", comment.text());
          fields.put("asksAuthor", comment.asksAuthor());
          fields.put("declines", comment.declines());
          fields.put("createdAt", comment.createdAt());
          fields.put("via", comment.via());
        });
  }
}
