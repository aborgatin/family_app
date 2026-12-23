package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;
import org.springframework.lang.Nullable;

/**
 * A Recipe (GLOSSARY): a dish the Family saved, everything but its name optional, in «Сохранённые»
 * until a Member makes it a Favourite. Syncable (S1); {@code version} and {@code updatedAt} are set
 * by the database trigger.
 */
@Entity
@Table(name = "recipe")
class Recipe implements SyncedRecord {

  /** One thing a Recipe needs; its {@code id} is the client's, to tell two of one name apart. */
  record Ingredient(
      UUID id,
      String name,
      @Nullable Double amount,
      @Nullable String unit,
      @Nullable String remark) {}

  /** One step of cooking it; its {@code id} is the client's. */
  record Step(UUID id, String text) {}

  /**
   * What a Member writes of a Recipe. {@code coverId} names its current cover ({@link
   * RecipeCovers}), which a push only takes away.
   */
  record Contents(
      String name,
      boolean favourite,
      @Nullable Integer minutes,
      @Nullable Integer servings,
      List<Ingredient> ingredients,
      List<Step> steps,
      @Nullable String source,
      @Nullable String note,
      boolean makeAhead,
      @Nullable Integer kcal,
      @Nullable Integer protein,
      @Nullable UUID coverId) {}

  @Id private UUID id;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private boolean favourite;

  @Nullable private Integer minutes;

  @Nullable private Integer servings;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<Ingredient> ingredients = List.of();

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<Step> steps = List.of();

  @Nullable private String source;

  @Nullable private String note;

  @Column(nullable = false)
  private boolean makeAhead;

  @Nullable private Integer kcal;

  @Nullable private Integer protein;

  @Nullable private UUID coverId;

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

  protected Recipe() {}

  Recipe(UUID id, Instant createdAt) {
    this.id = id;
    this.createdAt = createdAt;
  }

  void change(Contents contents) {
    name = contents.name();
    favourite = contents.favourite();
    minutes = contents.minutes();
    servings = contents.servings();
    ingredients = List.copyOf(contents.ingredients());
    steps = List.copyOf(contents.steps());
    source = contents.source();
    note = contents.note();
    makeAhead = contents.makeAhead();
    kcal = contents.kcal();
    protein = contents.protein();
    coverId = contents.coverId();
  }

  @Nullable
  UUID coverId() {
    return coverId;
  }

  void changeCover(UUID newCoverId) {
    coverId = newCoverId;
  }

  Contents contents() {
    return new Contents(
        name,
        favourite,
        minutes,
        servings,
        ingredients,
        steps,
        source,
        note,
        makeAhead,
        kcal,
        protein,
        coverId);
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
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
