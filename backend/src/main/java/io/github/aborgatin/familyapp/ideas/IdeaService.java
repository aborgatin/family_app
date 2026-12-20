package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code idea} table of the sync push and pull (spec #189 "Push rules", ticket #191). Every
 * Member pulls every Idea, a deleted Member's included. An Idea is created by its author as {@code
 * new}; its title and details change, and it is deleted, only by its author while it is {@code
 * new}. Any Member moves its status between {@code new}, {@code discussing}, {@code in_progress}
 * and {@code done}, back too (ticket #194); each move is its latest activity. Deleting it deletes
 * its Discussion (ticket #192).
 */
@Service
class IdeaService implements SyncableTable {

  static final int TITLE_MAX = 120;
  static final int DETAILS_MAX = 4000;

  private final IdeaRepository ideas;
  private final IdeaCommentService comments;
  private final Clock clock;
  private final ApplicationEventPublisher publisher;

  IdeaService(
      IdeaRepository ideas,
      IdeaCommentService comments,
      Clock clock,
      ApplicationEventPublisher publisher) {
    this.ideas = ideas;
    this.comments = comments;
    this.clock = clock;
    this.publisher = publisher;
  }

  @Override
  public String name() {
    return "idea";
  }

  /**
   * An upsert of an unknown id creates the Idea: {@code authorId} must be the pusher ({@code
   * idea.not_author}), {@code title} non-blank ({@code idea.title_blank}), {@code status} absent or
   * {@code new} ({@code idea.not_new}). An upsert of a known one changes the {@code title} and
   * {@code details} it carries, by the rules of the stored status, then moves it to the {@code
   * status} it carries: any status but {@code declined} ({@code idea.decline_needs_reason}), by any
   * Member. Delete wins.
   */
  @Override
  public Outcome apply(Operation operation) {
    return Outcome.deleteWins(
        operation, ideas.findById(operation.id()), this::upsert, idea -> delete(idea, operation));
  }

  private Outcome upsert(Operation operation, Optional<Idea> existing) {
    if (existing.isEmpty()) {
      return create(operation);
    }
    Idea idea = existing.get();
    boolean hasTitle = operation.has("title");
    boolean hasDetails = operation.has("details");
    IdeaStatus status = pushedStatus(operation);
    if (!hasTitle && !hasDetails && status == null) {
      return Outcome.APPLIED;
    }
    if (hasTitle || hasDetails) {
      mayChange(idea, operation);
    }
    if (hasTitle) {
      idea.retitle(validTitle(operation));
    }
    if (hasDetails) {
      idea.describe(validDetails(operation));
    }
    boolean moved = status != null && idea.move(status, clock.instant());
    ideas.saveAndFlush(idea);
    if (moved) {
      publisher.publishEvent(
          new IdeaStatusChanged(
              idea.id(),
              idea.title(),
              idea.authorId(),
              status.wire(),
              operation.memberId(),
              operation.via()));
    }
    return Outcome.APPLIED;
  }

  private Outcome create(Operation operation) {
    UUID author = operation.uuid("authorId");
    if (author == null) {
      new FieldErrors().add("authorId", FieldErrors.REQUIRED).throwIfAny();
    }
    if (!operation.memberId().equals(author)) {
      throw notAuthor();
    }
    IdeaStatus status = pushedStatus(operation);
    if (status != null && status != IdeaStatus.NEW) {
      throw notNew();
    }
    Idea idea =
        ideas.saveAndFlush(
            new Idea(
                operation.id(),
                operation.memberId(),
                validTitle(operation),
                validDetails(operation),
                clock.instant()));
    publisher.publishEvent(
        new IdeaProposed(idea.id(), idea.title(), operation.memberId(), operation.via()));
    return Outcome.APPLIED;
  }

  private Outcome delete(Idea idea, Operation operation) {
    mayChange(idea, operation);
    comments.deleteCommentsOf(idea.id());
    idea.markDeleted();
    ideas.saveAndFlush(idea);
    return Outcome.APPLIED;
  }

  /** Only the author changes or deletes an Idea, and only while it is {@code new}. */
  private static void mayChange(Idea idea, Operation operation) {
    if (!idea.authorId().equals(operation.memberId())) {
      throw notAuthor();
    }
    if (idea.status() != IdeaStatus.NEW) {
      throw notNew();
    }
  }

  /**
   * The {@code status} pushed, {@code null} when none: one of the statuses by its wire name ({@code
   * value.invalid} for other text), never {@code declined}, which only a comment that declines sets
   * ({@code idea.decline_needs_reason}).
   */
  @Nullable
  private static IdeaStatus pushedStatus(Operation operation) {
    FieldErrors errors = new FieldErrors();
    IdeaStatus status = errors.parsed("status", operation.text("status"), IdeaStatus::ofWire);
    errors.throwIfAny();
    if (status == IdeaStatus.DECLINED) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.decline_needs_reason");
    }
    return status;
  }

  private static String validTitle(Operation operation) {
    String title = operation.trimmedText("title");
    if (title == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.title_blank");
    }
    return TextLimit.within(title, TITLE_MAX);
  }

  /** Trimmed; blank is none. */
  @Nullable
  private static String validDetails(Operation operation) {
    String details = operation.trimmedText("details");
    return details == null ? null : TextLimit.within(details, DETAILS_MAX);
  }

  private static ApiException notAuthor() {
    return new ApiException(HttpStatus.FORBIDDEN, "idea.not_author");
  }

  private static ApiException notNew() {
    return new ApiException(HttpStatus.CONFLICT, "idea.not_new");
  }

  /** Every Idea, to every Member. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        ideas.findByVersionGreaterThan(version),
        (idea, fields) -> {
          fields.put("authorId", idea.authorId());
          fields.put("title", idea.title());
          fields.put("details", idea.details());
          fields.put("status", idea.status().wire());
          fields.put("createdAt", idea.createdAt());
          fields.put("lastActivityAt", idea.lastActivityAt());
        });
  }
}
