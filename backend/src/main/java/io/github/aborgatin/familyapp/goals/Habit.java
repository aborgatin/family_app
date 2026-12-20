package io.github.aborgatin.familyapp.goals;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;
import org.springframework.lang.Nullable;

/**
 * A Habit (GLOSSARY): something a Member means to do N times per day, week or month, optionally in
 * one of their Life areas, stopped and resumed with the days it was stopped kept. Syncable (S1);
 * {@code version} and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "habit")
class Habit implements OwnedRow {

  /** The period a Habit's N times are counted in. */
  enum Period {
    DAY(1),
    WEEK(7),
    MONTH(28);

    /** The most times per period: once a day, seven times a week, 28 times a month. */
    final int mostTimes;

    Period(int mostTimes) {
      this.mostTimes = mostTimes;
    }
  }

  /**
   * Days a Habit was stopped, {@code from} to {@code to} ({@code YYYY-MM-DD}, as written), {@code
   * to} {@code null} while it lasts.
   */
  record StoppedPeriod(String from, @Nullable String to) {

    /**
     * Whether the Habit was stopped on any day from {@code first} to {@code last} (a stop still
     * lasting: till {@code today}).
     */
    boolean overlaps(LocalDate first, LocalDate last, LocalDate today) {
      return !LocalDate.parse(from).isAfter(last)
          && !(to == null ? today : LocalDate.parse(to)).isBefore(first);
    }

    /** Whether the Habit was stopped on every day from {@code first} to {@code last}. */
    boolean covers(LocalDate first, LocalDate last) {
      return !LocalDate.parse(from).isAfter(first)
          && (to == null || !LocalDate.parse(to).isBefore(last));
    }
  }

  /** What the Member writes of a Habit, all but the day it was created. */
  record Details(
      String name,
      @Nullable UUID lifeAreaId,
      Period period,
      int timesPerPeriod,
      boolean stopped,
      List<StoppedPeriod> stoppedPeriods) {}

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private String name;

  @Nullable private UUID lifeAreaId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Period period;

  @Column(nullable = false)
  private int timesPerPeriod;

  @Column(nullable = false)
  private boolean stopped;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<StoppedPeriod> stoppedPeriods = List.of();

  @Column(nullable = false)
  private LocalDate createdOn;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Habit() {}

  Habit(UUID id, Owner owner, LocalDate createdOn, Instant createdAt) {
    this.id = id;
    this.memberId = owner.memberId();
    this.createdOn = createdOn;
    this.createdAt = createdAt;
  }

  void change(Details details) {
    name = details.name();
    lifeAreaId = details.lifeAreaId();
    period = details.period();
    timesPerPeriod = details.timesPerPeriod();
    stopped = details.stopped();
    stoppedPeriods = List.copyOf(details.stoppedPeriods());
  }

  /** Moves it to «Без сферы»: its Life area was deleted. */
  void leaveLifeArea() {
    lifeAreaId = null;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  @Override
  public Owner owner() {
    return new Owner(memberId);
  }

  Details details() {
    return new Details(name, lifeAreaId, period, timesPerPeriod, stopped, stoppedPeriods);
  }

  LocalDate createdOn() {
    return createdOn;
  }

  Instant createdAt() {
    return createdAt;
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
