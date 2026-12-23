package io.github.aborgatin.familyapp.lists;

import java.util.UUID;

/**
 * What {@code lists} asks about a Recipe an Item is linked to (spec #218): owned here and
 * implemented by the {@code recipes} module, so that {@code lists} does not depend on {@code
 * recipes}.
 */
public interface RecipesOfItems {

  /**
   * Whether the Recipe was there and is deleted, so its links hold no Item. One never heard of is
   * not deleted.
   */
  boolean deleted(UUID recipeId);
}
