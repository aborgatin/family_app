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
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code idea} table of the sync push and pull (spec #189 "Push rules", ticket #191). Every
 * Member pulls every Idea, a deleted Member's included. An Idea is created by its author as {@code
 * new}; its title and details change, and it is deleted, only by its author while it is {@code
 * new}.
 */
@Service
class IdeaService implements SyncableTable {

  static final int TITLE_MAX = 120;
  static final int DETAILS_MAX = 4000;

  private final IdeaRepository ideas;
  private final Clock clock;

  IdeaService(IdeaRepository ideas, Clock clock) {
    this.ideas = ideas;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "idea";
  }

  /**
   * An upsert of an unknown id creates the Idea: {@code authorId} must be the pusher ({@code
   * idea.not_author}), {@code title} non-blank ({@code idea.title_blank}), {@code status} absent or
   * {@code new} ({@code idea.not_new}). An upsert of a known one changes the {@code title} and
   * {@code details} it carries. Delete wins.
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
    boolean title = operation.has("title");
    boolean details = operation.has("details");
    if (!title && !details) {
      return Outcome.APPLIED;
    }
    mayChange(idea, operation);
    if (title) {
      idea.retitle(validTitle(operation));
    }
    if (details) {
      idea.describe(validDetails(operation));
    }
    ideas.saveAndFlush(idea);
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
    String status = operation.text("status");
    if (status != null && !status.equals(Idea.NEW)) {
      throw notNew();
    }
    ideas.saveAndFlush(
        new Idea(
            operation.id(),
            operation.memberId(),
            validTitle(operation),
            validDetails(operation),
            clock.instant()));
    return Outcome.APPLIED;
  }

  private Outcome delete(Idea idea, Operation operation) {
    mayChange(idea, operation);
    idea.markDeleted();
    ideas.saveAndFlush(idea);
    return Outcome.APPLIED;
  }

  /** Only the author changes or deletes an Idea, and only while it is {@code new}. */
  private static void mayChange(Idea idea, Operation operation) {
    if (!idea.authorId().equals(operation.memberId())) {
      throw notAuthor();
    }
    if (!idea.status().equals(Idea.NEW)) {
      throw notNew();
    }
  }

  private static String validTitle(Operation operation) {
    String title = operation.trimmedText("title");
    if (title == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.title_blank");
    }
    return withinLimit(title, TITLE_MAX);
  }

  /** Trimmed; blank is none. */
  @Nullable
  private static String validDetails(Operation operation) {
    String details = operation.trimmedText("details");
    return details == null ? null : withinLimit(details, DETAILS_MAX);
  }

  /** Counted in characters (code points), as the Member sees them. */
  private static String withinLimit(String text, int max) {
    if (text.codePointCount(0, text.length()) > max) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "idea.too_long");
    }
    return text;
  }

  private static ApiException notAuthor() {
    return new ApiException(HttpStatus.FORBIDDEN, "idea.not_author");
  }

  private static ApiException notNew() {
    return new ApiException(HttpStatus.CONFLICT, "idea.not_new");
  }

  /** Every Idea, to every Member: Ideas are seen by both adults. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        ideas.findByVersionGreaterThan(version),
        (idea, fields) -> {
          fields.put("authorId", idea.authorId());
          fields.put("title", idea.title());
          fields.put("details", idea.details());
          fields.put("status", idea.status());
          fields.put("createdAt", idea.createdAt());
          fields.put("lastActivityAt", idea.lastActivityAt());
        });
  }
}
