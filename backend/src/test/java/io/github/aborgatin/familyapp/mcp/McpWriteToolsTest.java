package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.EventStream;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The write tools on Lists and Child fields (spec #167 "Tools" Write, "Idempotency"; ticket #174)
 * called through the MCP Java SDK's client, as an Assistant calls them: each write goes through the
 * sync push as the Member the Assistant acts as, so the Member's devices pull it like any other.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpWriteToolsTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired ConfigurableApplicationContext app;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final List<McpSyncClient> clients = new ArrayList<>();
  EventStream events;

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    FreshInstallation.removeChildFields(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @AfterEach
  void closeClients() {
    clients.forEach(McpSyncClient::closeGracefully);
    if (events != null) {
      events.close();
    }
  }

  @Test
  void createListMakesAPrivateListOfTheMemberThatOnlyTheyPull() throws Exception {
    String created =
        call(assistantOf(anna), "create_list", Map.of("kind", "todo", "name", " Ремонт "));

    UUID listId = UUID.fromString(JsonPath.read(created, "$.list.id"));
    assertThat(JsonPath.<Map<String, Object>>read(created, "$.list"))
        .containsEntry("name", "Ремонт")
        .containsEntry("kind", "todo")
        .containsEntry("visibility", "private")
        .containsEntry("url", "https://localhost/lists/" + listId);
    assertThat(JsonPath.<Boolean>read(created, "$.existing")).isFalse();
    assertThat(SyncRequests.fields(anna, "list", listId))
        .containsEntry("name", "Ремонт")
        .containsEntry("kind", "TODO")
        .containsEntry("visibility", "PRIVATE")
        .containsEntry("ownerId", SyncRequests.memberId(anna));
    assertThat(SyncRequests.fields(boris, "list", listId)).isNull();
  }

  @Test
  void createListGivesTheListTheMemberAlreadySeesWithThatKindAndName() throws Exception {
    UUID home = UUID.randomUUID();
    SyncRequests.pushApplied(boris, list(home, "Дом", "TODO", "SHARED"));

    String found = call(assistantOf(anna), "create_list", Map.of("kind", "todo", "name", "дом"));

    assertThat(JsonPath.<String>read(found, "$.list.id")).isEqualTo(home.toString());
    assertThat(JsonPath.<Boolean>read(found, "$.existing")).isTrue();
    assertThat(SyncRequests.changes(anna, "list"))
        .extracting(change -> change.get("id"))
        .containsOnlyOnce(home.toString());
  }

  @Test
  void createListPassesTheAppsRulesThrough() throws Exception {
    String refused =
        error(
            assistantOf(anna),
            "create_list",
            Map.of("kind", "wish", "name", "Подарки", "visibility", "private"));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("list.wish_shared_only");
  }

  @Test
  void addItemsPutsEachIntoItsCategoryAndSkipsNamesAlreadyOpen() throws Exception {
    UUID shop = UUID.randomUUID();
    UUID food = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(shop, "Mercadona", "SHOPPING", "SHARED"),
        category(food, shop, "Еда", 1),
        add(UUID.randomUUID(), shop, "Хлеб"));
    McpSyncClient claude = assistantOf(boris);
    Map<String, Object> arguments =
        Map.of(
            "listId",
            shop.toString(),
            "items",
            List.of(
                Map.of("name", "Молоко", "category", "еда"),
                Map.of("name", " хлеб "),
                Map.of("name", "Сыр", "category", "Космос", "description", "твёрдый")));

    String added = call(claude, "add_items", arguments);

    assertThat(JsonPath.<List<String>>read(added, "$.added[*].name"))
        .containsExactly("Молоко", "Сыр");
    assertThat(JsonPath.<List<String>>read(added, "$.skipped")).containsExactly("хлеб");
    assertThat(JsonPath.<List<String>>read(added, "$.unknownCategories")).containsExactly("Космос");
    UUID milk = UUID.fromString(JsonPath.read(added, "$.added[0].id"));
    UUID cheese = UUID.fromString(JsonPath.read(added, "$.added[1].id"));
    assertThat(JsonPath.<String>read(added, "$.added[0].url"))
        .isEqualTo("https://localhost/lists/%s/items/%s".formatted(shop, milk));
    assertThat(SyncRequests.fields(anna, "item", milk))
        .containsEntry("listId", shop.toString())
        .containsEntry("categoryId", food.toString())
        .containsEntry("creatorId", SyncRequests.memberId(boris));
    assertThat(SyncRequests.fields(anna, "item", cheese))
        .containsEntry("categoryId", null)
        .containsEntry("description", "твёрдый");

    String retried = call(claude, "add_items", arguments);

    assertThat(JsonPath.<List<Object>>read(retried, "$.added")).isEmpty();
    assertThat(JsonPath.<List<String>>read(retried, "$.skipped"))
        .containsExactly("Молоко", "хлеб", "Сыр");
    assertThat(SyncRequests.changes(anna, "item")).hasSize(3);
  }

  @Test
  void addItemsSetsTheDueDateTimeAndAssigneeOfTodoItems() throws Exception {
    UUID home = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(home, "Дом", "TODO", "SHARED"));
    String borisId = SyncRequests.memberId(boris);

    String added =
        call(
            assistantOf(anna),
            "add_items",
            Map.of(
                "listId",
                home.toString(),
                "items",
                List.of(
                    Map.of(
                        "name",
                        "Кран",
                        "dueDate",
                        "2026-12-22",
                        "dueTime",
                        "18:30",
                        "assigneeId",
                        borisId))));

    UUID tap = UUID.fromString(JsonPath.read(added, "$.added[0].id"));
    assertThat(SyncRequests.fields(boris, "item", tap))
        .containsEntry("dueDate", "2026-12-22")
        .containsEntry("dueTime", "18:30")
        .containsEntry("assigneeId", borisId);
  }

  @Test
  void addItemsPassesTheAppsRulesThroughAndWritesNoneOfTheItems() throws Exception {
    UUID shop = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(shop, "Mercadona", "SHOPPING", "SHARED"));

    String refused =
        error(
            assistantOf(anna),
            "add_items",
            Map.of(
                "listId",
                shop.toString(),
                "items",
                List.of(
                    Map.of("name", "Молоко"), Map.of("name", "Хлеб", "dueDate", "2026-12-22"))));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("item.list_not_todo");
    assertThat(SyncRequests.changes(anna, "item")).isEmpty();
  }

  @Test
  void addItemsTakesAtMostFiftyItems() throws Exception {
    UUID shop = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(shop, "Mercadona", "SHOPPING", "SHARED"));
    List<Map<String, Object>> many = new ArrayList<>();
    for (int i = 0; i < 51; i++) {
      many.add(Map.of("name", "Товар " + i));
    }

    String refused =
        error(assistantOf(anna), "add_items", Map.of("listId", shop.toString(), "items", many));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<String>read(refused, "$.params.errors[0].field")).isEqualTo("items");
  }

  @Test
  void anotherMembersPrivateListAndTheMembersOwnGoalListAreNotFound() throws Exception {
    UUID mine = UUID.randomUUID();
    UUID mineItem = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, list(mine, "Моё", "TODO", "PRIVATE"), add(mineItem, mine, "Секрет"));
    UUID steps = goalListOf(boris, "Марафон");
    UUID step = UUID.randomUUID();
    SyncRequests.pushApplied(boris, add(step, steps, "Купить кроссовки"));
    boris.putJson("/api/goals/switch", "{\"enabled\":true}");
    McpSyncClient claude = assistantOf(boris);
    Map<String, Object> one = Map.of("name", "Ещё");

    for (UUID listId : List.of(mine, steps)) {
      String refused =
          error(claude, "add_items", Map.of("listId", listId.toString(), "items", List.of(one)));
      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("list.not_found");
    }
    for (UUID itemId : List.of(mineItem, step)) {
      String refused =
          error(claude, "update_item", Map.of("itemId", itemId.toString(), "done", true));
      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("list.not_found");
    }
    String unknown = error(claude, "update_item", Map.of("itemId", UUID.randomUUID().toString()));
    assertThat(JsonPath.<String>read(unknown, "$.code")).isEqualTo("item.not_found");
    assertThat(JsonPath.<String>read(unknown, "$.message"))
        .startsWith("Такой задачи или товара нет");
    assertThat(SyncRequests.fields(anna, "item", mineItem)).containsEntry("done", false);
    assertThat(SyncRequests.fields(boris, "item", step)).containsEntry("done", false);
  }

  @Test
  void updateItemChangesOnlyTheGivenFieldsAndNullClears() throws Exception {
    UUID home = UUID.randomUUID();
    UUID tap = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        SyncRequests.upsert(
            "item",
            tap,
            "{\"listId\":\"%s\",\"text\":\"Кран\",\"description\":\"на кухне\",".formatted(home)
                + "\"dueDate\":\"2026-12-22\",\"dueTime\":\"18:30\"}"));
    String updated =
        McpClients.callRaw(
            port,
            McpClients.claudeTokenOf(mvc, boris),
            "update_item",
            "{\"itemId\":\"%s\",\"dueTime\":null,\"description\":\"в ванной\"}".formatted(tap));

    assertThat(JsonPath.<String>read(updated, "$.item.description")).isEqualTo("в ванной");
    assertThat(SyncRequests.fields(anna, "item", tap))
        .containsEntry("text", "Кран")
        .containsEntry("description", "в ванной")
        .containsEntry("dueDate", "2026-12-22")
        .containsEntry("dueTime", null)
        .containsEntry("done", false);
  }

  @Test
  void updateItemDoneOnARepeatItemMakesTheNextOccurrence() throws Exception {
    UUID home = UUID.randomUUID();
    UUID trash = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        SyncRequests.upsert(
            "item",
            trash,
            "{\"listId\":\"%s\",\"text\":\"Мусор\",\"dueDate\":\"2026-12-20\",".formatted(home)
                + "\"repeat\":\"WEEKLY\"}"));

    String done =
        call(assistantOf(anna), "update_item", Map.of("itemId", trash.toString(), "done", true));

    assertThat(JsonPath.<Object>read(done, "$.item.done")).isNotNull();
    List<Map<String, Object>> items = SyncRequests.changes(anna, "item");
    assertThat(items).hasSize(2);
    assertThat(items)
        .extracting(change -> fieldsOf(change).get("dueDate"))
        .containsExactlyInAnyOrder("2026-12-20", "2026-12-27");
  }

  @Test
  void setChildFieldAddsAValueOnceAndAnswersUnchangedForTheSameOne() throws Exception {
    UUID masha = UUID.randomUUID();
    UUID shoeSize = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        SyncRequests.upsert(
            "child_field",
            shoeSize,
            "{\"name\":\"Размер обуви\",\"valueType\":\"TEXT\",\"position\":1}"));
    McpSyncClient claude = assistantOf(boris);
    Map<String, Object> arguments =
        Map.of("childId", masha.toString(), "fieldId", shoeSize.toString(), "value", "31 ");

    String set = call(claude, "set_child_field", arguments);
    String again = call(claude, "set_child_field", arguments);

    assertThat(JsonPath.<Boolean>read(set, "$.unchanged")).isFalse();
    assertThat(JsonPath.<String>read(set, "$.value")).isEqualTo("31");
    assertThat(JsonPath.<Boolean>read(again, "$.unchanged")).isTrue();
    assertThat(SyncRequests.changes(anna, "child_field_value"))
        .extracting(change -> fieldsOf(change).get("value"))
        .containsExactly("31");
    assertThat(
            JsonPath.<String>read(
                error(
                    claude,
                    "set_child_field",
                    Map.of(
                        "childId",
                        UUID.randomUUID().toString(),
                        "fieldId",
                        shoeSize.toString(),
                        "value",
                        "30")),
                "$.code"))
        .isEqualTo("child.not_found");
  }

  @Test
  void anotherDeviceOfTheFamilyGetsChangedAfterTheWrite() throws Exception {
    UUID shop = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(shop, "Mercadona", "SHOPPING", "SHARED"));
    HttpDevice borisPhone = new HttpDevice().at(app);
    borisPhone.send("GET", "/api/auth/session", null);
    borisPhone.send(
        "POST", "/api/auth/login", "{\"email\":\"boris@example.com\",\"password\":\"boris-pass\"}");
    events = EventStream.open(borisPhone, "/api/sync/events");
    events.nextChanged();

    call(
        assistantOf(anna),
        "add_items",
        Map.of("listId", shop.toString(), "items", List.of(Map.of("name", "Молоко"))));

    long latest = SyncRequests.version(SyncRequests.pull(boris, 0).andExpect(status().isOk()));
    assertThat(events.nextChanged()).isEqualTo("{\"version\":%d}".formatted(latest));
  }

  @Test
  void thereIsNoDeleteTool() throws Exception {
    assertThat(assistantOf(anna).listTools().tools())
        .extracting(tool -> tool.name())
        .noneMatch(name -> name.contains("delete") || name.contains("remove"));
  }

  private McpSyncClient assistantOf(Browser member) throws Exception {
    McpSyncClient client = McpClients.claudeOf(mvc, member, port);
    clients.add(client);
    return client;
  }

  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  private static Map<String, Object> fieldsOf(Map<String, Object> change) {
    return (Map<String, Object>) change.get("fields");
  }

  /** Creates the Member's ACTIVE Goal of this year with its Goal list; returns the list's id. */
  private static UUID goalListOf(Browser member, String goal) throws Exception {
    UUID goalId = UUID.randomUUID();
    UUID listId = UUID.randomUUID();
    SyncRequests.pushApplied(
        member,
        SyncRequests.upsert(
            "goal",
            goalId,
            "{\"year\":2026,\"name\":\"%s\",\"status\":\"ACTIVE\",\"progressKind\":\"NONE\"}"
                .formatted(goal)),
        SyncRequests.upsert(
            "list",
            listId,
            "{\"name\":\"Задачи\",\"kind\":\"TODO\",\"visibility\":\"PRIVATE\","
                + "\"goalId\":\"%s\"}".formatted(goalId)));
    return listId;
  }

  private static String category(UUID id, UUID listId, String name, double position) {
    return SyncRequests.upsert(
        "category",
        id,
        "{\"listId\":\"%s\",\"name\":\"%s\",\"position\":%s}".formatted(listId, name, position));
  }
}
