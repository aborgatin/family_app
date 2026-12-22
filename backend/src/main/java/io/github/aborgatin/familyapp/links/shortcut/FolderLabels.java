package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.links.SeenFolder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the Shortcut calls each Folder in its list, and sends back for the chosen one: a list of
 * texts is all «Choose from List» needs. A Folder's label is its name; of Folders with the same
 * name, the name with the Visibility («Кино · личная»); if that still isn't enough, with the start
 * of its id too («Кино · общая · 3f2a»), then all of it. So no two are the same, also when a Folder
 * is really called what another would be shown as. A label holds nothing that depends on the other
 * Folders' order, so one that is gone by the time it comes back names no other Folder.
 */
final class FolderLabels {

  private static final int WHOLE_ID = 3;

  private final Map<String, SeenFolder> byLabel = new LinkedHashMap<>();

  /** The labels of a Member's Folders, in this order. */
  FolderLabels(List<SeenFolder> folders) {
    Map<UUID, Integer> detail = new HashMap<>();
    boolean clash;
    do {
      Map<String, List<SeenFolder>> sharing = new LinkedHashMap<>();
      for (SeenFolder folder : folders) {
        sharing
            .computeIfAbsent(
                label(folder, detail.getOrDefault(folder.id(), 0)), label -> new ArrayList<>())
            .add(folder);
      }
      clash = false;
      for (List<SeenFolder> same : sharing.values()) {
        if (same.size() > 1) {
          for (SeenFolder folder : same) {
            int now = detail.getOrDefault(folder.id(), 0);
            if (now < WHOLE_ID) {
              detail.put(folder.id(), now + 1);
              clash = true;
            }
          }
        }
      }
    } while (clash);
    folders.forEach(
        folder -> byLabel.put(label(folder, detail.getOrDefault(folder.id(), 0)), folder));
  }

  List<String> all() {
    return List.copyOf(byLabel.keySet());
  }

  /** The Folder of this label, or empty when there is none now. */
  Optional<SeenFolder> folder(String label) {
    return Optional.ofNullable(byLabel.get(label));
  }

  private static String label(SeenFolder folder, int detail) {
    String id = folder.id().toString();
    return switch (detail) {
      case 0 -> folder.name();
      case 1 -> ShortcutMessages.withVisibility(folder);
      case 2 -> ShortcutMessages.withVisibility(folder) + " · " + id.substring(0, 4);
      default -> ShortcutMessages.withVisibility(folder) + " · " + id;
    };
  }
}
