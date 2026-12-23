package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.lists.ItemNames;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.ShoppingLists;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ShoppingLists} on the repositories. */
@Service
@Transactional(readOnly = true)
class RecipesToShopping implements ShoppingLists {

  /** Of the Items with one name: an open one, else the last added (the web's {@code sameNamed}). */
  private static final Comparator<ItemEntity> TO_ADD_AGAIN =
      Comparator.comparing(ItemEntity::done)
          .thenComparing(ItemEntity::createdAt, Comparator.reverseOrder())
          .thenComparing(ItemEntity::id, Comparator.reverseOrder());

  private final VisibleLists visibleLists;
  private final ItemRepository items;
  private final ItemRecipeRepository links;
  private final ItemHistoryRepository history;
  private final CategoryRepository categories;

  RecipesToShopping(
      VisibleLists visibleLists,
      ItemRepository items,
      ItemRecipeRepository links,
      ItemHistoryRepository history,
      CategoryRepository categories) {
    this.visibleLists = visibleLists;
    this.items = items;
    this.links = links;
    this.history = history;
    this.categories = categories;
  }

  @Override
  public Plan planForRecipe(UUID memberId, UUID listId, UUID recipeId, List<String> names) {
    ListEntity list = visibleLists.find(listId, memberId);
    if (list.deleted()) {
      throw ListEntity.notFound(listId);
    }
    if (list.kind() != ListKind.SHOPPING) {
      FieldErrors errors = new FieldErrors();
      errors.add("listId", FieldErrors.VALUE_INVALID);
      errors.throwIfAny();
    }
    List<ItemEntity> onList = items.findByListIdAndDeletedFalse(listId);
    List<Added> added = new ArrayList<>();
    List<String> alreadyOpen = new ArrayList<>();
    List<Write> writes = new ArrayList<>();
    for (String name : names) {
      Optional<ItemEntity> there =
          onList.stream()
              .filter(item -> ItemNames.key(item.text()).equals(ItemNames.key(name)))
              .min(TO_ADD_AGAIN);
      UUID itemId = there.map(ItemEntity::id).orElseGet(UUID::randomUUID);
      boolean open = there.isPresent() && !there.get().done();
      if (open) {
        alreadyOpen.add(name);
      } else {
        Optional<CategoryEntity> category = lastCategory(listId, name);
        added.add(new Added(itemId, name, category.map(CategoryEntity::name).orElse(null)));
        Map<String, Object> fields = new HashMap<>();
        if (there.isPresent()) {
          fields.put("done", false);
        } else {
          fields.put("listId", listId.toString());
          fields.put("text", name);
        }
        fields.put("categoryId", category.map(found -> found.id().toString()).orElse(null));
        fields.put("typed", false);
        writes.add(Write.upsert("item", itemId, fields));
      }
      if (!open || !linked(itemId, recipeId)) {
        writes.add(
            Write.upsert(
                "item_recipe",
                ItemRecipeEntity.idOf(itemId, recipeId),
                Map.of("itemId", itemId.toString(), "recipeId", recipeId.toString())));
      }
    }
    return new Plan(list.name(), added, alreadyOpen, writes);
  }

  private boolean linked(UUID itemId, UUID recipeId) {
    return links
        .findById(ItemRecipeEntity.idOf(itemId, recipeId))
        .filter(link -> !link.deleted())
        .isPresent();
  }

  /** The Category the name last had in the List; the history forgets a deleted one. */
  private Optional<CategoryEntity> lastCategory(UUID listId, String name) {
    return history
        .findByListIdAndNormalizedName(listId, ItemNames.key(name))
        .filter(row -> !row.deleted())
        .map(ItemHistoryEntity::categoryId)
        .flatMap(categories::findById);
  }
}
