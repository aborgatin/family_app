package io.github.aborgatin.familyapp.links;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Link that is there, as other modules see it: its Folder now, its Creator, address ({@code null}
 * for a video from a phone, ticket #267), the title, description and note a Member wrote ({@code
 * null} without one), the title and description its page has ({@code null} until it is read, or
 * when it gives none), and the Members who see it (those who see its Folder).
 */
public record SavedLink(
    UUID id,
    UUID folderId,
    UUID creatorId,
    @Nullable String address,
    @Nullable String title,
    @Nullable String pageTitle,
    @Nullable String description,
    @Nullable String pageDescription,
    @Nullable String note,
    Instant createdAt,
    List<UUID> seenBy) {

  /** The longest address, title, note and description a Link takes, in code points. */
  public static final int MAX_ADDRESS = 4000;

  public static final int MAX_TITLE = 300;
  public static final int MAX_NOTE = 4000;
  public static final int MAX_DESCRIPTION = 4000;

  /** The title of a Link without an address that has none of the Members' own. */
  private static final String VIDEO = "Видео";

  /**
   * The title shown: the Members' own, without one the page's; for a Link without an address, which
   * has no page, «Видео». {@code null} without any.
   */
  @Nullable
  public String shownTitle() {
    if (title != null) {
      return title;
    }
    return address == null ? VIDEO : pageTitle;
  }

  /** The description shown: the Members' own, without one the page's; {@code null} without any. */
  @Nullable
  public String shownDescription() {
    return description != null ? description : pageDescription;
  }

  /**
   * What to keep as the Members' own title or description when they write {@code text}: {@code
   * null}, none, when it is what the page says anyway, so that the page's goes on showing.
   */
  @Nullable
  public static String ownText(@Nullable String text, @Nullable String pageText) {
    return Objects.equals(text, pageText) ? null : text;
  }

  /** What the Link's row is called: the title shown, else its note, else its address. */
  public String shownName() {
    String shownTitle = shownTitle();
    if (shownTitle != null) {
      return shownTitle;
    }
    return note != null ? note : Objects.requireNonNull(address);
  }
}
