package io.github.aborgatin.familyapp.lessons;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.lang.Nullable;

/**
 * A Payment (GLOSSARY): a number of Lessons of one Course paid for on a day. Syncable (S1): the
 * client generates the id (S3); {@code version} and {@code updatedAt} are set by the database
 * trigger. Its Course and who recorded it never change.
 */
@Entity
@Table(name = "course_payment")
class CoursePayment implements CourseRow {

  /**
   * What the Members write of a Payment. {@code sum} is optional; {@code currency} stays chosen
   * without one. Both are the Payment's own: a changed Package leaves them.
   */
  record Details(
      int lessons, @Nullable BigDecimal sum, Course.Currency currency, LocalDate paidDay) {}

  @Id private UUID id;

  @Column(nullable = false)
  private UUID courseId;

  @Column(nullable = false)
  private int lessons;

  @Nullable private BigDecimal sum;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Course.Currency currency;

  @Column(nullable = false)
  private LocalDate paidDay;

  @Column(nullable = false)
  private UUID recordedById;

  @Nullable private String via;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected CoursePayment() {}

  /** Recorded by this Member, through the Assistant {@code via} ({@code null}: none). */
  CoursePayment(UUID id, UUID courseId, UUID recordedById, @Nullable String via) {
    this.id = id;
    this.courseId = courseId;
    this.recordedById = recordedById;
    this.via = via;
  }

  void change(Details details) {
    lessons = details.lessons();
    sum = details.sum();
    currency = details.currency();
    paidDay = details.paidDay();
  }

  @Override
  public void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  @Override
  public UUID courseId() {
    return courseId;
  }

  Details details() {
    return new Details(lessons, sum, currency, paidDay);
  }

  UUID recordedById() {
    return recordedById;
  }

  /** The Assistant it was recorded through ({@code Claude}), {@code null} for none. */
  @Nullable
  String via() {
    return via;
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
