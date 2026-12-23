package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.lists.RecipesOfItems;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Answers {@code lists} about the Recipes Items are linked to (spec #218). */
@Component
class DeletedRecipes implements RecipesOfItems {

  private final RecipeRepository recipes;

  DeletedRecipes(RecipeRepository recipes) {
    this.recipes = recipes;
  }

  @Override
  public boolean deleted(UUID recipeId) {
    return recipes.existsByIdAndDeletedTrue(recipeId);
  }
}
