/**
 * The {@code recipes} module (spec #218): Recipes «Рецепты», dishes the Family saved, and what is
 * usually at home, both seen and changed by every Member. It has no public API yet: it is written
 * by the push and read by the pull ({@code recipe}, {@code usually_at_home}). Dependencies: {@code
 * recipes → sync}, {@code recipes → error}, {@code recipes → lists} (the rule for comparing names;
 * {@code lists} never depends on this module).
 */
@ApplicationModule(displayName = "Recipes")
package io.github.aborgatin.familyapp.recipes;

import org.springframework.modulith.ApplicationModule;
