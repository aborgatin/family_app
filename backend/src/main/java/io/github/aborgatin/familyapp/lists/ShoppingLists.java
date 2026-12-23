package io.github.aborgatin.familyapp.lists;

import io.github.aborgatin.familyapp.sync.Write;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Putting a Recipe's Ingredients on a Shopping list, by its rules (spec #218, ticket #256), for an
 * Assistant's {@code add_recipe_to_shopping}. The web's sheet «В покупки» has them in {@code
 * useShoppingLists().writes}; both run the cases of {@code web/src/shared/cases/toShopping.json}.
 */
public interface ShoppingLists {

  /**
   * What putting these names on the List for the Recipe comes to; writes nothing. The names compare
   * by {@link ItemNames#key} and are each given once. {@code list.not_found} for a List that is
   * unknown, deleted or another Member's Private one, {@code value.invalid} for one that is no
   * Shopping list.
   */
  Plan planForRecipe(UUID memberId, UUID listId, UUID recipeId, List<String> names);

  /**
   * What it comes to, name by name.
   *
   * @param added the names that come on the List, a bought Item of the name opened again
   * @param alreadyOpen those open there already, which only get their link to the Recipe
   * @param writes what to push for all of it, each Item with its link; empty when nothing changes
   */
  record Plan(String listName, List<Added> added, List<String> alreadyOpen, List<Write> writes) {}

  /** One name, its Item, and the Category it lands in: the last it had there, if any. */
  record Added(UUID itemId, String name, @Nullable String category) {}
}
