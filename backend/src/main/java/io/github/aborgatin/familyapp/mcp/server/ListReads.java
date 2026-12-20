package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.lists.ListContents;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.lists.SeenItem;
import io.github.aborgatin.familyapp.lists.SeenList;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The read tools on Lists (spec #167 "Tools" Read): {@code list_lists}, {@code get_list}, {@code
 * get_upcoming} and {@code search_items}, each as the Member sees them through {@code lists.Lists}.
 * Kinds and Visibility are lower-case codes ({@code shopping}, {@code todo}, {@code wish}; {@code
 * private}, {@code shared}).
 */
@Component
class ListReads {

  /** The Unnamed category's name in the app («Без категории»). */
  private static final String UNNAMED_CATEGORY = "Без категории";

  /** Times as written in the app: {@code HH:mm}. */
  private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

  private final Members members;
  private final Children children;
  private final Lists lists;
  private final AppUrls urls;
  private final GoalsSwitch goalsSwitch;
  private final Clock clock;

  ListReads(
      Members members,
      Children children,
      Lists lists,
      AppUrls urls,
      GoalsSwitch goalsSwitch,
      Clock clock) {
    this.members = members;
    this.children = children;
    this.lists = lists;
    this.urls = urls;
    this.goalsSwitch = goalsSwitch;
    this.clock = clock;
  }

  /** {@code list_lists(kind?)}: Goal lists are left out, as on Home. */
  Map<String, Object> listLists(ToolArguments arguments) {
    Optional<ListKind> kind = arguments.choice("kind", ListKind.values());
    UUID memberId = members.current().id();
    return Map.of(
        "lists",
        listsOf(memberId).stream()
            .filter(list -> kind.isEmpty() || kind.get() == list.kind())
            .map(this::list)
            .toList());
  }

  /** The Lists the Member sees, as an Assistant sees them: Goal lists left out for now. */
  List<SeenList> listsOf(UUID memberId) {
    return lists.seenBy(memberId).stream().filter(list -> list.goalId() == null).toList();
  }

  /**
   * {@code get_list(listId, includeDone?=false)}: a Shopping list's items grouped by Category in
   * its order (empty Categories left out), other Lists' items in one list. The Member's own Goal
   * list is {@code goals.disabled} while their Goals switch is off.
   */
  Map<String, Object> getList(ToolArguments arguments) {
    UUID listId = arguments.requiredUuid("listId");
    boolean includeDone = arguments.flag("includeDone", false);
    UUID memberId = members.current().id();
    ListContents contents = lists.contents(listId, memberId, includeDone);
    if (contents.list().goalId() != null) {
      goalsSwitch.requireOn(memberId);
    }
    Map<UUID, String> names = memberNames();
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("list", list(contents.list()));
    if (contents.list().kind() != ListKind.SHOPPING) {
      answer.put("items", contents.items().stream().map(item -> item(item, names)).toList());
      return answer;
    }
    List<Map<String, Object>> categories = new ArrayList<>();
    for (ListContents.Category category : contents.categories()) {
      List<Map<String, Object>> items =
          contents.items().stream()
              .filter(item -> Objects.equals(item.categoryId(), category.id()))
              .map(item -> item(item, names))
              .toList();
      if (!items.isEmpty()) {
        categories.add(
            Map.of(
                "name",
                category.name() == null ? UNNAMED_CATEGORY : category.name(),
                "items",
                items));
      }
    }
    answer.put("categories", categories);
    return answer;
  }

  /**
   * {@code get_upcoming(days?=7)}: open todo items due up to today + days, overdue ones included,
   * across the Lists the Member sees; Goal lists only while their Goals switch is on, each item
   * marked with its Goal's name.
   */
  Map<String, Object> getUpcoming(ToolArguments arguments) {
    int days = arguments.number("days", 7, 0, 366);
    UUID memberId = members.current().id();
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
    LocalDate until = today.plusDays(days);
    boolean goalsOn = goalsSwitch.isOn(memberId);
    Map<UUID, SeenList> seen = seenLists(memberId, goalsOn);
    Map<UUID, String> names = memberNames();
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("today", today.toString());
    answer.put("until", until.toString());
    answer.put(
        "items",
        lists.openDueBetween(memberId, null, until).stream()
            .filter(item -> seen.containsKey(item.listId()))
            .map(
                item -> {
                  Map<String, Object> due = item(item, names);
                  due.put("overdue", item.dueDate() != null && item.dueDate().isBefore(today));
                  due.putAll(inList(seen.get(item.listId())));
                  return due;
                })
            .toList());
    return answer;
  }

  /**
   * {@code search_items(text, kind?, includeDone?=true, limit?=30)}: items whose name or
   * Description contains the text, ignoring case, across the Lists the Member sees (Goal lists
   * while their Goals switch is on), each with its List.
   */
  Map<String, Object> searchItems(ToolArguments arguments) {
    String text = arguments.requiredText("text");
    Optional<ListKind> kind = arguments.choice("kind", ListKind.values());
    boolean includeDone = arguments.flag("includeDone", true);
    int limit = arguments.number("limit", 30, 1, 200);
    UUID memberId = members.current().id();
    Map<UUID, SeenList> seen = seenLists(memberId, goalsSwitch.isOn(memberId));
    Map<UUID, String> names = memberNames();
    return Map.of(
        "items",
        lists.search(memberId, text, kind.orElse(null), includeDone).stream()
            .filter(item -> seen.containsKey(item.listId()))
            .limit(limit)
            .map(
                item -> {
                  Map<String, Object> found = item(item, names);
                  found.putAll(inList(seen.get(item.listId())));
                  return found;
                })
            .toList());
  }

  /** The Lists the Member sees by id, Goal lists only while their Goals switch is on. */
  private Map<UUID, SeenList> seenLists(UUID memberId, boolean goalsOn) {
    return lists.seenBy(memberId).stream()
        .filter(list -> goalsOn || list.goalId() == null)
        .collect(Collectors.toMap(SeenList::id, list -> list));
  }

  /** The List an item is in, and its Goal's name for a Goal list. */
  private static Map<String, Object> inList(SeenList list) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("list", Map.of("id", list.id().toString(), "name", list.name()));
    answer.put("goal", list.goalName());
    return answer;
  }

  Map<String, Object> item(SeenItem item, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", item.id().toString());
    answer.put("name", item.name());
    answer.put("description", item.description());
    answer.put("dueDate", item.dueDate() == null ? null : item.dueDate().toString());
    answer.put("dueTime", item.dueTime() == null ? null : HH_MM.format(item.dueTime()));
    answer.put("assignee", item.assigneeId() == null ? null : member(item.assigneeId(), names));
    answer.put("repeat", item.repeat() == null ? null : item.repeat().toLowerCase(Locale.ROOT));
    answer.put("done", item.done() ? done(item, names) : null);
    answer.put("url", urls.item(item.listId(), item.id()));
    return answer;
  }

  /** Who marked the Item Done and when, the day and time in the installation's time zone. */
  private static Map<String, Object> done(SeenItem item, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("by", item.doneById() == null ? null : names.get(item.doneById()));
    if (item.doneAt() != null) {
      LocalDateTime at = LocalDateTime.ofInstant(item.doneAt(), ZoneId.systemDefault());
      answer.put("date", at.toLocalDate().toString());
      answer.put("time", HH_MM.format(at));
    }
    return answer;
  }

  private static Map<String, Object> member(UUID memberId, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", memberId.toString());
    answer.put("name", names.get(memberId));
    return answer;
  }

  Map<UUID, String> memberNames() {
    return members.all().stream()
        .collect(Collectors.toMap(MemberSummary::id, MemberSummary::displayName));
  }

  Map<String, Object> list(SeenList list) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", list.id().toString());
    answer.put("name", list.name());
    answer.put("kind", code(list.kind()));
    answer.put("visibility", code(list.visibility()));
    answer.put("child", list.childId() == null ? null : child(list.childId()));
    answer.put("open", list.open());
    answer.put("done", list.done());
    answer.put("url", urls.list(list.id()));
    return answer;
  }

  private Map<String, Object> child(UUID childId) {
    return Map.of("id", childId.toString(), "name", children.name(childId).orElse(""));
  }

  static String code(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }
}
