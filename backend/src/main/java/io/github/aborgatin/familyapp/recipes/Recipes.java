package io.github.aborgatin.familyapp.recipes;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules may read of the Recipes (an Assistant's tools, spec #218, ticket #254): every
 * Recipe not deleted, as every Member sees it. Writes go through the sync push, but for a cover
 * ({@link RecipeCovers}).
 */
@Service
public class Recipes {

  /** Newest first, then by id, as the app lists them. */
  private static final Comparator<Recipe> NEWEST_FIRST =
      Comparator.comparing(Recipe::createdAt).reversed().thenComparing(Recipe::id);

  private final RecipeRepository recipes;
  private final UsuallyAtHomeRepository usuallyAtHome;

  Recipes(RecipeRepository recipes, UsuallyAtHomeRepository usuallyAtHome) {
    this.recipes = recipes;
    this.usuallyAtHome = usuallyAtHome;
  }

  /** A Recipe; {@code kcal} and {@code protein} are estimates per serving. */
  public record RecipeView(
      UUID id,
      long version,
      String name,
      boolean favourite,
      @Nullable Integer minutes,
      @Nullable Integer servings,
      List<IngredientView> ingredients,
      List<String> steps,
      @Nullable String source,
      @Nullable String note,
      boolean makeAhead,
      @Nullable Integer kcal,
      @Nullable Integer protein,
      boolean hasCover,
      Instant createdAt) {}

  /** One thing a Recipe needs: its name as you would buy it, the rest optional. */
  public record IngredientView(
      String name, @Nullable Double amount, @Nullable String unit, @Nullable String remark) {}

  /** Every Recipe not deleted, newest first. */
  @Transactional(readOnly = true)
  public List<RecipeView> all() {
    return recipes.findByDeletedFalse().stream().sorted(NEWEST_FIRST).map(Recipes::view).toList();
  }

  /** The Recipe, empty when there is none or it is deleted. */
  @Transactional(readOnly = true)
  public Optional<RecipeView> byId(UUID id) {
    return recipes.findById(id).filter(recipe -> !recipe.deleted()).map(Recipes::view);
  }

  /** The names usually at home (GLOSSARY), as {@code lists.ItemNames.key} gives them. */
  @Transactional(readOnly = true)
  public Set<String> usuallyAtHome() {
    return usuallyAtHome.findByAtHomeTrueAndDeletedFalse().stream()
        .map(UsuallyAtHome::name)
        .collect(Collectors.toSet());
  }

  private static RecipeView view(Recipe recipe) {
    Recipe.Contents contents = recipe.contents();
    return new RecipeView(
        recipe.id(),
        recipe.version(),
        contents.name(),
        contents.favourite(),
        contents.minutes(),
        contents.servings(),
        contents.ingredients().stream()
            .map(
                ingredient ->
                    new IngredientView(
                        ingredient.name(),
                        ingredient.amount(),
                        ingredient.unit(),
                        ingredient.remark()))
            .toList(),
        contents.steps().stream().map(Recipe.Step::text).toList(),
        contents.source(),
        contents.note(),
        contents.makeAhead(),
        contents.kcal(),
        contents.protein(),
        contents.coverId() != null,
        recipe.createdAt());
  }
}
