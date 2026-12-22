package io.github.aborgatin.familyapp.links;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Link that is there, as other modules see it: its Folder now, its Creator, address, title and
 * note ({@code null} without one), and the Members who see it (those who see its Folder).
 */
public record SavedLink(
    UUID id,
    UUID folderId,
    UUID creatorId,
    String address,
    @Nullable String title,
    @Nullable String note,
    Instant createdAt,
    List<UUID> seenBy) {

  /** The longest address, title and note a Link takes, in code points. */
  public static final int MAX_ADDRESS = 4000;

  public static final int MAX_TITLE = 300;
  public static final int MAX_NOTE = 4000;

  /** What the Link's row is called: its title, without one its note, without a note its address. */
  public String shownName() {
    if (title != null) {
      return title;
    }
    return note != null ? note : address;
  }
}
