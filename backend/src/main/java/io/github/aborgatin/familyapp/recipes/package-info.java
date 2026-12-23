/**
 * The {@code recipes} module (spec #218): Recipes «Рецепты», dishes the Family saved, seen, changed
 * and deleted by every Member. It is written by the push and read by the pull ({@code recipe}), but
 * for the pictures of its covers, uploaded and read through {@code /api/recipes}. Public API, for
 * an Assistant's tools (ticket #254): {@link Recipes} (reading them), {@link RecipeCovers} (a cover
 * uploaded another way) and the limits of {@link RecipeFields}. Dependencies: {@code recipes →
 * sync}, {@code recipes → files}, {@code recipes → error}.
 */
@ApplicationModule(displayName = "Recipes")
package io.github.aborgatin.familyapp.recipes;

import org.springframework.modulith.ApplicationModule;
