/**
 * The {@code recipes} module (spec #218): Recipes «Рецепты», dishes the Family saved, seen, changed
 * and deleted by every Member. It has no public API yet: it is written by the push and read by the
 * pull ({@code recipe}). Dependencies: {@code recipes → sync}, {@code recipes → error}.
 */
@ApplicationModule(displayName = "Recipes")
package io.github.aborgatin.familyapp.recipes;

import org.springframework.modulith.ApplicationModule;
