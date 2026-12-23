package io.github.aborgatin.familyapp;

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

  /** Turns Keep bought in place on or off on a List (#147), a partial List upsert. */
  public static String keepBoughtInPlace(UUID listId, boolean keep) {
    return SyncRequests.upsert("list", listId, "{\"keepBoughtInPlace\":%s}".formatted(keep));
  }
}
