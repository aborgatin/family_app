package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.category;
import static io.github.aborgatin.familyapp.ListOperations.done;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.ListOperations.takeBack;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.code;
import static io.github.aborgatin.familyapp.mcp.McpClients.summaries;
import static io.github.aborgatin.familyapp.mcp.McpMedicalWriteToolsTest.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.JsonNode;
import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.RecipeOperations;
import io.github.aborgatin.familyapp.RuleCases;
import io.github.aborgatin.familyapp.SyncRequests;
import io.modelcontextprotocol.client.McpSyncClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@code add_recipe_to_shopping} (spec #218, ticket #256): «В покупки» by an Assistant, on the
 * cases the web's sheet runs too ({@code web/src/shared/cases/toShopping.json}), and what {@code
 * add_items} says about an Item a Recipe put there.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class McpRecipeToShoppingTest {

  private static final String TOOL = "add_recipe_to_shopping";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;
  McpSyncClient claude;
  final UUID groceries = UUID.randomUUID();

  @BeforeEach
  void annasClaude() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    // No Defaults: each test says what is usually at home.
    jdbc.update("DELETE FROM usually_at_home");
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(anna, list(groceries, "Супермаркет", "SHOPPING", "SHARED"));
    claude = clients.assistantOf(anna);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  UUID recipe(String name, List<String> ingredients) {
    String answer =
        call(
            claude,
            "create_recipe",
            Map.of(
                "name",
                name,
                "ingredients",
                ingredients.stream().map(ingredient -> Map.of("name", ingredient)).toList()));
    return UUID.fromString(JsonPath.read(answer, "$.recipe.id"));
  }

  void atHome(String... names) throws Exception {
    for (String name : names) {
      SyncRequests.pushApplied(anna, RecipeOperations.usuallyAtHome(name, true));
    }
  }

  String toShopping(UUID recipe, Object... more) {
    Map<String, Object> all = new HashMap<>(arguments(more));
    all.put("recipeId", recipe.toString());
    all.put("listId", groceries.toString());
    return call(claude, TOOL, all);
  }

  /** The live rows of the table on Boris's device, their id among the fields. */
  List<Map<String, Object>> rows(String table) throws Exception {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (Map<String, Object> change : SyncRequests.changes(boris, table)) {
      Map<String, Object> row = new HashMap<>(SyncRequests.fieldsOf(change));
      row.put("id", change.get("id"));
      rows.add(row);
    }
    return rows;
  }

  List<Object> linkedTo(UUID recipe) throws Exception {
    List<Map<String, Object>> items = rows("item");
    return rows("item_recipe").stream()
        .filter(link -> recipe.toString().equals(link.get("recipeId")))
        .flatMap(link -> items.stream().filter(item -> item.get("id").equals(link.get("itemId"))))
        .map(item -> item.get("text"))
        .toList();
  }

  static Stream<Arguments> cases() {
    return RuleCases.of("shared/cases/toShopping.json", "cases");
  }

  static List<String> texts(JsonNode names) {
    List<String> texts = new ArrayList<>();
    names.forEach(name -> texts.add(name.asText()));
    return texts;
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("cases")
  void takesWhatTheSheetTakes(String name, JsonNode rule) throws Exception {
    Map<String, UUID> categories =
        Map.of("Овощи", UUID.randomUUID(), "Молочное", UUID.randomUUID());
    for (Map.Entry<String, UUID> category : categories.entrySet()) {
      SyncRequests.pushApplied(
          anna, category(category.getValue(), groceries, category.getKey(), 1));
    }
    for (String group : List.of("past", "list")) {
      for (JsonNode item : rule.path(group)) {
        UUID id = UUID.randomUUID();
        UUID category = categories.get(item.path("category").asText());
        SyncRequests.pushApplied(
            anna,
            SyncRequests.upsert(
                "item",
                id,
                "{\"listId\":\"%s\",\"text\":\"%s\",\"categoryId\":%s}"
                    .formatted(
                        groceries,
                        item.path("name").asText(),
                        category == null ? null : "\"" + category + "\"")),
            group.equals("past")
                ? SyncRequests.delete("item", id)
                : done(id, item.path("done").asBoolean()));
      }
    }
    atHome(texts(rule.path("usuallyAtHome")).toArray(String[]::new));
    UUID recipe = recipe("Борщ", texts(rule.path("ingredients")));
    int before = rows("item").size();
    Object[] more =
        rule.has("names") ? new Object[] {"names", texts(rule.path("names"))} : new Object[] {};

    String planned =
        toShopping(recipe, Stream.concat(Stream.of("dryRun", true), Stream.of(more)).toArray());
    assertThat(rows("item")).hasSize(before);
    assertThat(rows("item_recipe")).isEmpty();
    String answer = toShopping(recipe, more);

    List<Map<String, Object>> expected = new ArrayList<>();
    List<String> linked = new ArrayList<>();
    int opened = 0;
    for (JsonNode added : rule.path("added")) {
      Map<String, Object> one = new HashMap<>();
      one.put("name", added.path("name").asText());
      one.put("category", added.has("category") ? added.path("category").asText() : null);
      expected.add(one);
      linked.add(added.path(added.has("opened") ? "opened" : "name").asText());
      opened += added.has("opened") ? 1 : 0;
    }
    for (String result : List.of(planned, answer)) {
      List<Map<String, Object>> added = JsonPath.read(result, "$.added");
      assertThat(added)
          .extracting(item -> item.get("name"), item -> item.get("category"))
          .containsExactlyElementsOf(
              expected.stream()
                  .map(item -> tuple(item.get("name"), item.get("category")))
                  .toList());
      assertThat(JsonPath.<List<String>>read(result, "$.alreadyOpen"))
          .isEqualTo(texts(rule.path("open")));
      assertThat(JsonPath.<List<String>>read(result, "$.usuallyAtHome"))
          .isEqualTo(texts(rule.path("atHome")));
    }
    assertThat(JsonPath.<Boolean>read(planned, "$.dryRun")).isTrue();
    assertThat(JsonPath.<Boolean>read(answer, "$.dryRun")).isFalse();

    assertThat(rows("item")).hasSize(before + expected.size() - opened);
    assertThat(linkedTo(recipe)).hasSize(linked.size() + rule.path("open").size());
    assertThat(linkedTo(recipe)).containsAll(List.<Object>copyOf(linked));
    for (Map<String, Object> added : JsonPath.<List<Map<String, Object>>>read(answer, "$.added")) {
      Map<String, Object> item =
          rows("item").stream()
              .filter(row -> row.get("id").equals(added.get("id")))
              .findFirst()
              .orElseThrow();
      UUID category = added.get("category") == null ? null : categories.get(added.get("category"));
      assertThat(item)
          .containsEntry("typed", false)
          .containsEntry("done", false)
          .containsEntry("description", null)
          .containsEntry("categoryId", category == null ? null : category.toString());
      assertThat(added.get("url"))
          .isEqualTo("https://localhost/lists/" + groceries + "/items/" + added.get("id"));
    }
  }

  @Test
  void namesOfNothingInTheRecipeAreReportedAndTeachNothing() throws Exception {
    atHome("соль");
    List<Map<String, Object>> before = rows("usually_at_home");
    UUID recipe = recipe("Борщ", List.of("Лук", "Соль"));

    String answer = toShopping(recipe, "names", List.of("соль", "Бензин"));

    assertThat(JsonPath.<List<String>>read(answer, "$.added[*].name")).containsExactly("Соль");
    assertThat(JsonPath.<List<String>>read(answer, "$.notInRecipe")).containsExactly("Бензин");
    assertThat(JsonPath.<List<String>>read(answer, "$.usuallyAtHome")).isEmpty();
    assertThat(rows("usually_at_home")).isEqualTo(before);
  }

  @Test
  void isOneActionAndTheChipTakesItBack() throws Exception {
    UUID recipe = recipe("Борщ", List.of("Лук", "Говядина", "Рис"));
    SyncRequests.pushApplied(boris, add(UUID.randomUUID(), groceries, "Рис"));
    toShopping(recipe, "dryRun", true);
    assertThat(summaries(anna)).containsExactly("Добавил рецепт «Борщ»");

    String answer = toShopping(recipe);

    assertThat(summaries(anna))
        .containsExactly(
            "Добавил 2 товара рецепта «Борщ» в «Супермаркет», 1 пропустил",
            "Добавил рецепт «Борщ»");
    assertThat(JsonPath.<String>read(answer, "$.recipe.name")).isEqualTo("Борщ");
    assertThat(JsonPath.<String>read(answer, "$.list.name")).isEqualTo("Супермаркет");
    for (Map<String, Object> link : rows("item_recipe")) {
      SyncRequests.pushApplied(
          anna, takeBack(UUID.fromString(String.valueOf(link.get("itemId"))), recipe));
    }
    assertThat(rows("item")).extracting(item -> item.get("text")).containsExactly("Рис");
  }

  @Test
  void aSecondCallFindsAllOfItThereAndWritesNothing() throws Exception {
    UUID recipe = recipe("Борщ", List.of("Лук"));
    toShopping(recipe);
    int actions = summaries(anna).size();

    String again = toShopping(recipe);

    assertThat(JsonPath.<List<String>>read(again, "$.alreadyOpen")).containsExactly("Лук");
    assertThat(rows("item")).hasSize(1);
    assertThat(summaries(anna)).hasSize(actions);
  }

  @Test
  void whatIsAllThereAlreadyIsOnlyLinkedAndLogged() throws Exception {
    UUID recipe = recipe("Борщ", List.of("Лук"));
    SyncRequests.pushApplied(boris, add(UUID.randomUUID(), groceries, "Лук"));

    toShopping(recipe);

    assertThat(linkedTo(recipe)).containsExactly("Лук");
    assertThat(rows("item").get(0)).containsEntry("typed", true);
    assertThat(summaries(anna).get(0))
        .isEqualTo("Отметил, что товары в «Супермаркет» нужны и для рецепта «Борщ»");
  }

  @Test
  void onlyAShoppingListTheMemberSeesAndARecipeThatIsThere() throws Exception {
    UUID todo = UUID.randomUUID();
    UUID secret = UUID.randomUUID();
    SyncRequests.pushApplied(boris, list(todo, "Дела", "TODO", "SHARED"));
    SyncRequests.pushApplied(boris, list(secret, "Подарки", "SHOPPING", "PRIVATE"));
    UUID recipe = recipe("Борщ", List.of("Лук"));

    assertThat(refusal(recipe, todo)).isEqualTo("validation.failed");
    assertThat(
            code(
                claude,
                TOOL,
                Map.of("recipeId", recipe.toString(), "listId", todo.toString(), "dryRun", true)))
        .isEqualTo("validation.failed");
    assertThat(refusal(recipe, secret)).isEqualTo("list.not_found");
    assertThat(refusal(recipe, UUID.randomUUID())).isEqualTo("list.not_found");
    assertThat(refusal(UUID.randomUUID(), groceries)).isEqualTo("recipe.not_found");
    SyncRequests.pushApplied(anna, SyncRequests.delete("list", groceries));
    assertThat(refusal(recipe, groceries)).isEqualTo("list.not_found");
  }

  @Test
  void anItemAskedForWithAddItemsIsTypedAndStays() throws Exception {
    UUID recipe = recipe("Борщ", List.of("Лук"));
    toShopping(recipe);
    int actions = summaries(anna).size();

    String answer =
        call(
            claude,
            "add_items",
            Map.of("listId", groceries.toString(), "items", List.of(Map.of("name", "лук"))));

    assertThat(JsonPath.<List<String>>read(answer, "$.skipped")).containsExactly("лук");
    assertThat(summaries(anna)).hasSize(actions);
    Map<String, Object> onion = rows("item").get(0);
    assertThat(onion).containsEntry("typed", true);
    SyncRequests.pushApplied(
        anna, takeBack(UUID.fromString(String.valueOf(onion.get("id"))), recipe));
    assertThat(rows("item")).hasSize(1);
  }

  private String refusal(UUID recipe, UUID list) {
    return code(claude, TOOL, Map.of("recipeId", recipe.toString(), "listId", list.toString()));
  }

  @Test
  void anEmptyListOfNamesIsRefusedNotTakenForAll() throws Exception {
    UUID recipe = recipe("Борщ", List.of("Лук"));

    assertThat(
            code(
                claude,
                TOOL,
                Map.of(
                    "recipeId",
                    recipe.toString(),
                    "listId",
                    groceries.toString(),
                    "names",
                    List.of())))
        .isEqualTo("validation.failed");
    assertThat(rows("item")).isEmpty();
  }

  @Test
  void anImportUndoneAndRunAgainCanBeTakenBack() throws Exception {
    Map<String, Object> borsch =
        arguments(
            "name", "Борщ", "importId", "chat", "ingredients", List.of(Map.of("name", "Свёкла")));
    UUID first =
        UUID.fromString(JsonPath.read(call(claude, "create_recipe", borsch), "$.recipe.id"));
    toShopping(first);
    call(claude, "undo_import", arguments("importId", "chat"));
    assertThat(rows("item")).extracting(row -> row.get("text")).containsExactly("Свёкла");
    UUID again =
        UUID.fromString(JsonPath.read(call(claude, "create_recipe", borsch), "$.recipe.id"));
    toShopping(again);
    UUID beet = UUID.fromString(String.valueOf(rows("item").get(0).get("id")));

    SyncRequests.pushApplied(boris, takeBack(beet, again));

    assertThat(rows("item")).isEmpty();
  }
}
