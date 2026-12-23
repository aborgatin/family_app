package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.recipes.Recipes;
import io.github.aborgatin.familyapp.recipes.Recipes.IngredientView;
import io.github.aborgatin.familyapp.recipes.Recipes.RecipeView;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The Recipes read tools (spec #218, ticket #254): {@code list_recipes} and {@code get_recipe}, on
 * {@code recipes.Recipes}, the Family's Recipes as every Member sees them.
 */
@Component
class RecipeReads {

  /** The app's two tabs. */
  enum Tab {
    SAVED,
    FAVOURITES
  }

  /** «До 30 мин». */
  private static final int QUICK_MINUTES = 30;

  private final Recipes recipes;
  private final AppUrls urls;

  RecipeReads(Recipes recipes, AppUrls urls) {
    this.recipes = recipes;
    this.urls = urls;
  }

  /**
   * {@code list_recipes(tab?, search?, quick?, makeAhead?)}: the Recipes that fit all of it, newest
   * first, by the app's own rules ({@code recipeSearch.ts}).
   */
  Map<String, Object> listRecipes(ToolArguments arguments) {
    Optional<Tab> tab = arguments.choice("tab", Tab.values());
    String search = Optional.ofNullable(arguments.optionalText("search")).orElse("");
    boolean quick = arguments.flag("quick", false);
    boolean makeAhead = arguments.flag("makeAhead", false);
    return Map.of(
        "recipes",
        recipes.all().stream()
            .filter(recipe -> tab.isEmpty() || recipe.favourite() == (tab.get() == Tab.FAVOURITES))
            .filter(
                recipe -> !quick || (recipe.minutes() != null && recipe.minutes() <= QUICK_MINUTES))
            .filter(recipe -> !makeAhead || recipe.makeAhead())
            .filter(recipe -> contains(recipe, search))
            .map(this::summary)
            .toList());
  }

  /** {@code get_recipe(recipeId)}: the whole Recipe. */
  Map<String, Object> getRecipe(ToolArguments arguments) {
    return answer(view(arguments.requiredUuid("recipeId")));
  }

  /** The Recipe; {@code recipe.not_found} when there is none. */
  RecipeView view(UUID recipeId) {
    return recipes
        .byId(recipeId)
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    ToolErrors.RECIPE_NOT_FOUND,
                    Map.of("recipeId", recipeId.toString())));
  }

  /** The Recipe as {@code get_recipe} answers it. */
  Map<String, Object> answer(RecipeView recipe) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", recipe.id().toString());
    answer.put("name", recipe.name());
    answer.put("favourite", recipe.favourite());
    answer.put("minutes", recipe.minutes());
    answer.put("servings", recipe.servings());
    answer.put("ingredients", recipe.ingredients().stream().map(RecipeReads::ingredient).toList());
    answer.put("steps", recipe.steps());
    answer.put("source", recipe.source());
    answer.put("note", recipe.note());
    answer.put("makeAhead", recipe.makeAhead());
    answer.put("kcal", recipe.kcal());
    answer.put("protein", recipe.protein());
    answer.put("hasCover", recipe.hasCover());
    answer.put("created", LocalMoment.of(recipe.createdAt()));
    answer.put("url", urls.recipe(recipe.id()));
    return answer;
  }

  private Map<String, Object> summary(RecipeView recipe) {
    Map<String, Object> answer = answer(recipe);
    // The parts that make a Recipe long; get_recipe has them.
    answer.remove("ingredients");
    answer.remove("steps");
    answer.remove("note");
    return answer;
  }

  private static Map<String, Object> ingredient(IngredientView ingredient) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("name", ingredient.name());
    answer.put("amount", ingredient.amount());
    answer.put("unit", ingredient.unit());
    answer.put("remark", ingredient.remark());
    return answer;
  }

  /** Whether the Recipe's name, or an Ingredient's, contains the text, by {@link #key}. */
  private static boolean contains(RecipeView recipe, String text) {
    return Stream.concat(
            Stream.of(recipe.name()), recipe.ingredients().stream().map(IngredientView::name))
        .anyMatch(name -> key(name).contains(key(text)));
  }

  /** The web app's {@code ingredientKey}: no case, no spaces around, ё as е. */
  private static String key(String name) {
    return Normalizer.normalize(name, Normalizer.Form.NFC)
        .strip()
        .toLowerCase(Locale.ROOT)
        .replace('ё', 'е');
  }
}
