package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.lists.DueItem;
import io.github.aborgatin.familyapp.lists.GoalListGoals;
import io.github.aborgatin.familyapp.lists.ItemSummary;
import io.github.aborgatin.familyapp.lists.ListContents;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.ListSummary;
import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.lists.SeenItem;
import io.github.aborgatin.familyapp.lists.SeenList;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.text.Collator;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The {@link Lists} query API for other modules (spec #104), on the repositories. */
@Service
@Transactional(readOnly = true)
class ListQueries implements Lists {

  /** By name the Russian way («ё» with «е»), ties by id, as the web app's Home (spec #3). */
  private static final Comparator<SeenList> BY_NAME =
      Comparator.comparing(SeenList::name, Collator.getInstance(Locale.forLanguageTag("ru")))
          .thenComparing(SeenList::id);

  /**
   * A Todo list's open Items with a Due date first, by day, on one day those with a time first, by
   * time (the List screen, spec #81).
   */
  private static final Comparator<ItemEntity> BY_DUE_DATE =
      Comparator.comparing(
              (ItemEntity item) -> item.dueDate().day(),
              Comparator.nullsLast(Comparator.naturalOrder()))
          .thenComparing(
              item -> item.dueDate().time(), Comparator.nullsLast(Comparator.naturalOrder()));

  /** In the order added: by the server's created at, ties by id. */
  private static final Comparator<ItemEntity> AS_ADDED =
      Comparator.comparing(ItemEntity::createdAt).thenComparing(ItemEntity::id);

  /** The most recently done first, ties by id (the List screen's «Выполнено»). */
  private static final Comparator<ItemEntity> RECENTLY_DONE =
      Comparator.comparing(ItemEntity::doneAt, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(ItemEntity::id);

  private final ListRepository lists;
  private final ItemRepository items;
  private final CategoryRepository categories;
  private final Members members;
  private final GoalListGoals goals;

  ListQueries(
      ListRepository lists,
      ItemRepository items,
      CategoryRepository categories,
      Members members,
      GoalListGoals goals) {
    this.lists = lists;
    this.items = items;
    this.categories = categories;
    this.members = members;
    this.goals = goals;
  }

  @Override
  public Optional<ListSummary> find(UUID listId) {
    return liveList(listId).map(this::summary);
  }

  @Override
  public boolean deleted(UUID listId) {
    return lists.findById(listId).filter(ListEntity::deleted).isPresent();
  }

  @Override
  public Map<UUID, ItemSummary> items(Collection<UUID> itemIds) {
    return items.findAllById(itemIds).stream()
        .filter(item -> !item.deleted())
        .map(item -> new ItemSummary(item.id(), item.listId(), item.text(), item.assigneeId()))
        .collect(Collectors.toMap(ItemSummary::id, Function.identity()));
  }

  /**
   * {@inheritDoc}
   *
   * <p>An item of a Goal list is left out unless its Goal {@linkplain
   * GoalListGoals#checkpointsRemind checkpoints remind} (spec #151 "Reminders"); its window passes,
   * so it is not sent later.
   */
  @Override
  public List<DueItem> dueBetween(Instant after, Instant until, LocalTime morningTime) {
    ZoneId zone = InstallationTime.zone();
    Map<UUID, Boolean> listReminds = new HashMap<>();
    return items
        .findOpenDueBetween(LocalDate.ofInstant(after, zone), LocalDate.ofInstant(until, zone))
        .stream()
        .map(item -> Map.entry(dueMoment(item.dueDate(), morningTime, zone), item))
        .filter(due -> due.getKey().isAfter(after) && !due.getKey().isAfter(until))
        .filter(due -> listReminds.computeIfAbsent(due.getValue().listId(), this::itemsRemind))
        .sorted(Map.Entry.comparingByKey())
        .map(Map.Entry::getValue)
        .map(
            item ->
                new DueItem(
                    item.id(),
                    item.text(),
                    item.listId(),
                    item.assigneeId(),
                    item.dueDate().day(),
                    item.dueDate().time()))
        .toList();
  }

  @Override
  public List<SeenList> seenBy(UUID memberId) {
    List<ListEntity> seen =
        lists.findByDeletedFalse().stream().filter(list -> list.visibleTo(memberId)).toList();
    Map<UUID, int[]> counts = new HashMap<>();
    for (Object[] row : items.countByListAndDone(seen.stream().map(ListEntity::id).toList())) {
      counts.computeIfAbsent((UUID) row[0], id -> new int[2])[(Boolean) row[1] ? 1 : 0] =
          ((Number) row[2]).intValue();
    }
    return seen.stream()
        .map(
            list -> {
              int[] openAndDone = counts.getOrDefault(list.id(), new int[2]);
              return seen(list, openAndDone[0], openAndDone[1]);
            })
        .sorted(BY_NAME)
        .toList();
  }

  @Override
  public ListContents contents(UUID listId, UUID memberId, boolean includeDone) {
    ListEntity list =
        liveList(listId)
            .filter(found -> found.visibleTo(memberId))
            .orElseThrow(() -> ListEntity.notFound(listId));
    List<ItemEntity> all = items.findByListIdAndDeletedFalse(listId);
    int done = (int) all.stream().filter(ItemEntity::done).count();
    Stream<ItemEntity> open =
        all.stream()
            .filter(item -> !item.done())
            .sorted(list.kind() == ListKind.TODO ? BY_DUE_DATE.thenComparing(AS_ADDED) : AS_ADDED);
    Stream<ItemEntity> doneOnes =
        includeDone ? all.stream().filter(ItemEntity::done).sorted(RECENTLY_DONE) : Stream.empty();
    return new ListContents(
        seen(list, all.size() - done, done),
        list.kind() == ListKind.SHOPPING ? categoriesOf(list) : List.of(),
        Stream.concat(open, doneOnes).map(ListQueries::seen).toList());
  }

  @Override
  public List<SeenItem> openDueBetween(UUID memberId, @Nullable LocalDate from, LocalDate to) {
    List<ItemEntity> due =
        from == null ? items.findOpenDueUntil(to) : items.findOpenDueBetween(from, to);
    return seenOnly(memberId, due).stream()
        .sorted(BY_DUE_DATE.thenComparing(AS_ADDED))
        .map(ListQueries::seen)
        .toList();
  }

  @Override
  public List<SeenItem> search(
      UUID memberId, String text, @Nullable ListKind kind, boolean includeDone) {
    String wanted = text.toLowerCase(Locale.ROOT);
    List<UUID> seen =
        lists.findByDeletedFalse().stream()
            .filter(list -> list.visibleTo(memberId))
            .filter(list -> kind == null || list.kind() == kind)
            .map(ListEntity::id)
            .toList();
    List<ItemEntity> found =
        items.findByListIdInAndDeletedFalse(seen).stream()
            .filter(item -> includeDone || !item.done())
            .filter(item -> contains(item.text(), wanted) || contains(item.description(), wanted))
            .toList();
    return Stream.concat(
            found.stream().filter(item -> !item.done()).sorted(AS_ADDED),
            found.stream().filter(ItemEntity::done).sorted(RECENTLY_DONE))
        .map(ListQueries::seen)
        .toList();
  }

  private static boolean contains(@Nullable String text, String lowerCase) {
    return text != null && text.toLowerCase(Locale.ROOT).contains(lowerCase);
  }

  /** Those of these Items whose List is there and this Member sees. */
  private List<ItemEntity> seenOnly(UUID memberId, List<ItemEntity> found) {
    Set<UUID> seen =
        lists.findAllById(found.stream().map(ItemEntity::listId).distinct().toList()).stream()
            .filter(list -> !list.deleted() && list.visibleTo(memberId))
            .map(ListEntity::id)
            .collect(Collectors.toSet());
    return found.stream().filter(item -> seen.contains(item.listId())).toList();
  }

  /** The Shopping list's Categories by position, ties by id, with the Unnamed one at its place. */
  private List<ListContents.Category> categoriesOf(ListEntity list) {
    record Placed(double position, ListContents.Category category, String tie) {}
    return Stream.concat(
            categories.findByListIdAndDeletedFalse(list.id()).stream()
                .map(
                    category ->
                        new Placed(
                            category.position(),
                            new ListContents.Category(category.id(), category.name()),
                            category.id().toString())),
            Stream.of(
                new Placed(
                    list.unnamedCategoryPosition(), new ListContents.Category(null, null), "")))
        .sorted(Comparator.comparingDouble(Placed::position).thenComparing(Placed::tie))
        .map(Placed::category)
        .toList();
  }

  private SeenList seen(ListEntity list, int open, int done) {
    return new SeenList(
        list.id(),
        list.name(),
        list.kind(),
        list.visibility(),
        list.childId(),
        list.goalId(),
        list.goalId() == null ? null : goals.name(list.goalId()).orElse(null),
        open,
        done);
  }

  private static SeenItem seen(ItemEntity item) {
    DueDate due = item.dueDate();
    return new SeenItem(
        item.id(),
        item.listId(),
        item.text(),
        item.categoryId(),
        item.description(),
        due.day(),
        due.time(),
        item.assigneeId(),
        item.repeat() == null ? null : item.repeat().name(),
        item.done(),
        item.doneById(),
        item.doneAt());
  }

  /** The Due date at its time, or at {@code morningTime} without one, in {@code zone}. */
  private static Instant dueMoment(DueDate dueDate, LocalTime morningTime, ZoneId zone) {
    LocalTime time = dueDate.time() == null ? morningTime : dueDate.time();
    return dueDate.day().atTime(time).atZone(zone).toInstant();
  }

  /**
   * Whether the List's items remind: any List but a Goal list whose Goal's checkpoints don't
   * remind.
   */
  private boolean itemsRemind(UUID listId) {
    return lists
        .findById(listId)
        .map(ListEntity::goalId)
        .map(goals::checkpointsRemind)
        .orElse(true);
  }

  /** The List, unless it is unknown or deleted. */
  private Optional<ListEntity> liveList(UUID listId) {
    return lists.findById(listId).filter(list -> !list.deleted());
  }

  private ListSummary summary(ListEntity list) {
    List<UUID> seenBy =
        list.visibility() == Visibility.PRIVATE
            ? List.of(list.ownerId())
            : members.all().stream().map(MemberSummary::id).toList();
    return new ListSummary(
        list.id(), list.name(), list.kind(), list.visibility(), list.ownerId(), seenBy);
  }
}
