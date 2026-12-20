package io.github.aborgatin.familyapp.lists;

import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A List with its Items as one Member sees it ({@link Lists#contents}). The Items are in the List
 * screen's order: open ones first, in the order added, on a Todo list those with a Due date first,
 * soonest on top; then Done ones, the most recently done first. A Shopping list's Categories are in
 * their order, the Unnamed category among them at its place ({@code id} and {@code name} {@code
 * null}); other Lists have none.
 */
public record ListContents(SeenList list, List<Category> categories, List<SeenItem> items) {

  /** A Category of a Shopping list; both {@code null} for its Unnamed category. */
  public record Category(@Nullable UUID id, @Nullable String name) {}
}
