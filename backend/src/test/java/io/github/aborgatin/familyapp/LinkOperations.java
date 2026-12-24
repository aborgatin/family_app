package io.github.aborgatin.familyapp;

import java.util.UUID;

/**
 * Test helpers for the {@code links} module's sync tables (#262): the Outbox operations its tests,
 * and those of the modules that read it, push (built with {@link SyncRequests#upsert}).
 */
public final class LinkOperations {

  private LinkOperations() {}

  /** Creates a Folder: {@code PRIVATE} or {@code SHARED}. */
  public static String folder(UUID id, String name, String visibility) {
    return SyncRequests.upsert(
        "folder", id, "{\"name\":\"%s\",\"visibility\":\"%s\"}".formatted(name, visibility));
  }

  /** Makes the Folder {@code PRIVATE} or {@code SHARED}. */
  public static String folderVisibility(UUID id, String visibility) {
    return SyncRequests.upsert("folder", id, "{\"visibility\":\"%s\"}".formatted(visibility));
  }

  /** Saves a Link with this address, and nothing else, into the Folder. */
  public static String link(UUID id, UUID folderId, String address) {
    return SyncRequests.upsert(
        "link", id, "{\"folderId\":\"%s\",\"address\":\"%s\"}".formatted(folderId, address));
  }

  /** Pushes this address for a Link that is there. */
  public static String address(UUID id, String address) {
    return SyncRequests.upsert("link", id, "{\"address\":\"%s\"}".formatted(address));
  }

  /** Moves the Link to the Folder. */
  public static String move(UUID id, UUID folderId) {
    return SyncRequests.upsert("link", id, "{\"folderId\":\"%s\"}".formatted(folderId));
  }

  /** Pins the Folder for the pushing Member. */
  public static String folderPin(UUID id, UUID folderId) {
    return SyncRequests.upsert("folder_pin", id, "{\"folderId\":\"%s\"}".formatted(folderId));
  }

  /** Mutes the Folder for the pushing Member: a new row of the {@code folder_mute} table (#264). */
  public static String folderMute(UUID id, UUID folderId) {
    return SyncRequests.upsert("folder_mute", id, "{\"folderId\":\"%s\"}".formatted(folderId));
  }

  /** The pushing Member turns the Module «Ссылки» on or off on their Home (a new choice). */
  public static String linksShown(boolean shown) {
    return SyncRequests.upsert(
        "module_choice", UUID.randomUUID(), "{\"module\":\"links\",\"shown\":%s}".formatted(shown));
  }
}
