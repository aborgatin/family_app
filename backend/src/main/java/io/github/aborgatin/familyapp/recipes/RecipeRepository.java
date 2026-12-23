package io.github.aborgatin.familyapp.recipes;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Recipes. No delete methods: they are syncable and deletes are soft (S2). */
interface RecipeRepository extends Repository<Recipe, UUID> {

  Recipe saveAndFlush(Recipe recipe);

  /** Including soft-deleted ones. */
  Optional<Recipe> findById(UUID id);

  List<Recipe> findByDeletedFalse();

  boolean existsByIdAndDeletedTrue(UUID id);

  /** Whether a Recipe that is there has this cover. */
  boolean existsByCoverIdAndDeletedFalse(UUID coverId);

  /** Every Recipe written after this Version, deleted ones included (for the pull). */
  List<Recipe> findByVersionGreaterThan(long version);
}
