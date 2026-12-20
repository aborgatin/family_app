package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.lang.Nullable;

/**
 * A Monthly review (GLOSSARY): a Member's three optional answers for one calendar month ({@code
 * YYYY-MM}, as written). Syncable (S1); {@code version} and {@code updatedAt} are set by the
 * database trigger.
 */
@Entity
@Table(name = "monthly_review")
class MonthlyReview implements SyncedRecord {

  /** The three answers, each trimmed, {@code null} when blank. */
  record Answers(@Nullable String worked, @Nullable String didnt, @Nullable String focus) {

    static final Answers NONE = new Answers(null, null, null);
  }

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private String month;

  @Nullable private String worked;

  @Nullable private String didnt;

  @Nullable private String focus;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected MonthlyReview() {}

  MonthlyReview(UUID id, Owner owner, YearMonth month) {
    this.id = id;
    this.memberId = owner.memberId();
    this.month = month.toString();
  }

  /** Sets the answers, restoring the review if it was deleted. */
  void answer(Answers answers) {
    this.worked = answers.worked();
    this.didnt = answers.didnt();
    this.focus = answers.focus();
    this.deleted = false;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  Owner owner() {
    return new Owner(memberId);
  }

  YearMonth month() {
    return YearMonth.parse(month);
  }

  Answers answers() {
    return new Answers(worked, didnt, focus);
  }

  @Override
  public long version() {
    return version;
  }

  @Override
  public boolean deleted() {
    return deleted;
  }
}
