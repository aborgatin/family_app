package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.family.Person;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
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
 * A Course (GLOSSARY): one subject one Child or one Member is taught. Syncable (S1): the client
 * generates the id (S3); {@code version} and {@code updatedAt} are set by the database trigger. Its
 * person and first day never change.
 */
@Entity
@Table(name = "course")
class Course implements SyncedRecord {

  /** The currency of a sum. */
  enum Currency {
    EUR,
    RUB
  }

  /** The Lesson a Payment is due at: the first one not paid for, or the last paid one. */
  enum DueAt {
    FIRST_UNPAID,
    LAST_PAID
  }

  /**
   * What the Members write of a Course: its name and icon, its Package ({@code packageSum} is
   * optional; {@code packageCurrency} stays chosen without one), the Lessons already paid for when
   * it was created (below zero: owed) and when a Payment is due.
   */
  record Details(
      String name,
      String icon,
      String iconColor,
      int packageLessons,
      @Nullable BigDecimal packageSum,
      Currency packageCurrency,
      int alreadyPaid,
      DueAt dueAt) {}

  @Id private UUID id;

  @Nullable private UUID memberId;

  @Nullable private UUID childId;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private String icon;

  @Column(nullable = false)
  private String iconColor;

  @Column(nullable = false)
  private int packageLessons;

  @Nullable private BigDecimal packageSum;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Currency packageCurrency;

  @Column(nullable = false)
  private int alreadyPaid;

  @Column(nullable = false)
  private LocalDate firstDay;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private DueAt dueAt;

  @Nullable private LocalDate finishedDay;

  @Nullable private LocalDate resumedDay;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Course() {}

  Course(UUID id, Person person, LocalDate firstDay) {
    this.id = id;
    this.memberId = person.memberId();
    this.childId = person.childId();
    this.firstDay = firstDay;
  }

  void change(Details details) {
    name = details.name();
    icon = details.icon();
    iconColor = details.iconColor();
    packageLessons = details.packageLessons();
    packageSum = details.packageSum();
    packageCurrency = details.packageCurrency();
    alreadyPaid = details.alreadyPaid();
    dueAt = details.dueAt();
  }

  /** Sets its last day with Lessons, or clears it ({@code null}): the Course goes on. */
  void writeFinishedDay(@Nullable LocalDate day) {
    finishedDay = day;
  }

  void writeResumedDay(@Nullable LocalDate day) {
    resumedDay = day;
  }

  /** Soft delete (S2): the row stays and its Version advances. */
  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  Person person() {
    return new Person(memberId, childId);
  }

  Details details() {
    return new Details(
        name, icon, iconColor, packageLessons, packageSum, packageCurrency, alreadyPaid, dueAt);
  }

  LocalDate firstDay() {
    return firstDay;
  }

  /** The day it was finished on, {@code null} while it goes on. */
  @Nullable
  LocalDate finishedDay() {
    return finishedDay;
  }

  /** The day it was last resumed on after it was finished, {@code null} for one never resumed. */
  @Nullable
  LocalDate resumedDay() {
    return resumedDay;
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
