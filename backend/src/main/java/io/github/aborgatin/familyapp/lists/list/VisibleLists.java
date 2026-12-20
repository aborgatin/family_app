package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Privacy (A1) for the tables whose rows belong to a List (Items, Categories): a row is seen and
 * changed only by the Members who may see its List, and another Member's Private List is treated as
 * unknown ({@code list.not_found}). Another Member's Goal list is not even tombstoned in a pull.
 */
@Component
class VisibleLists {

  private final ListRepository lists;

  VisibleLists(ListRepository lists) {
    this.lists = lists;
  }

  /** The List, deleted or not, when this Member may see it; else {@code list.not_found} (A1). */
  ListEntity find(UUID listId, UUID memberId) {
    return lists
        .findById(listId)
        .filter(list -> list.visibleTo(memberId))
        .orElseThrow(() -> ListEntity.notFound(listId));
  }

  /**
   * The pull's rows for these changed rows, by their List: the fields {@code fields} puts for a row
   * the Member may see, a tombstone for one of a List they may not see (a row of an unknown List
   * included), and nothing at all for one of another Member's Goal list ({@link
   * ListEntity#leftOutFor}). Loads the Lists once ({@code findAllById}).
   */
  <R extends SyncedRecord> List<SyncRow> changes(
      UUID memberId,
      List<R> rows,
      Function<R, UUID> listIdOfRow,
      BiConsumer<R, Map<String, Object>> fields) {
    Map<UUID, ListEntity> listsById =
        lists.findAllById(rows.stream().map(listIdOfRow).distinct().toList()).stream()
            .collect(Collectors.toMap(ListEntity::id, Function.identity()));
    Predicate<R> leftOut = row -> leftOutFor(listsById.get(listIdOfRow.apply(row)), memberId);
    Predicate<R> visible = row -> visibleTo(listsById.get(listIdOfRow.apply(row)), memberId);
    return SyncRow.changes(rows.stream().filter(leftOut.negate()).toList(), visible, fields);
  }

  private static boolean leftOutFor(@Nullable ListEntity list, UUID memberId) {
    return list != null && list.leftOutFor(memberId);
  }

  /** A row of an unknown List is not visible. */
  private static boolean visibleTo(@Nullable ListEntity list, UUID memberId) {
    return list != null && list.visibleTo(memberId);
  }
}
