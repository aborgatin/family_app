package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The {@code item_recipe} table of the sync push and pull (spec #218, ticket #256): which Recipes
 * an Item of a Shopping list was added for. Seen and changed by the Members who may see its List
 * (A1).
 *
 * <p>Deleting a link is × on the Recipe's chip. Only here is it known whether the Item is there for
 * another reason, so the device never deletes the Item itself: an open one, not typed, that this
 * leaves without a link is taken back ({@link ItemEntity#leftByRecipes}). A new link, a typed name
 * or a tick made on another device before it saw the × brings it back, so the order they arrive in
 * doesn't matter.
 */
@Service
class ItemRecipeService implements SyncableTable {

  private final ItemRecipeRepository links;
  private final ItemRepository items;
  private final ItemService itemService;
  private final VisibleLists visibleLists;

  ItemRecipeService(
      ItemRecipeRepository links,
      ItemRepository items,
      ItemService itemService,
      VisibleLists visibleLists) {
    this.links = links;
    this.items = items;
    this.itemService = itemService;
    this.visibleLists = visibleLists;
  }

  @Override
  public String name() {
    return "item_recipe";
  }

  /**
   * An upsert links the Item ({@code itemId}) to the Recipe ({@code recipeId}, any id), both
   * required, under the id of the two ({@link ItemRecipeEntity#idOf}; {@code value.invalid} else),
   * or restores a deleted link; it is ignored for an Item that is unknown or that a Member deleted.
   * A delete removes the link and takes the Item back when nothing else keeps it. An Item of
   * another Member's Private List is {@code list.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<ItemRecipeEntity> existing = links.findById(operation.id());
    if (existing.isPresent()) {
      visibleLists.find(existing.get().listId(), operation.memberId());
    }
    return Outcome.upsertRestores(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<ItemRecipeEntity> existing) {
    FieldErrors errors = new FieldErrors();
    UUID itemId = errors.requiredUuid("itemId", operation.text("itemId"));
    UUID recipeId = errors.requiredUuid("recipeId", operation.text("recipeId"));
    errors.throwIfAny();
    if (!ItemRecipeEntity.idOf(Objects.requireNonNull(itemId), Objects.requireNonNull(recipeId))
        .equals(operation.id())) {
      throwInvalid("itemId");
    }
    Optional<ItemEntity> found = items.findById(itemId);
    if (found.isEmpty()) {
      return Outcome.IGNORED;
    }
    ItemEntity item = found.get();
    ListEntity list = visibleLists.find(item.listId(), operation.memberId());
    if (list.kind() != ListKind.SHOPPING) {
      throwInvalid("itemId");
    }
    if (list.deleted() || (item.deleted() && !item.takenBack())) {
      return Outcome.IGNORED;
    }
    ItemRecipeEntity link = existing.orElseGet(() -> new ItemRecipeEntity(item, recipeId));
    link.restore();
    links.saveAndFlush(link);
    if (item.takenBack()) {
      itemService.bringBack(item);
      items.saveAndFlush(item);
    }
    return Outcome.APPLIED;
  }

  private static void throwInvalid(String field) {
    new FieldErrors().add(field, FieldErrors.VALUE_INVALID).throwIfAny();
  }

  private Outcome delete(ItemRecipeEntity link) {
    link.markDeleted();
    links.saveAndFlush(link);
    items
        .findById(link.itemId())
        .filter(item -> !item.deleted())
        .ifPresent(
            item -> {
              if (!links.existsByItemIdAndDeletedFalse(item.id())) {
                item.leftByRecipes();
                items.saveAndFlush(item);
              }
              if (!item.deleted()) {
                // The device may have taken it off its own copy, not knowing why it stays.
                items.bumpVersion(item.id());
              }
            });
    return Outcome.APPLIED;
  }

  /** Links changed since {@code version}, filtered as Items are ({@link VisibleLists#changes}). */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return visibleLists.changes(
        memberId,
        links.findByVersionGreaterThan(version),
        ItemRecipeEntity::listId,
        (link, fields) -> {
          fields.put("itemId", link.itemId().toString());
          fields.put("recipeId", link.recipeId().toString());
        });
  }
}
