package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The {@code recipe} table of the sync push and pull (spec #218, ticket #252). Recipes are the
 * Family's: every Member pulls, changes and deletes every one.
 */
@Service
class RecipeService implements SyncableTable {

  private final RecipeRepository recipes;
  private final RecipeCovers covers;
  private final Clock clock;

  RecipeService(RecipeRepository recipes, RecipeCovers covers, Clock clock) {
    this.recipes = recipes;
    this.covers = covers;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "recipe";
  }

  /**
   * An upsert of an unknown id creates the Recipe, which needs only a {@code name}; the server sets
   * {@code createdAt}. One of a known id changes the fields it carries, {@code ingredients} and
   * {@code steps} each as a whole. {@link RecipeFields} has what each may be. Delete wins. A cover
   * removed, or its Recipe deleted, is deleted after the commit.
   */
  @Override
  public Outcome apply(Operation operation) {
    return Outcome.deleteWins(
        operation, recipes.findById(operation.id()), this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<Recipe> existing) {
    Recipe.Contents contents = new RecipeFields(operation, existing.map(Recipe::contents)).read();
    Recipe recipe = existing.orElseGet(() -> new Recipe(operation.id(), clock.instant()));
    UUID coverId = recipe.contents().coverId();
    if (contents.coverId() == null) {
      covers.deleteOnceUnused(coverId);
    }
    recipe.change(contents);
    recipes.saveAndFlush(recipe);
    return Outcome.APPLIED;
  }

  private Outcome delete(Recipe recipe) {
    covers.deleteOnceUnused(recipe.contents().coverId());
    recipe.markDeleted();
    recipes.saveAndFlush(recipe);
    return Outcome.APPLIED;
  }

  /** Every Recipe, to every Member. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        recipes.findByVersionGreaterThan(version),
        (recipe, fields) -> {
          Recipe.Contents contents = recipe.contents();
          fields.put("name", contents.name());
          fields.put("favourite", contents.favourite());
          fields.put("minutes", contents.minutes());
          fields.put("servings", contents.servings());
          fields.put(
              "ingredients", contents.ingredients().stream().map(RecipeService::written).toList());
          fields.put("steps", contents.steps().stream().map(RecipeService::written).toList());
          fields.put("source", contents.source());
          fields.put("note", contents.note());
          fields.put("makeAhead", contents.makeAhead());
          fields.put("kcal", contents.kcal());
          fields.put("protein", contents.protein());
          fields.put("coverId", contents.coverId());
          fields.put("createdAt", recipe.createdAt().toString());
        });
  }

  private static Map<String, Object> written(Recipe.Ingredient ingredient) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("id", ingredient.id().toString());
    fields.put("name", ingredient.name());
    fields.put("amount", ingredient.amount());
    fields.put("unit", ingredient.unit());
    fields.put("remark", ingredient.remark());
    return fields;
  }

  private static Map<String, Object> written(Recipe.Step step) {
    return Map.of("id", step.id().toString(), "text", step.text());
  }
}
