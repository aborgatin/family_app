package io.github.aborgatin.familyapp.links;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Link that is there, as other modules see it: its Folder now, its Creator, address, the title a
 * Member wrote and the note ({@code null} without one), the title its page has ({@code null} until
 * it is read, or when it gives none), and the Members who see it (those who see its Folder).
 */
public record SavedLink(
    UUID id,
    UUID folderId,
    UUID creatorId,
    String address,
    @Nullable String title,
    @Nullable String pageTitle,
    @Nullable String note,
    Instant createdAt,
    List<UUID> seenBy) {

  /** The longest address, title and note a Link takes, in code points. */
  public static final int MAX_ADDRESS = 4000;

  public static final int MAX_TITLE = 300;
  public static final int MAX_NOTE = 4000;

  /** The title shown: the Members' own, without one the page's; {@code null} without either. */
  @Nullable
  public String shownTitle() {
    return title != null ? title : pageTitle;
  }

  /** What the Link's row is called: the title shown, else its note, else its address. */
  public String shownName() {
    String shownTitle = shownTitle();
    if (shownTitle != null) {
      return shownTitle;
    }
    return note != null ? note : address;
  }
}
