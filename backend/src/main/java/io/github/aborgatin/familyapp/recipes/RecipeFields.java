package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.lang.Nullable;

/**
 * Reads what an upsert writes of a Recipe: each field the operation carries, the others as the
 * {@code kept} Recipe has them (a new one: none), and rejects what may not be stored ({@code
 * validation.failed}). The web app holds the same limits ({@code
 * features/recipes/recipeLimits.ts}). Public for its limits, which an Assistant's tools name too.
 */
public final class RecipeFields {

  /** Characters as the Member sees them (code points). */
  public static final int NAME_MAX = 200;

  public static final int SOURCE_MAX = 2000;
  public static final int NOTE_MAX = 4000;
  public static final int INGREDIENT_NAME_MAX = 100;
  public static final int UNIT_MAX = 20;
  public static final int REMARK_MAX = 200;
  public static final int STEP_MAX = 4000;

  /** Ingredients, and steps, of one Recipe. */
  public static final int ENTRIES_MAX = 100;

  public static final int MINUTES_MAX = 10_000;
  public static final int SERVINGS_MAX = 100;
  public static final int KCAL_MAX = 10_000;
  public static final int PROTEIN_MAX = 1000;
  public static final int AMOUNT_MAX = 1_000_000;

  private final Operation operation;
  private final Optional<Recipe.Contents> kept;
  private final FieldErrors errors = new FieldErrors();

  RecipeFields(Operation operation, Optional<Recipe.Contents> kept) {
    this.operation = operation;
    this.kept = kept;
  }

  Recipe.Contents read() {
    String name = field("name", () -> text("name", NAME_MAX), Recipe.Contents::name, null);
    if (name == null && !errors.has("name")) {
      errors.add("name", FieldErrors.REQUIRED);
    }
    Recipe.Contents contents =
        new Recipe.Contents(
            name,
            field("favourite", () -> flag("favourite"), Recipe.Contents::favourite, false),
            field(
                "minutes", () -> whole("minutes", 1, MINUTES_MAX), Recipe.Contents::minutes, null),
            field(
                "servings",
                () -> whole("servings", 1, SERVINGS_MAX),
                Recipe.Contents::servings,
                null),
            field(
                "ingredients",
                () -> entries("ingredients", RecipeFields::ingredient),
                Recipe.Contents::ingredients,
                List.of()),
            field(
                "steps",
                () -> entries("steps", RecipeFields::step),
                Recipe.Contents::steps,
                List.of()),
            field("source", () -> text("source", SOURCE_MAX), Recipe.Contents::source, null),
            field("note", () -> text("note", NOTE_MAX), Recipe.Contents::note, null),
            field("makeAhead", () -> flag("makeAhead"), Recipe.Contents::makeAhead, false),
            field("kcal", () -> whole("kcal", 0, KCAL_MAX), Recipe.Contents::kcal, null),
            field(
                "protein", () -> whole("protein", 0, PROTEIN_MAX), Recipe.Contents::protein, null),
            field("coverId", this::coverId, Recipe.Contents::coverId, null));
    if (kept.isEmpty() && contents.favourite()) {
      // Every new Recipe lands in «Сохранённые».
      errors.add("favourite", FieldErrors.VALUE_INVALID);
    }
    errors.throwIfAny();
    return contents;
  }

  /** The field as carried, else as kept, else (a new Recipe) {@code none}. */
  @Nullable
  private <T> T field(
      String name, Supplier<T> read, Function<Recipe.Contents, T> keep, @Nullable T none) {
    return operation.has(name) ? read.get() : kept.map(keep).orElse(none);
  }

  /** Trimmed; blank is none. */
  @Nullable
  private String text(String field, int max) {
    String text = operation.trimmedText(field);
    if (text != null && !FieldErrors.fits(text, max)) {
      errors.add(field, FieldErrors.TOO_LONG);
    }
    return text;
  }

  private boolean flag(String field) {
    Boolean flag = errors.requiredBoolean(field, operation.fields().get(field));
    return flag != null && flag;
  }

  @Nullable
  private Integer whole(String field, int min, int max) {
    Double number = operation.number(field);
    if (number == null) {
      return null;
    }
    if (!FieldErrors.isWhole(number) || number < min || number > max) {
      errors.add(field, FieldErrors.VALUE_INVALID);
    }
    return number.intValue();
  }

  /** None, which removes the cover, or the one the Recipe has: only an upload gives a new one. */
  @Nullable
  private UUID coverId() {
    UUID coverId = errors.uuid("coverId", operation.text("coverId"));
    if (coverId != null && !coverId.equals(kept.map(Recipe.Contents::coverId).orElse(null))) {
      errors.add("coverId", FieldErrors.VALUE_INVALID);
    }
    return coverId;
  }

  /**
   * A list of objects, each read by {@code entry} ({@code null}: it is no such entry), at most
   * {@link #ENTRIES_MAX}, no id twice; anything else is {@code value.invalid}.
   */
  private <E> List<E> entries(String field, Function<Map<?, ?>, E> entry) {
    List<E> entries = new ArrayList<>();
    if (operation.fields().get(field) instanceof List<?> list && list.size() <= ENTRIES_MAX) {
      for (Object item : list) {
        E read = item instanceof Map<?, ?> map ? entry.apply(map) : null;
        if (read != null) {
          entries.add(read);
        }
      }
      long ids =
          list.stream()
              .map(item -> item instanceof Map<?, ?> map ? map.get("id") : null)
              .distinct()
              .count();
      if (entries.size() == list.size() && ids == list.size()) {
        return entries;
      }
    }
    errors.add(field, FieldErrors.VALUE_INVALID);
    return List.of();
  }

  @Nullable
  private static Recipe.Ingredient ingredient(Map<?, ?> entry) {
    UUID id = id(entry);
    String name = entryText(entry, "name");
    String unit = entryText(entry, "unit");
    String remark = entryText(entry, "remark");
    Object amount = entry.get("amount");
    boolean valid =
        id != null
            && name != null
            && FieldErrors.fits(name, INGREDIENT_NAME_MAX)
            && isText(entry.get("unit"))
            && (unit == null || FieldErrors.fits(unit, UNIT_MAX))
            && isText(entry.get("remark"))
            && (remark == null || FieldErrors.fits(remark, REMARK_MAX))
            && (amount == null
                || (amount instanceof Number number
                    && number.doubleValue() > 0
                    && number.doubleValue() <= AMOUNT_MAX));
    return valid
        ? new Recipe.Ingredient(
            id, name, amount instanceof Number number ? number.doubleValue() : null, unit, remark)
        : null;
  }

  @Nullable
  private static Recipe.Step step(Map<?, ?> entry) {
    UUID id = id(entry);
    String text = entryText(entry, "text");
    return id != null && text != null && FieldErrors.fits(text, STEP_MAX)
        ? new Recipe.Step(id, text)
        : null;
  }

  @Nullable
  private static UUID id(Map<?, ?> entry) {
    return entry.get("id") instanceof String id ? new FieldErrors().uuid("id", id) : null;
  }

  /** Text trimmed, {@code null} when it is blank, missing or no text. */
  @Nullable
  private static String entryText(Map<?, ?> entry, String key) {
    return entry.get(key) instanceof String text ? FieldErrors.trimmed(text) : null;
  }

  private static boolean isText(@Nullable Object value) {
    return value == null || value instanceof String;
  }
}
