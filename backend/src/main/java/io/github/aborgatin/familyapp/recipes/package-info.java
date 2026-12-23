/**
 * The {@code recipes} module (spec #218): Recipes «Рецепты», dishes the Family saved, and what is
 * usually at home, both seen and changed by every Member. It is written by the push and read by the
 * pull ({@code recipe}, {@code usually_at_home}), but for the pictures of the Recipes' covers,
 * uploaded and read through {@code /api/recipes}. Public API, for an Assistant's tools (ticket
 * #254): {@link Recipes} (reading them, and what is usually at home), {@link RecipeCovers} (a cover
 * uploaded another way) and the limits of {@link RecipeFields}. Dependencies: {@code recipes →
 * sync}, {@code recipes → files}, {@code recipes → picture}, {@code recipes → error}, {@code
 * recipes → lists} (the rule for comparing names, and it implements {@code RecipesOfItems}; {@code
 * lists} never depends on this module).
 */
@ApplicationModule(displayName = "Recipes")
package io.github.aborgatin.familyapp.recipes;

import org.springframework.modulith.ApplicationModule;
