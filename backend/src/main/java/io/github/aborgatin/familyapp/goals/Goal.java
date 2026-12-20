package io.github.aborgatin.familyapp.goals;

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
 * A Goal (GLOSSARY): a Member's Goal for one calendar year, optionally in one of their Life areas,
 * with a Goal status and a Progress kind fixed when it is created. Syncable (S1); {@code version}
 * and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "goal")
class Goal implements SyncedRecord {

  /** The Goal status (GLOSSARY). */
  enum Status {
    ACTIVE,
    PAUSED,
    ACHIEVED,
    DROPPED
  }

  /**
   * How its progress is counted (GLOSSARY "Progress kind"). FROM_HABIT and BY_TASKS come with later
   * tickets (the column already admits them).
   */
  enum ProgressKind {
    NUMBER,
    NONE
  }

  /**
   * What the Member writes of a Goal: all but its Progress kind, which never changes. {@code
   * numbers} only for a NUMBER Goal.
   */
  record Details(
      int year,
      String name,
      @Nullable String why,
      @Nullable UUID lifeAreaId,
      Status status,
      @Nullable Numbers numbers) {}

  /** A NUMBER Goal's numbers: from {@code start} towards {@code target}, either direction. */
  record Numbers(BigDecimal start, BigDecimal target, BigDecimal current, @Nullable String unit) {}

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private int year;

  @Column(nullable = false)
  private String name;

  @Nullable private String why;

  @Nullable private UUID lifeAreaId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Status status;

  @Nullable private LocalDate achievedOn;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private ProgressKind progressKind;

  @Nullable private BigDecimal start;

  @Nullable private BigDecimal target;

  @Nullable private BigDecimal current;

  @Nullable private String unit;

  @Column(nullable = false)
  private Instant createdAt;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Goal() {}

  Goal(UUID id, Owner owner, ProgressKind progressKind, Instant createdAt) {
    this.id = id;
    this.memberId = owner.memberId();
    this.progressKind = progressKind;
    this.createdAt = createdAt;
  }

  /**
   * Sets what the Member writes. Becoming ACHIEVED stamps {@code achievedOn} with {@code today};
   * leaving it clears it; staying ACHIEVED keeps the day.
   */
  void change(Details details, LocalDate today) {
    if (details.status() != Status.ACHIEVED) {
      achievedOn = null;
    } else if (status != Status.ACHIEVED) {
      achievedOn = today;
    }
    year = details.year();
    name = details.name();
    why = details.why();
    lifeAreaId = details.lifeAreaId();
    status = details.status();
    Numbers numbers = details.numbers();
    start = numbers == null ? null : numbers.start();
    target = numbers == null ? null : numbers.target();
    current = numbers == null ? null : numbers.current();
    unit = numbers == null ? null : numbers.unit();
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

  Owner owner() {
    return new Owner(memberId);
  }

  ProgressKind progressKind() {
    return progressKind;
  }

  Details details() {
    return new Details(
        year,
        name,
        why,
        lifeAreaId,
        status,
        progressKind == ProgressKind.NUMBER ? new Numbers(start, target, current, unit) : null);
  }

  @Nullable
  LocalDate achievedOn() {
    return achievedOn;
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
