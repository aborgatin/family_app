package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.goals.GoalsOverview;
import io.github.aborgatin.familyapp.goals.GoalsSwitch;
import io.github.aborgatin.familyapp.lists.ItemSummary;
import io.github.aborgatin.familyapp.lists.ListContents;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.lists.SeenItem;
import io.github.aborgatin.familyapp.lists.SeenList;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncLock;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The write tools on Lists (spec #167 "Tools" Write, "Idempotency"): {@code create_list}, {@code
 * add_items} and {@code update_item}. Each call is one {@code sync.Writes} push as the Member,
 * through the calling Assistant, and, when it wrote something, one row of the Assistant actions log
 * in the same transaction. It takes the {@link SyncLock} before it reads, so a retry running at the
 * same time finds what the first call wrote. {@code add_items} and {@code update_item} also write
 * the Member's own Goal lists (the steps of a Goal, which never Repeat), while their Goals switch
 * is on ({@code goals.disabled} otherwise); another Member's Goal list is {@code list.not_found},
 * as their Private list is.
 */
@Component
class ListWrites {

  /** At most this many Items in one {@code add_items} call. */
  static final int MAX_ITEMS = 50;

  private final Members members;
  private final Lists lists;
  private final AssistantWrites writes;
  private final SyncLock lock;
  private final ListReads reads;
  private final AppUrls urls;
  private final GoalsSwitch goalsSwitch;

  ListWrites(
      Members members,
      Lists lists,
      AssistantWrites writes,
      SyncLock lock,
      ListReads reads,
      AppUrls urls,
      GoalsSwitch goalsSwitch) {
    this.members = members;
    this.lists = lists;
    this.writes = writes;
    this.lock = lock;
    this.reads = reads;
    this.urls = urls;
    this.goalsSwitch = goalsSwitch;
  }

  /**
   * {@code create_list(kind, name, visibility?, childId?)}: a List the Member already sees with
   * this kind and name (ignoring case) is returned with {@code existing: true} and nothing is
   * written. Visibility defaults to Private, but to Shared for a Wish list or a Child list, which
   * the app keeps Shared.
   */
  @Transactional
  Map<String, Object> createList(ToolArguments arguments) {
    ListKind kind = arguments.requiredChoice("kind", ListKind.values());
    String name = arguments.requiredText("name");
    UUID childId = arguments.uuid("childId");
    Visibility visibility =
        arguments
            .choice("visibility", Visibility.values())
            .orElse(
                kind == ListKind.WISH || childId != null ? Visibility.SHARED : Visibility.PRIVATE);
    UUID memberId = members.current().id();
    lock.lock();
    Optional<SeenList> existing =
        reads.listsOf(memberId).stream()
            .filter(list -> list.kind() == kind && sameName(list.name(), name))
            .findFirst();
    if (existing.isPresent()) {
      return answer(existing.get(), true);
    }
    UUID listId = UUID.randomUUID();
    Map<String, Object> fields = new HashMap<>();
    fields.put("name", name);
    fields.put("kind", kind.name());
    fields.put("visibility", visibility.name());
    if (childId != null) {
      fields.put("childId", childId.toString());
    }
    List<Outcome> outcomes = writes.push(memberId, List.of(Write.upsert("list", listId, fields)));
    if (outcomes.get(0) == Outcome.IGNORED) {
      // The Child was deleted meanwhile, and their Child lists with them: delete wins.
      throw new ApiException(
          HttpStatus.NOT_FOUND, "list.child_not_found", Map.of("childId", String.valueOf(childId)));
    }
    SeenList created = visible(memberId, listId);
    writes.log(
        memberId,
        "create_list",
        Summaries.created(created.name()),
        Target.list(listId),
        urls.list(listId));
    return answer(created, false);
  }

  /**
   * {@code add_items(listId, items[≤50])}: names already open in the List (trimmed, ignoring case),
   * or twice in the call, are skipped. On a Shopping list {@code category} names an existing
   * Category (ignoring case); an unknown one puts the Item into the Unnamed category and is
   * reported.
   */
  @Transactional
  Map<String, Object> addItems(ToolArguments arguments) {
    UUID listId = arguments.requiredUuid("listId");
    List<ToolArguments> items = arguments.objects("items", MAX_ITEMS);
    UUID memberId = members.current().id();
    lock.lock();
    SeenList list = visible(memberId, listId);
    ListContents contents = lists.contents(listId, memberId, false);
    Set<String> open = new HashSet<>();
    contents.items().forEach(item -> open.add(key(item.name())));
    Map<String, UUID> categories = new HashMap<>();
    contents.categories().stream()
        .filter(category -> category.id() != null && category.name() != null)
        .forEach(category -> categories.putIfAbsent(key(category.name()), category.id()));

    List<Write> toWrite = new ArrayList<>();
    List<Map<String, Object>> added = new ArrayList<>();
    List<String> addedNames = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    List<String> unknownCategories = new ArrayList<>();
    for (ToolArguments item : items) {
      String name = item.requiredText("name");
      if (!open.add(key(name))) {
        skipped.add(name);
        continue;
      }
      UUID itemId = UUID.randomUUID();
      Map<String, Object> fields = new HashMap<>();
      fields.put("listId", listId.toString());
      fields.put("text", name);
      String category = item.optionalText("category");
      if (category != null) {
        UUID categoryId = list.kind() == ListKind.SHOPPING ? categories.get(key(category)) : null;
        if (categoryId == null) {
          unknownCategories.add(category);
        } else {
          fields.put("categoryId", categoryId.toString());
        }
      }
      for (String field : List.of("description", "dueDate", "dueTime", "assigneeId")) {
        if (item.has(field)) {
          fields.put(field, item.raw(field));
        }
      }
      toWrite.add(Write.upsert("item", itemId, fields));
      Map<String, Object> answer = new LinkedHashMap<>();
      answer.put("id", itemId.toString());
      answer.put("name", name);
      answer.put("url", urls.item(listId, itemId));
      added.add(answer);
      addedNames.add(name);
    }
    if (!toWrite.isEmpty()) {
      writes.push(memberId, toWrite);
      writes.log(
          memberId,
          "add_items",
          Summaries.added(list.kind(), addedNames, skipped.size(), nameOf(list)),
          Target.list(listId),
          urls.list(listId));
    }
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "list", Map.of("id", listId.toString(), "name", list.name(), "url", urls.list(listId)));
    answer.put("added", added);
    answer.put("skipped", skipped);
    answer.put("unknownCategories", unknownCategories);
    return answer;
  }

  /**
   * {@code update_item(itemId, done?, dueDate?, dueTime?, assigneeId?, description?)}: only the
   * fields the call carries change, {@code null} clears one. Marking an Item with a Repeat Done
   * makes its next occurrence on the server, as in the app (ADR-0009).
   */
  @Transactional
  Map<String, Object> updateItem(ToolArguments arguments) {
    UUID itemId = arguments.requiredUuid("itemId");
    UUID memberId = members.current().id();
    lock.lock();
    ItemSummary item = lists.items(List.of(itemId)).get(itemId);
    if (item == null) {
      throw new ApiException(
          HttpStatus.NOT_FOUND, ToolErrors.ITEM_NOT_FOUND, Map.of("itemId", itemId.toString()));
    }
    SeenList list = visible(memberId, item.listId());
    Map<String, Object> fields = new HashMap<>();
    for (String field : List.of("done", "dueDate", "dueTime", "assigneeId", "description")) {
      if (arguments.has(field)) {
        fields.put(field, arguments.raw(field));
      }
    }
    if (!fields.isEmpty()) {
      writes.push(memberId, List.of(Write.upsert("item", itemId, fields)));
      // After the push, so a done that isn't a boolean was already rejected.
      Boolean done = fields.get("done") instanceof Boolean value ? value : null;
      writes.log(
          memberId,
          "update_item",
          Summaries.updated(done, item.name(), nameOf(list)),
          Target.item(itemId),
          urls.item(list.id(), itemId));
    }
    SeenItem updated =
        lists.contents(list.id(), memberId, true).items().stream()
            .filter(seen -> seen.id().equals(itemId))
            .findFirst()
            .orElseThrow();
    return Map.of("item", reads.item(updated, reads.memberNames()));
  }

  /**
   * The List as the Member sees it, their own Goal lists included; {@code list.not_found} as in the
   * app otherwise, and {@code goals.disabled} for a Goal list while their Goals switch is off.
   */
  private SeenList visible(UUID memberId, UUID listId) {
    SeenList list =
        lists.seenBy(memberId).stream()
            .filter(seen -> seen.id().equals(listId))
            .findFirst()
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND,
                        ToolErrors.LIST_NOT_FOUND,
                        Map.of("listId", listId.toString())));
    if (list.goalId() != null && !goalsSwitch.isOn(memberId)) {
      throw new ApiException(HttpStatus.CONFLICT, GoalsOverview.DISABLED, Map.of());
    }
    return list;
  }

  /** The List's name as the Member knows it: a Goal list by its Goal's. */
  private static String nameOf(SeenList list) {
    return list.goalName() != null ? list.goalName() : list.name();
  }

  private Map<String, Object> answer(SeenList list, boolean existing) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("list", reads.list(list));
    answer.put("existing", existing);
    return answer;
  }

  private static boolean sameName(String a, String b) {
    return Objects.equals(key(a), key(b));
  }

  /** A name as duplicates are found: trimmed, ignoring case. */
  private static String key(String name) {
    return name.trim().toLowerCase(Locale.ROOT);
  }
}
