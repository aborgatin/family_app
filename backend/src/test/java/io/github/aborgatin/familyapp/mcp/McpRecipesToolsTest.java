package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.callRaw;
import static io.github.aborgatin.familyapp.mcp.McpClients.claudeTokenOf;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpMedicalWriteToolsTest.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.JsonNode;
import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.RuleCases;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.Duration;
import java.time.Instant;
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
 * The Recipes tools (spec #218, ticket #254): {@code list_recipes}, {@code get_recipe}, {@code
 * create_recipe} and {@code update_recipe}, by a Claude connected without «Медкарты».
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpRecipesToolsTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;
  McpSyncClient claude;

  @BeforeEach
  void annasClaude() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-20T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    claude = clients.assistantOf(anna);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  static Map<String, Object> borsch() {
    return arguments(
        "name",
        "Борщ",
        "minutes",
        90,
        "servings",
        4,
        "ingredients",
        List.of(
            Map.of("name", "Лук", "amount", 1.5, "unit", "шт", "remark", "мелко нарезать"),
            Map.of("name", "Соль")),
        "steps",
        List.of("Сварить бульон.", "Добавить свёклу."),
        "source",
        "https://example.com/borsch",
        "note",
        "Бабушкин",
        "makeAhead",
        true,
        "kcal",
        320,
        "protein",
        18);
  }

  /** Creates the Recipe a minute after the one before; its id. */
  String created(Map<String, Object> recipe) {
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    return JsonPath.read(call(claude, "create_recipe", recipe), "$.recipe.id");
  }

  Map<String, Object> onDevices(String recipeId) throws Exception {
    return SyncRequests.fields(boris, "recipe", UUID.fromString(recipeId));
  }

  List<String> listed(Map<String, Object> arguments) {
    return JsonPath.read(call(claude, "list_recipes", arguments), "$.recipes[*].name");
  }

  @Test
  void aCreatedRecipeHasEveryFieldAndReachesTheOtherMember() throws Exception {
    String answer = call(claude, "create_recipe", borsch());

    String id = JsonPath.read(answer, "$.recipe.id");
    assertThat(JsonPath.<String>read(answer, "$.recipe.url"))
        .isEqualTo("https://localhost/recipes/" + id);
    assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    assertThat(onDevices(id))
        .containsEntry("name", "Борщ")
        .containsEntry("favourite", false)
        .containsEntry("minutes", 90)
        .containsEntry("servings", 4)
        .containsEntry("source", "https://example.com/borsch")
        .containsEntry("note", "Бабушкин")
        .containsEntry("makeAhead", true)
        .containsEntry("kcal", 320)
        .containsEntry("protein", 18);
    String read = call(claude, "get_recipe", arguments("recipeId", id));
    assertThat(JsonPath.<Map<String, Object>>read(read, "$"))
        .containsEntry("id", id)
        .containsEntry("name", "Борщ")
        .containsEntry("favourite", false)
        .containsEntry("minutes", 90)
        .containsEntry("servings", 4)
        .containsEntry("steps", List.of("Сварить бульон.", "Добавить свёклу."))
        .containsEntry("source", "https://example.com/borsch")
        .containsEntry("note", "Бабушкин")
        .containsEntry("makeAhead", true)
        .containsEntry("kcal", 320)
        .containsEntry("protein", 18)
        .containsEntry("hasCover", false)
        .containsEntry("url", "https://localhost/recipes/" + id);
    assertThat(JsonPath.<Map<String, Object>>read(read, "$.ingredients[0]"))
        .containsExactly(
            Map.entry("name", "Лук"),
            Map.entry("amount", 1.5),
            Map.entry("unit", "шт"),
            Map.entry("remark", "мелко нарезать"));
    assertThat(JsonPath.<Map<String, Object>>read(read, "$.ingredients[1]"))
        .containsEntry("name", "Соль")
        .containsEntry("amount", null);
  }

  @Test
  void aNameIsEnoughAndANewRecipeIsAlwaysSaved() throws Exception {
    String id = created(arguments("name", "Плов", "favourite", true));

    assertThat(onDevices(id)).containsEntry("name", "Плов").containsEntry("favourite", false);
    assertThat(JsonPath.<String>read(error(claude, "create_recipe", Map.of()), "$.code"))
        .isEqualTo("validation.failed");
  }

  @Test
  void aWrongIngredientIsNamedAndNothingIsCreated() throws Exception {
    String refused =
        error(
            claude,
            "create_recipe",
            arguments(
                "name",
                "Плов",
                "ingredients",
                List.of(Map.of("name", "Рис"), Map.of("amount", 2))));

    assertThat(JsonPath.<String>read(refused, "$.params.errors[0].field"))
        .isEqualTo("ingredients[1].name");
    assertThat(listed(Map.of())).isEmpty();
  }

  @Test
  void updateChangesOnlyTheFieldsGivenAndNullClears() throws Exception {
    String id = created(borsch());
    Map<String, Object> before = onDevices(id);

    callRaw(
        port,
        claudeTokenOf(mvc, anna),
        "update_recipe",
        "{\"recipeId\":\"%s\",\"minutes\":60,\"note\":null,\"steps\":[\"Варить.\"]}".formatted(id));

    Map<String, Object> after = onDevices(id);
    assertThat(after).containsEntry("minutes", 60).containsEntry("note", null);
    assertThat(JsonPath.<List<String>>read(after, "$.steps[*].text")).containsExactly("Варить.");
    for (String kept :
        List.of("name", "favourite", "servings", "ingredients", "source", "makeAhead", "kcal")) {
      assertThat(after).containsEntry(kept, before.get(kept));
    }
  }

  @Test
  void updateMovesARecipeToFavouritesAndBack() throws Exception {
    String id = created(arguments("name", "Плов"));

    call(claude, "update_recipe", arguments("recipeId", id, "favourite", true));
    assertThat(onDevices(id)).containsEntry("favourite", true);
    call(claude, "update_recipe", arguments("recipeId", id, "favourite", true));
    call(claude, "update_recipe", arguments("recipeId", id, "favourite", false));
    assertThat(onDevices(id)).containsEntry("favourite", false);

    // The second «в «Избранные»» changed nothing, so it is no row.
    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[?(@.tool=='update_recipe')].summary")
                .value(
                    org.hamcrest.Matchers.containsInAnyOrder(
                        "Перенёс рецепт «Плов» в «Избранные»",
                        "Вернул рецепт «Плов» в «Сохранённые»")));
  }

  @Test
  void eachWriteIsARowWithTheRecipesLink() throws Exception {
    String id = created(arguments("name", "Плов"));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    String updated = call(claude, "update_recipe", arguments("recipeId", id, "minutes", 80));

    String url = "https://localhost/recipes/" + id;
    assertThat(JsonPath.<String>read(updated, "$.url")).isEqualTo(url);
    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary")
                .value(contains("Изменил рецепт «Плов»", "Добавил рецепт «Плов»")))
        .andExpect(jsonPath("$.actions[*].url").value(contains(url, url)));
  }

  static Stream<Arguments> findsWhatTheAppFinds() {
    return RuleCases.of("shared/cases/recipeSearch.json", "cases");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void findsWhatTheAppFinds(String name, JsonNode rule) {
    RuleCases.of("shared/cases/recipeSearch.json", "recipes")
        .forEach(each -> created(recipe((JsonNode) each.get()[1])));
    Map<String, Object> arguments = new HashMap<>();
    if (rule.has("search")) {
      arguments.put("search", rule.path("search").asText());
    }
    for (String filter : List.of("quick", "makeAhead")) {
      if (rule.has(filter)) {
        arguments.put(filter, rule.path(filter).asBoolean());
      }
    }
    List<String> found = new ArrayList<>();
    rule.path("found").forEach(each -> found.add(each.asText()));

    assertThat(listed(arguments)).containsExactlyElementsOf(found);
  }

  /** What {@code create_recipe} takes to save a Recipe of the case file. */
  private static Map<String, Object> recipe(JsonNode saved) {
    Map<String, Object> recipe = arguments("name", saved.path("name").asText());
    if (saved.has("minutes")) {
      recipe.put("minutes", saved.path("minutes").asInt());
    }
    recipe.put("makeAhead", saved.path("makeAhead").asBoolean());
    List<Map<String, Object>> ingredients = new ArrayList<>();
    saved.path("ingredients").forEach(each -> ingredients.add(Map.of("name", each.asText())));
    recipe.put("ingredients", ingredients);
    return recipe;
  }

  @Test
  void recipesAreListedNewestFirstByTab() throws Exception {
    created(arguments("name", "Борщ"));
    String plov = created(arguments("name", "Плов"));
    created(arguments("name", "Рагу"));
    call(claude, "update_recipe", arguments("recipeId", plov, "favourite", true));

    assertThat(listed(Map.of())).containsExactly("Рагу", "Плов", "Борщ");
    assertThat(listed(arguments("tab", "saved"))).containsExactly("Рагу", "Борщ");
    assertThat(listed(arguments("tab", "favourites"))).containsExactly("Плов");
    assertThat(listed(arguments("tab", "favourites", "search", "борщ"))).isEmpty();
  }

  @Test
  void aDeletedOrUnknownRecipeIsNotFound() throws Exception {
    String id = created(arguments("name", "Плов"));
    SyncRequests.pushApplied(boris, SyncRequests.delete("recipe", UUID.fromString(id)));

    for (String gone : List.of(id, UUID.randomUUID().toString())) {
      for (String tool : List.of("get_recipe", "update_recipe")) {
        String refused = error(claude, tool, arguments("recipeId", gone, "minutes", 5));
        assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("recipe.not_found");
        assertThat(JsonPath.<String>read(refused, "$.message")).contains("list_recipes");
      }
    }
    assertThat(listed(Map.of())).isEmpty();
  }

  @Test
  void theToolsSayWhatAnIngredientIsAndThatKcalAndProteinAreEstimates() throws Exception {
    for (String name : List.of("create_recipe", "update_recipe")) {
      McpSchema.Tool tool =
          claude.listTools().tools().stream()
              .filter(found -> found.name().equals(name))
              .findFirst()
              .orElseThrow();
      Map<String, Object> properties = tool.inputSchema().properties();
      assertThat(JsonPath.<String>read(properties, "$.kcal.description"))
          .contains("estimate", "per serving", "≈");
      assertThat(JsonPath.<String>read(properties, "$.protein.description"))
          .contains("estimate", "per serving", "≈");
      assertThat(
              JsonPath.<String>read(properties, "$.ingredients.items.properties.name.description"))
          .contains("buy", "«Лук»");
    }
  }
}
