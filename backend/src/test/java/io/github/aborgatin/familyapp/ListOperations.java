package io.github.aborgatin.familyapp;

import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.util.UUID;

/**
 * Test helpers for the Lists' sync tables: the Outbox operations most of their tests push (built
 * with {@link SyncRequests#upsert}).
 */
public final class ListOperations {

  private ListOperations() {}

  /** Creates a List: {@code kind} {@code SHOPPING}/{@code TODO}/{@code WISH}, a Visibility. */
  public static String list(UUID id, String name, String kind, String visibility) {
    return SyncRequests.upsert(
        "list",
        id,
        "{\"name\":\"%s\",\"kind\":\"%s\",\"visibility\":\"%s\"}"
            .formatted(name, kind, visibility));
  }

  /** Adds an open Item with this text to the List. */
  public static String add(UUID id, UUID listId, String text) {
    return SyncRequests.upsert(
        "item", id, "{\"listId\":\"%s\",\"text\":\"%s\"}".formatted(listId, text));
  }

  /** Creates a Category of the List at this position. */
  public static String category(UUID id, UUID listId, String name, double position) {
    return SyncRequests.upsert(
        "category",
        id,
        "{\"listId\":\"%s\",\"name\":\"%s\",\"position\":%s}".formatted(listId, name, position));
  }

  /** Marks the Item Done, or open again. */
  public static String done(UUID id, boolean done) {
    return SyncRequests.upsert("item", id, "{\"done\":%s}".formatted(done));
  }

  /** Mutes the List for the pushing Member: a new row of the {@code mute} table (#111). */
  public static String mute(UUID id, UUID listId) {
    return SyncRequests.upsert("mute", id, "{\"listId\":\"%s\"}".formatted(listId));
  }

  /** Pins the List to Home for the pushing Member: a new row of the {@code pin} table (#214). */
  public static String pin(UUID id, UUID listId) {
    return SyncRequests.upsert("pin", id, "{\"listId\":\"%s\"}".formatted(listId));
  }

  /** Adds an open Item for a Recipe, not typed, with its link to the Recipe (#256). */
  public static String[] addForRecipe(UUID id, UUID listId, String text, UUID recipeId) {
    return new String[] {
      SyncRequests.upsert(
          "item",
          id,
          "{\"listId\":\"%s\",\"text\":\"%s\",\"typed\":false}".formatted(listId, text)),
      forRecipe(id, recipeId)
    };
  }

  /** Links the Item to the Recipe it was added for (#256). */
  public static String forRecipe(UUID itemId, UUID recipeId) {
    return SyncRequests.upsert(
        "item_recipe",
        itemRecipeId(itemId, recipeId),
        "{\"itemId\":\"%s\",\"recipeId\":\"%s\"}".formatted(itemId, recipeId));
  }

  /** × on the Recipe's chip, for this Item: deletes its link, not the Item. */
  public static String takeBack(UUID itemId, UUID recipeId) {
    return SyncRequests.delete("item_recipe", itemRecipeId(itemId, recipeId));
  }

  /** The id of the link, the same on every device: the UUID v5 of the Recipe in the Item's id. */
  public static UUID itemRecipeId(UUID itemId, UUID recipeId) {
    return NameBasedId.of(itemId, recipeId.toString());
  }

  /** A Member asked for the Item's name: typed on a List where it is open already (#256). */
  public static String typed(UUID id) {
    return SyncRequests.upsert("item", id, "{\"typed\":true}");
  }

  /** Takes a Member's own tick off again: the bought Item stays its Recipes' (#256). */
  public static String untick(UUID id) {
    return SyncRequests.upsert("item", id, "{\"done\":false,\"untick\":true}");
  }

  /** Turns Keep bought in place on or off on a List (#147), a partial List upsert. */
  public static String keepBoughtInPlace(UUID listId, boolean keep) {
    return SyncRequests.upsert("list", listId, "{\"keepBoughtInPlace\":%s}".formatted(keep));
  }
}
