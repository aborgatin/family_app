package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.done;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.LocalDate;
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
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The read tools (spec #167 "Tools" Read; ticket #173) called through the MCP Java SDK's client, as
 * an Assistant calls them: the family, lists and items, what is due, and a search, each seen as the
 * Member the Assistant acts as.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpReadToolsTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final UUID doneItem = UUID.randomUUID();
  McpClients clients;

  @BeforeEach
  void annaAndBoris() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    FreshInstallation.removeChildFields(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void getFamilyGivesTheAdultsAndEachChildWithTheLatestFieldValues() throws Exception {
    UUID masha = UUID.randomUUID();
    UUID petya = UUID.randomUUID();
    UUID shoeSize = UUID.randomUUID();
    UUID lastVisit = UUID.randomUUID();
    UUID unused = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "child",
            masha,
            "{\"name\":\"Маша\",\"color\":\"coral\",\"birthday\":\"2019-04-12\","
                + "\"avatar\":\"top-knot\"}"),
        SyncRequests.upsert("child", petya, "{\"name\":\"Петя\",\"color\":\"teal\"}"),
        SyncRequests.upsert(
            "child_field",
            lastVisit,
            "{\"name\":\"Последний визит к врачу\",\"valueType\":\"DATE\",\"position\":2}"),
        SyncRequests.upsert(
            "child_field",
            shoeSize,
            "{\"name\":\"Размер обуви\",\"valueType\":\"TEXT\",\"position\":1}"),
        SyncRequests.upsert(
            "child_field",
            unused,
            "{\"name\":\"Группа крови\",\"valueType\":\"TEXT\",\"position\":3}"));
    SyncRequests.pushApplied(anna, value(masha, shoeSize, "30"));
    SyncRequests.pushApplied(
        anna, value(masha, shoeSize, "31"), value(masha, lastVisit, "2026-11-02"));

    String family = call(clients.assistantOf(boris), "get_family", Map.of());

    assertThat(JsonPath.<List<String>>read(family, "$.adults[*].name"))
        .containsExactly("Анна", "Борис");
    assertThat(JsonPath.<List<String>>read(family, "$.children[*].name"))
        .containsExactly("Маша", "Петя");
    assertThat(JsonPath.<Map<String, Object>>read(family, "$.children[0]"))
        .containsEntry("id", masha.toString())
        .containsEntry("birthday", "2019-04-12")
        .containsEntry("age", 7)
        .containsEntry("color", "coral")
        .containsEntry("avatar", "top-knot")
        .containsEntry("url", "https://localhost/children/" + masha);
    assertThat(JsonPath.<List<Map<String, Object>>>read(family, "$.children[0].fields"))
        .containsExactly(
            Map.of("id", shoeSize.toString(), "name", "Размер обуви", "value", "31"),
            Map.of(
                "id",
                lastVisit.toString(),
                "name",
                "Последний визит к врачу",
                "value",
                "2026-11-02"));
    assertThat(JsonPath.<List<String>>read(family, "$.childFields[*].name"))
        .containsExactly("Размер обуви", "Последний визит к врачу", "Группа крови");
    assertThat(JsonPath.<Map<String, Object>>read(family, "$.children[1]"))
        .containsEntry("birthday", null)
        .containsEntry("age", null)
        .containsEntry("avatar", null);
    assertThat(JsonPath.<List<Object>>read(family, "$.children[1].fields")).isEmpty();
  }

  @Test
  void listListsGivesTheListsTheMemberSeesWithTheirCountsButNoGoalLists() throws Exception {
    UUID home = UUID.randomUUID();
    UUID mine = UUID.randomUUID();
    UUID his = UUID.randomUUID();
    UUID masha = UUID.randomUUID();
    UUID gifts = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        list(mine, "Моё", "SHOPPING", "PRIVATE"),
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        SyncRequests.upsert(
            "list",
            gifts,
            "{\"name\":\"Подарки\",\"kind\":\"WISH\",\"visibility\":\"SHARED\","
                + "\"childId\":\"%s\"}".formatted(masha)),
        add(UUID.randomUUID(), home, "Кран"),
        add(UUID.randomUUID(), home, "Лампа"),
        add(doneItem, home, "Мусор"),
        done(doneItem, true));
    goalListOf(anna, "Марафон");
    SyncRequests.pushApplied(boris, list(his, "Гараж", "TODO", "PRIVATE"));

    McpSyncClient claude = clients.assistantOf(anna);
    String lists = call(claude, "list_lists", Map.of());

    assertThat(JsonPath.<List<String>>read(lists, "$.lists[*].name"))
        .containsExactly("Аптека", "Дом", "Моё", "Подарки", "Супермаркет");
    assertThat(JsonPath.<Map<String, Object>>read(lists, "$.lists[1]"))
        .containsEntry("id", home.toString())
        .containsEntry("kind", "todo")
        .containsEntry("visibility", "shared")
        .containsEntry("child", null)
        .containsEntry("open", 2)
        .containsEntry("done", 1)
        .containsEntry("url", "https://localhost/lists/" + home);
    assertThat(JsonPath.<Map<String, Object>>read(lists, "$.lists[2]"))
        .containsEntry("kind", "shopping")
        .containsEntry("visibility", "private");
    assertThat(JsonPath.<Map<String, Object>>read(lists, "$.lists[3].child"))
        .isEqualTo(Map.of("id", masha.toString(), "name", "Маша"));
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "list_lists", Map.of("kind", "todo")), "$.lists[*].name"))
        .containsExactly("Дом");
    assertThat(
            JsonPath.<List<String>>read(
                call(clients.assistantOf(boris), "list_lists", Map.of("kind", "TODO")),
                "$.lists[*].name"))
        .containsExactly("Гараж", "Дом");
  }

  @Test
  void getListGroupsAShoppingListByCategoryInOrderWithDoneItemsOnlyWhenAsked() throws Exception {
    UUID market = UUID.randomUUID();
    UUID vegetables = UUID.randomUUID();
    UUID dairy = UUID.randomUUID();
    UUID cheese = UUID.randomUUID();
    UUID milk = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "list",
            market,
            "{\"name\":\"Рынок\",\"kind\":\"SHOPPING\",\"visibility\":\"SHARED\","
                + "\"unnamedCategoryPosition\":1.5}"),
        category(dairy, market, "Молочное", 2),
        category(vegetables, market, "Овощи", 1),
        item(cheese, market, "\"text\":\"Сыр\",\"categoryId\":\"%s\"".formatted(dairy)),
        item(milk, market, "\"text\":\"Молоко\",\"categoryId\":\"%s\"".formatted(dairy)),
        item(UUID.randomUUID(), market, "\"text\":\"Хлеб\",\"description\":\"чёрный\""),
        item(
            UUID.randomUUID(),
            market,
            "\"text\":\"Морковь\",\"categoryId\":\"%s\"".formatted(vegetables)),
        done(milk, true));
    McpSyncClient claude = clients.assistantOf(boris);

    String open = call(claude, "get_list", Map.of("listId", market.toString()));

    assertThat(JsonPath.<String>read(open, "$.list.name")).isEqualTo("Рынок");
    assertThat(JsonPath.<List<String>>read(open, "$.categories[*].name"))
        .containsExactly("Овощи", "Без категории", "Молочное");
    assertThat(JsonPath.<List<String>>read(open, "$.categories[*].items[*].name"))
        .containsExactly("Морковь", "Хлеб", "Сыр");
    assertThat(JsonPath.<Map<String, Object>>read(open, "$.categories[1].items[0]"))
        .containsEntry("description", "чёрный")
        .containsEntry("done", null);
    assertThat(JsonPath.<String>read(open, "$.categories[2].items[0].url"))
        .isEqualTo("https://localhost/lists/%s/items/%s".formatted(market, cheese));

    String all = call(claude, "get_list", Map.of("listId", market.toString(), "includeDone", true));

    assertThat(JsonPath.<List<String>>read(all, "$.categories[2].items[*].name"))
        .containsExactly("Сыр", "Молоко");
    assertThat(JsonPath.<Map<String, Object>>read(all, "$.categories[2].items[1].done"))
        .isEqualTo(Map.of("by", "Анна", "date", "2026-12-20", "time", "12:00"));
  }

  @Test
  void getListGivesATodoListsItemsWithDueDateAssigneeAndRepeat() throws Exception {
    UUID home = UUID.randomUUID();
    String borisId = SyncRequests.memberId(boris);
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        item(UUID.randomUUID(), home, "\"text\":\"Лампа\""),
        item(
            UUID.randomUUID(),
            home,
            ("\"text\":\"Кран\",\"description\":\"течёт\",\"dueDate\":\"2026-12-22\","
                    + "\"dueTime\":\"18:30\",\"repeat\":\"WEEKLY\",\"assigneeId\":\"%s\"")
                .formatted(borisId)),
        item(doneItem, home, "\"text\":\"Мусор\""),
        done(doneItem, true));

    String todo = call(clients.assistantOf(anna), "get_list", Map.of("listId", home.toString()));

    assertThat(JsonPath.<String>read(todo, "$.list.kind")).isEqualTo("todo");
    assertThat(JsonPath.<List<String>>read(todo, "$.items[*].name"))
        .containsExactly("Кран", "Лампа");
    assertThat(JsonPath.<Map<String, Object>>read(todo, "$.items[0]"))
        .containsEntry("description", "течёт")
        .containsEntry("dueDate", "2026-12-22")
        .containsEntry("dueTime", "18:30")
        .containsEntry("repeat", "weekly")
        .containsEntry("assignee", Map.of("id", borisId, "name", "Борис"));
    assertThat(JsonPath.<Map<String, Object>>read(todo, "$.items[1]"))
        .containsEntry("dueDate", null)
        .containsEntry("dueTime", null)
        .containsEntry("repeat", null)
        .containsEntry("assignee", null);
  }

  @Test
  void anotherMembersPrivateListOrGoalListIsNotFound() throws Exception {
    UUID mine = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, list(mine, "Моё", "SHOPPING", "PRIVATE"), add(UUID.randomUUID(), mine, "Секрет"));
    UUID steps = goalListOf(anna, "Марафон");
    McpSyncClient borisClaude = clients.assistantOf(boris);

    for (UUID hidden : List.of(mine, steps, UUID.randomUUID())) {
      String error = McpClients.error(borisClaude, "get_list", Map.of("listId", hidden.toString()));
      assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("list.not_found");
      assertThat(JsonPath.<String>read(error, "$.params.listId")).isEqualTo(hidden.toString());
    }
  }

  @Test
  void theMembersGoalListIsGoalsDisabledAndUnsearchedWhileGoalsIsOff() throws Exception {
    UUID steps = goalListOf(anna, "Марафон");
    SyncRequests.pushApplied(anna, item(UUID.randomUUID(), steps, "\"text\":\"Пробежка\""));
    McpSyncClient claude = clients.assistantOf(anna);

    String error = McpClients.error(claude, "get_list", Map.of("listId", steps.toString()));
    assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("goals.disabled");
    assertThat(JsonPath.<String>read(error, "$.message"))
        .isEqualTo(McpGoalsToolsTest.DISABLED_MESSAGE);
    assertThat(
            JsonPath.<List<Object>>read(
                call(claude, "search_items", Map.of("text", "пробеж")), "$.items"))
        .isEmpty();

    McpClients.switchGoals(anna, true);

    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "get_list", Map.of("listId", steps.toString())), "$.items[*].name"))
        .containsExactly("Пробежка");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "search_items", Map.of("text", "пробеж")), "$.items[*].name"))
        .containsExactly("Пробежка");
  }

  @Test
  void getUpcomingGivesOpenTodoItemsDueUpToTodayPlusDaysOverdueIncludedSoonestFirst()
      throws Exception {
    UUID home = UUID.randomUUID();
    UUID his = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        item(UUID.randomUUID(), home, due("Ёлка", "2026-12-22", null)),
        item(UUID.randomUUID(), home, due("Кран", "2026-12-22", "18:30")),
        item(UUID.randomUUID(), home, due("Счёт", "2026-12-15", null)),
        item(UUID.randomUUID(), home, due("Отпуск", "2027-01-10", null)),
        item(UUID.randomUUID(), home, "\"text\":\"Когда-нибудь\""),
        item(doneItem, home, due("Готово", "2026-12-21", null)),
        done(doneItem, true));
    SyncRequests.pushApplied(
        boris,
        list(his, "Гараж", "TODO", "PRIVATE"),
        item(UUID.randomUUID(), his, due("Шины", "2026-12-21", null)));
    McpSyncClient claude = clients.assistantOf(anna);

    String week = call(claude, "get_upcoming", Map.of());

    assertThat(JsonPath.<String>read(week, "$.today")).isEqualTo("2026-12-20");
    assertThat(JsonPath.<String>read(week, "$.until")).isEqualTo("2026-12-27");
    assertThat(JsonPath.<List<String>>read(week, "$.items[*].name"))
        .containsExactly("Счёт", "Кран", "Ёлка");
    assertThat(JsonPath.<Map<String, Object>>read(week, "$.items[0]"))
        .containsEntry("dueDate", "2026-12-15")
        .containsEntry("dueTime", null)
        .containsEntry("overdue", true)
        .containsEntry("list", Map.of("id", home.toString(), "name", "Дом"))
        .containsEntry("goal", null);
    assertThat(JsonPath.<Map<String, Object>>read(week, "$.items[1]"))
        .containsEntry("dueDate", "2026-12-22")
        .containsEntry("dueTime", "18:30")
        .containsEntry("overdue", false);
    assertThat(JsonPath.<String>read(week, "$.items[1].url"))
        .startsWith("https://localhost/lists/");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "get_upcoming", Map.of("days", 30)), "$.items[*].name"))
        .containsExactly("Счёт", "Кран", "Ёлка", "Отпуск");
  }

  @Test
  void getUpcomingTakesInTheMembersGoalListsOnlyWhileGoalsIsOn() throws Exception {
    UUID steps = goalListOf(anna, "Марафон");
    SyncRequests.pushApplied(
        anna, item(UUID.randomUUID(), steps, due("Пробежка", "2026-12-23", null)));
    McpSyncClient annaClaude = clients.assistantOf(anna);
    McpSyncClient borisClaude = clients.assistantOf(boris);

    assertThat(JsonPath.<List<Object>>read(call(annaClaude, "get_upcoming", Map.of()), "$.items"))
        .isEmpty();

    anna.putJson("/api/goals/switch", "{\"enabled\":true}").andExpect(status().isOk());
    boris.putJson("/api/goals/switch", "{\"enabled\":true}").andExpect(status().isOk());

    String week = call(annaClaude, "get_upcoming", Map.of());
    assertThat(JsonPath.<List<String>>read(week, "$.items[*].name")).containsExactly("Пробежка");
    assertThat(JsonPath.<String>read(week, "$.items[0].goal")).isEqualTo("Марафон");
    assertThat(JsonPath.<List<Object>>read(call(borisClaude, "get_upcoming", Map.of()), "$.items"))
        .isEmpty();
  }

  @Test
  void searchItemsFindsTheTextInNameOrDescriptionIgnoringCaseInListsTheMemberSees()
      throws Exception {
    UUID home = UUID.randomUUID();
    UUID market = UUID.randomUUID();
    UUID his = UUID.randomUUID();
    UUID bulbs = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(home, "Дом", "TODO", "SHARED"),
        list(market, "Рынок", "SHOPPING", "SHARED"),
        item(UUID.randomUUID(), home, "\"text\":\"Кран\",\"description\":\"Под ЛАМПОЙ\""),
        item(UUID.randomUUID(), home, "\"text\":\"Мусор\""),
        item(bulbs, market, "\"text\":\"лампочки\""),
        done(bulbs, true));
    clock.set(clock.instant().plusSeconds(60));
    SyncRequests.pushApplied(anna, item(UUID.randomUUID(), home, "\"text\":\"Лампа в коридор\""));
    SyncRequests.pushApplied(
        boris, list(his, "Гараж", "TODO", "PRIVATE"), add(UUID.randomUUID(), his, "Лампа"));
    McpSyncClient claude = clients.assistantOf(anna);

    String found = call(claude, "search_items", Map.of("text", " лАмп "));

    assertThat(JsonPath.<List<String>>read(found, "$.items[*].name"))
        .containsExactly("Кран", "Лампа в коридор", "лампочки");
    assertThat(JsonPath.<Map<String, Object>>read(found, "$.items[0].list"))
        .isEqualTo(Map.of("id", home.toString(), "name", "Дом"));
    assertThat(JsonPath.<String>read(found, "$.items[2].done.date")).isEqualTo("2026-12-20");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "search_items", Map.of("text", "ламп", "includeDone", false)),
                "$.items[*].name"))
        .containsExactly("Кран", "Лампа в коридор");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "search_items", Map.of("text", "ламп", "kind", "shopping")),
                "$.items[*].name"))
        .containsExactly("лампочки");
    assertThat(
            JsonPath.<List<String>>read(
                call(claude, "search_items", Map.of("text", "ламп", "limit", 1)),
                "$.items[*].name"))
        .containsExactly("Кран");
  }

  @Test
  void aToolsWrongArgumentIsValidationFailed() throws Exception {
    String error =
        McpClients.error(clients.assistantOf(anna), "get_list", Map.of("listId", "nope"));

    assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<List<String>>read(error, "$.params.errors[*].field"))
        .containsExactly("listId");
  }

  @Test
  void aMemberGets120ToolCallsAMinuteOverAllTheirAssistants() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    McpSyncClient second = clients.assistantOf(anna);
    McpSyncClient borisClaude = clients.assistantOf(boris);
    for (int i = 0; i < 60; i++) {
      call(claude, "whoami", Map.of());
      clock.set(clock.instant().plusMillis(100));
      call(second, "list_lists", Map.of());
    }

    String limited = McpClients.error(second, "whoami", Map.of());

    assertThat(JsonPath.<String>read(limited, "$.code")).isEqualTo("mcp.rate_limited");
    assertThat(JsonPath.<Integer>read(limited, "$.params.retryAfterSeconds")).isEqualTo(54);
    assertThat(JsonPath.<String>read(limited, "$.message"))
        .isEqualTo("Слишком много запросов к приложению. Подождите минуту и попробуйте снова.");
    assertThat(JsonPath.<String>read(McpClients.error(claude, "get_family", Map.of()), "$.code"))
        .isEqualTo("mcp.rate_limited");
    call(borisClaude, "whoami", Map.of());

    clock.set(clock.instant().plusSeconds(54));
    call(claude, "whoami", Map.of());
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

  /** An Item of the List with these more JSON fields. */
  private static String item(UUID id, UUID listId, String fields) {
    return SyncRequests.upsert("item", id, "{\"listId\":\"%s\",%s}".formatted(listId, fields));
  }

  /** The JSON fields of an Item with this text and Due date (and time, or none). */
  private static String due(String text, String day, String time) {
    return "\"text\":\"%s\",\"dueDate\":\"%s\"%s"
        .formatted(text, day, time == null ? "" : ",\"dueTime\":\"%s\"".formatted(time));
  }

  private static String value(UUID child, UUID childField, String value) {
    return SyncRequests.upsert(
        "child_field_value",
        UUID.randomUUID(),
        "{\"childId\":\"%s\",\"childFieldId\":\"%s\",\"value\":\"%s\"}"
            .formatted(child, childField, value));
  }
}
