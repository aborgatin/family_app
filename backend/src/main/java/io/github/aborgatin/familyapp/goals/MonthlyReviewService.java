package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code monthly_review} table of the sync push and pull (spec #151 "Monthly review", ticket
 * #162): a Member's three optional answers for the current or the previous month. One row per
 * Member and month, its id derived from both, so every device answers a month in the same row.
 */
@Service
class MonthlyReviewService implements SyncableTable {

  /** The longest answer, in code points. */
  private static final int MAX_ANSWER_LENGTH = 2000;

  private final MonthlyReviewRepository reviews;
  private final Clock clock;

  MonthlyReviewService(MonthlyReviewRepository reviews, Clock clock) {
    this.reviews = reviews;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "monthly_review";
  }

  /**
   * The id is the client's UUID v5 of the Member and the month (sync.md). An upsert of an unknown
   * id creates the pusher's review ({@code month} required, written {@code YYYY-MM}); one of a
   * month that already has a live review under another id is ignored. An upsert of a known one,
   * deleted or not, sets the answers it carries (Last write wins per field; the month stays),
   * restoring a deleted review with only those answers, unless its month has a live review under
   * another id (ignored). Each answer, {@code worked}, {@code didnt} and {@code focus}, is
   * optional, trimmed, blank being none, and at most 2000 characters ({@code too_long}). A delete
   * soft-deletes it. The month is the current or the previous one ({@code
   * area_rating.month_out_of_range}), also for a change or a delete. Any operation on another
   * Member's review is {@code goals.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<MonthlyReview> existing = reviews.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("monthlyReviewId", operation.id());
    }
    return switch (operation.type()) {
      case UPSERT ->
          existing.map(review -> change(operation, review)).orElseGet(() -> create(operation));
      case DELETE ->
          existing.filter(review -> !review.deleted()).map(this::delete).orElse(Outcome.IGNORED);
    };
  }

  private Outcome create(Operation operation) {
    FieldErrors errors = new FieldErrors();
    YearMonth month = errors.requiredParsed("month", operation.text("month"), YearMonth::parse);
    MonthlyReview.Answers answers = answers(operation, MonthlyReview.Answers.NONE, errors);
    errors.throwIfAny();
    ReviewableMonth.check(month, clock);
    if (liveReviewOf(operation, month)) {
      return Outcome.IGNORED;
    }
    MonthlyReview review =
        new MonthlyReview(operation.id(), new Owner(operation.memberId()), month);
    review.answer(answers);
    reviews.saveAndFlush(review);
    return Outcome.APPLIED;
  }

  private Outcome change(Operation operation, MonthlyReview review) {
    FieldErrors errors = new FieldErrors();
    MonthlyReview.Answers kept = review.deleted() ? MonthlyReview.Answers.NONE : review.answers();
    MonthlyReview.Answers answers = answers(operation, kept, errors);
    errors.throwIfAny();
    ReviewableMonth.check(review.month(), clock);
    if (review.deleted() && liveReviewOf(operation, review.month())) {
      return Outcome.IGNORED;
    }
    review.answer(answers);
    reviews.saveAndFlush(review);
    return Outcome.APPLIED;
  }

  private Outcome delete(MonthlyReview review) {
    ReviewableMonth.check(review.month(), clock);
    review.markDeleted();
    reviews.saveAndFlush(review);
    return Outcome.APPLIED;
  }

  /** Whether the pusher already has a live review of the month. */
  private boolean liveReviewOf(Operation operation, YearMonth month) {
    return reviews.existsByMemberIdAndMonthAndDeletedFalse(operation.memberId(), month.toString());
  }

  /** The answers the operation carries, over the {@code kept} ones. */
  private static MonthlyReview.Answers answers(
      Operation operation, MonthlyReview.Answers kept, FieldErrors errors) {
    return new MonthlyReview.Answers(
        answer(operation, "worked", kept.worked(), errors),
        answer(operation, "didnt", kept.didnt(), errors),
        answer(operation, "focus", kept.focus(), errors));
  }

  @Nullable
  private static String answer(
      Operation operation, String field, @Nullable String kept, FieldErrors errors) {
    if (!operation.has(field)) {
      return kept;
    }
    String text = operation.trimmedText(field);
    if (text != null && text.codePointCount(0, text.length()) > MAX_ANSWER_LENGTH) {
      errors.add(field, FieldErrors.TOO_LONG);
    }
    return text;
  }

  /** Only the Member's own reviews: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        reviews.findByVersionGreaterThan(version).stream()
            .filter(review -> review.owner().visibleTo(memberId))
            .toList(),
        (review, fields) -> {
          MonthlyReview.Answers answers = review.answers();
          fields.put("memberId", review.owner().memberId());
          fields.put("month", review.month().toString());
          fields.put("worked", answers.worked());
          fields.put("didnt", answers.didnt());
          fields.put("focus", answers.focus());
        });
  }
}
