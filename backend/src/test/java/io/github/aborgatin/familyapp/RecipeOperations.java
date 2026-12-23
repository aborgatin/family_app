package io.github.aborgatin.familyapp;

import io.github.aborgatin.familyapp.lists.ItemNames;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.util.UUID;

/** Test helpers for the Recipes' sync tables: the Outbox operations several tests push. */
public final class RecipeOperations {

  /** The namespace of the {@code usually_at_home} ids, as the web has it (useUsuallyAtHome.ts). */
  private static final UUID USUALLY_AT_HOME =
      UUID.fromString("5b1f0a52-6c0e-4d0b-9a63-0e6f8f3d2c17");

  private RecipeOperations() {}

  /** Saves a Recipe with only a name (#252). */
  public static String recipe(UUID id, String name) {
    return SyncRequests.upsert("recipe", id, "{\"name\":\"%s\"}".formatted(name));
  }

  /** The id of the Ingredient name's row, the same on every device (#255). */
  public static UUID usuallyAtHomeId(String name) {
    return NameBasedId.of(USUALLY_AT_HOME, ItemNames.key(name));
  }

  /** Sets whether the Family usually has the Ingredient of this name at home (#255). */
  public static String usuallyAtHome(String name, boolean atHome) {
    return usuallyAtHome(usuallyAtHomeId(name), name, atHome);
  }

  /** As {@link #usuallyAtHome(String, boolean)}, under this id. */
  public static String usuallyAtHome(UUID id, String name, boolean atHome) {
    return SyncRequests.upsert(
        "usually_at_home", id, "{\"name\":\"%s\",\"atHome\":%s}".formatted(name, atHome));
  }
}
