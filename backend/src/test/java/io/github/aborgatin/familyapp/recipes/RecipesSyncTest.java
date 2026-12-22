package io.github.aborgatin.familyapp.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Recipes (spec #218, ticket #252): the {@code recipe} table of the push and pull. A Recipe is the
 * Family's: either Member adds, changes, moves and deletes any of them. Only its name is required.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class RecipesSyncTest {

  static final String RECIPE = "recipe";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;

  @BeforeEach
  void twoMembers() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-10T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  UUID annasRecipe(String fieldsJson) throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(RECIPE, id, fieldsJson));
    return id;
  }

  void change(Browser device, UUID id, String fieldsJson) throws Exception {
    SyncRequests.pushApplied(device, SyncRequests.upsert(RECIPE, id, fieldsJson));
  }

  @Test
  void aRecipeWithOnlyANameIsSavedAndTheOtherMemberPullsIt() throws Exception {
    UUID id = annasRecipe("{\"name\":\" Борщ \"}");

    Map<String, Object> pulled = SyncRequests.fields(boris, RECIPE, id);

    assertThat(pulled)
        .containsEntry("name", "Борщ")
        .containsEntry("favourite", false)
        .containsEntry("minutes", null)
        .containsEntry("servings", null)
        .containsEntry("ingredients", List.of())
        .containsEntry("steps", List.of())
        .containsEntry("source", null)
        .containsEntry("note", null)
        .containsEntry("makeAhead", false)
        .containsEntry("kcal", null)
        .containsEntry("protein", null)
        .containsEntry("coverId", null)
        .containsEntry("createdAt", "2026-12-10T09:30:00Z")
        .hasSize(13);
  }

  @Test
  void aRecipeKeepsEverythingItIsGiven() throws Exception {
    UUID onion = UUID.randomUUID();
    UUID salt = UUID.randomUUID();
    UUID step = UUID.randomUUID();
    UUID id =
        annasRecipe(
            """
            {"name":"Борщ","minutes":90,"servings":4,
             "ingredients":[
               {"id":"%s","name":" Лук ","amount":1.5,"unit":" шт ","remark":" мелко нарезать "},
               {"id":"%s","name":"Соль","amount":null,"unit":" "}],
             "steps":[{"id":"%s","text":" Сварить бульон. "}],
             "source":" https://example.com/borsch ","note":" Бабушкин ","makeAhead":true,
             "kcal":320,"protein":18}
            """
                .formatted(onion, salt, step));

    assertThat(SyncRequests.fields(boris, RECIPE, id))
        .containsEntry("minutes", 90)
        .containsEntry("servings", 4)
        .containsEntry(
            "ingredients",
            List.of(
                ingredient(onion, "Лук", 1.5, "шт", "мелко нарезать"),
                ingredient(salt, "Соль", null, null, null)))
        .containsEntry("steps", List.of(Map.of("id", step.toString(), "text", "Сварить бульон.")))
        .containsEntry("source", "https://example.com/borsch")
        .containsEntry("note", "Бабушкин")
        .containsEntry("makeAhead", true)
        .containsEntry("kcal", 320)
        .containsEntry("protein", 18);
  }

  static Map<String, Object> ingredient(
      UUID id, String name, Double amount, String unit, String remark) {
    Map<String, Object> written = new HashMap<>();
    written.put("id", id.toString());
    written.put("name", name);
    written.put("amount", amount);
    written.put("unit", unit);
    written.put("remark", remark);
    return written;
  }

  @Test
  void eitherMemberMakesARecipeAFavouriteAndTakesItBack() throws Exception {
    UUID id = annasRecipe("{\"name\":\"Борщ\"}");

    change(boris, id, "{\"favourite\":true}");
    assertThat(SyncRequests.fields(anna, RECIPE, id)).containsEntry("favourite", true);

    change(anna, id, "{\"favourite\":false}");
    assertThat(SyncRequests.fields(boris, RECIPE, id)).containsEntry("favourite", false);
  }

  @Test
  void twoMembersChangingDifferentFieldsKeepBoth() throws Exception {
    UUID id = annasRecipe("{\"name\":\"Борщ\",\"minutes\":60,\"note\":\"Бабушкин\"}");

    change(anna, id, "{\"minutes\":90}");
    change(boris, id, "{\"steps\":[{\"id\":\"%s\",\"text\":\"Варить\"}]}".formatted(id));

    assertThat(SyncRequests.fields(anna, RECIPE, id))
        .containsEntry("minutes", 90)
        .containsEntry("steps", List.of(Map.of("id", id.toString(), "text", "Варить")))
        .containsEntry("note", "Бабушкин")
        .containsEntry("createdAt", "2026-12-10T09:30:00Z");
  }

  @Test
  void anOptionalFieldIsClearedWithNull() throws Exception {
    UUID id = annasRecipe("{\"name\":\"Борщ\",\"minutes\":60,\"note\":\"Бабушкин\",\"kcal\":300}");

    change(boris, id, "{\"minutes\":null,\"note\":null,\"kcal\":null}");

    assertThat(SyncRequests.fields(anna, RECIPE, id))
        .containsEntry("minutes", null)
        .containsEntry("note", null)
        .containsEntry("kcal", null);
  }

  @Test
  void eitherMemberDeletesARecipeAndDeleteWins() throws Exception {
    UUID id = annasRecipe("{\"name\":\"Борщ\"}");
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(boris, SyncRequests.delete(RECIPE, id));

    assertThat(SyncRequests.change(anna, before, RECIPE, id)).containsEntry("deleted", true);
    SyncRequests.push(
            anna,
            SyncRequests.upsert(RECIPE, id, "{\"name\":\"Щи\"}"),
            SyncRequests.delete(RECIPE, id))
        .andExpect(jsonPath("$.results[*].status").value(contains("ignored", "ignored")));
    assertThat(SyncRequests.fields(anna, RECIPE, id)).isNull();
  }

  /** Asserts that creating a Recipe with these fields is refused, for this field and code. */
  void refused(String fieldsJson, String field, String code) throws Exception {
    SyncRequests.push(anna, SyncRequests.upsert(RECIPE, UUID.randomUUID(), fieldsJson))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors.length()").value(1))
        .andExpect(jsonPath("$.results[0].params.errors[0].field").value(field))
        .andExpect(jsonPath("$.results[0].params.errors[0].code").value(code));
  }

  @Test
  void aRecipeNeedsAName() throws Exception {
    refused("{\"minutes\":30}", "name", "required");
    refused("{\"name\":\" \"}", "name", "required");
    refused("{\"name\":\"%s\"}".formatted("щ".repeat(201)), "name", "too_long");
  }

  /** Every new Recipe lands in «Сохранённые». */
  @Test
  void aRecipeIsNotCreatedAsAFavourite() throws Exception {
    refused("{\"name\":\"Щи\",\"favourite\":true}", "favourite", "value.invalid");
  }

  @Test
  void textsHaveALimit() throws Exception {
    refused(
        "{\"name\":\"Щи\",\"source\":\"%s\"}".formatted("a".repeat(2001)), "source", "too_long");
    refused("{\"name\":\"Щи\",\"note\":\"%s\"}".formatted("a".repeat(4001)), "note", "too_long");
  }

  @ParameterizedTest
  @CsvSource({
    "minutes,0", "minutes,1.5", "minutes,10001", "servings,0", "servings,101", "servings,-1",
    "kcal,-1", "kcal,10001", "protein,-1", "protein,1001", "protein,12.5", "favourite,null"
  })
  void aNumberIsWholeAndWithinReason(String field, String value) throws Exception {
    String code = field.equals("favourite") ? "required" : "value.invalid";
    refused("{\"name\":\"Щи\",\"%s\":%s}".formatted(field, value), field, code);
  }

  static Stream<Arguments> wrongEntries() {
    String id = "\"id\":\"6f1c0c9e-0000-4000-8000-000000000001\"";
    String many =
        Stream.generate(
                () -> "{\"id\":\"" + UUID.randomUUID() + "\",\"name\":\"a\",\"text\":\"a\"}")
            .limit(101)
            .collect(Collectors.joining(",", "[", "]"));
    return Stream.of(
        arguments("ingredients", "null"),
        arguments("ingredients", "\"Лук\""),
        arguments("ingredients", "[\"Лук\"]"),
        arguments("ingredients", "[{\"name\":\"Лук\"}]"),
        arguments("ingredients", "[{\"id\":\"1\",\"name\":\"Лук\"}]"),
        arguments("ingredients", "[{%s,\"name\":\" \"}]".formatted(id)),
        arguments("ingredients", "[{%s,\"name\":\"%s\"}]".formatted(id, "a".repeat(101))),
        arguments("ingredients", "[{%s,\"name\":\"Лук\",\"amount\":0}]".formatted(id)),
        arguments("ingredients", "[{%s,\"name\":\"Лук\",\"amount\":\"2\"}]".formatted(id)),
        arguments("ingredients", "[{%s,\"name\":\"Лук\",\"unit\":3}]".formatted(id)),
        arguments(
            "ingredients", "[{%s,\"name\":\"Лук\",\"unit\":\"%s\"}]".formatted(id, "a".repeat(21))),
        arguments(
            "ingredients",
            "[{%s,\"name\":\"Лук\",\"remark\":\"%s\"}]".formatted(id, "a".repeat(201))),
        arguments(
            "ingredients", "[{%s,\"name\":\"Лук\"},{%s,\"name\":\"Соль\"}]".formatted(id, id)),
        arguments("ingredients", many),
        arguments("steps", "[{%s}]".formatted(id)),
        arguments("steps", "[{%s,\"text\":\"%s\"}]".formatted(id, "a".repeat(4001))),
        arguments("steps", many));
  }

  @ParameterizedTest
  @MethodSource("wrongEntries")
  void aListOfWrongEntriesIsRefusedWhole(String field, String value) throws Exception {
    refused("{\"name\":\"Щи\",\"%s\":%s}".formatted(field, value), field, "value.invalid");
  }

  @Test
  void aRefusedChangeLeavesTheRecipeAsItWas() throws Exception {
    UUID id = annasRecipe("{\"name\":\"Борщ\",\"minutes\":60}");

    SyncRequests.push(boris, SyncRequests.upsert(RECIPE, id, "{\"name\":\"\",\"minutes\":30}"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"));

    assertThat(SyncRequests.fields(anna, RECIPE, id))
        .containsEntry("name", "Борщ")
        .containsEntry("minutes", 60);
  }
}
