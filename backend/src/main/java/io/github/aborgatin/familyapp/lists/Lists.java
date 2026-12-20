package io.github.aborgatin.familyapp.lists;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * What other modules may ask about Lists and Items (spec #104 "Events from lists"; an Assistant's
 * reads, spec #167): read-only, as of the caller's transaction. Deleted Lists and Items are left
 * out everywhere. The reads "as seen by" a Member apply Visibility (A1): another Member's Private
 * List, their Goal lists included, is treated as unknown.
 */
public interface Lists {

  /** The List, or empty when it is unknown or deleted. */
  Optional<ListSummary> find(UUID listId);

  /** Whether the List existed and was deleted (a deleted List stays deleted). */
  boolean deleted(UUID listId);

  /**
   * Those of these Items that still exist, open or Done, by id; unknown and deleted ones left out.
   */
  Map<UUID, ItemSummary> items(Collection<UUID> itemIds);

  /**
   * The open todo items whose due moment is after {@code after} and at or before {@code until},
   * oldest first. The due moment is the Due date at its time, or at {@code morningTime} when it has
   * none, in the installation's time zone (the JVM's default, set by {@code TZ}).
   */
  List<DueItem> dueBetween(Instant after, Instant until, LocalTime morningTime);

  /**
   * The Lists this Member sees, by name (the Russian way, as on Home), Goal lists included (their
   * {@code goalId} is set), with their open and Done counts.
   */
  List<SeenList> seenBy(UUID memberId);

  /**
   * The List and its Items as this Member sees it, Done ones only with {@code includeDone}; {@code
   * list.not_found} for a List that is unknown, deleted, or another Member's Private List.
   */
  ListContents contents(UUID listId, UUID memberId, boolean includeDone);

  /**
   * The open todo items of the Lists this Member sees whose Due date's day is from {@code from}
   * ({@code null}: any day before, overdue ones included) to {@code to}, both included: days as
   * written, not moments (unlike {@link #dueBetween}). By day, on one day those with a time first,
   * by time, then in the order added. Goal lists included.
   */
  List<SeenItem> openDueBetween(UUID memberId, @Nullable LocalDate from, LocalDate to);

  /**
   * The Items of the Lists this Member sees (of this kind, or any for {@code null}; Goal lists
   * included) whose name or Description contains {@code text}, ignoring case; Done ones only with
   * {@code includeDone}. Open ones first, in the order added, then Done ones, the most recently
   * done first.
   */
  List<SeenItem> search(UUID memberId, String text, @Nullable ListKind kind, boolean includeDone);
}
