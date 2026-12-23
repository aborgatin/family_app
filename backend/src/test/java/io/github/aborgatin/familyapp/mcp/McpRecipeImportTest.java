package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpMedicalWriteToolsTest.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.recipes.Photos;
import io.modelcontextprotocol.client.McpSyncClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * An Assistant import of Recipes and its undo (spec #218, ticket #254): a chat's worth of them with
 * one {@code importId}, by a Claude connected without «Медкарты».
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryFileStore.Config.class})
class McpRecipeImportTest {

  static final String IMPORT = "telegram-2026";
  static final byte[] PHOTO = Photos.jpeg(60, 40);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired InMemoryFileStore files;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;
  McpSyncClient claude;

  @BeforeEach
  void annasClaude() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.set(Instant.parse("2026-12-20T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    claude = clients.assistantOf(anna);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  static Map<String, Object> recipe(String name, String source) {
    return source == null
        ? arguments("name", name, "importId", IMPORT)
        : arguments("name", name, "source", source, "importId", IMPORT);
  }

  /** The Recipe's id, imported now by Anna's Claude; it must be a new one. */
  String imported(String name) {
    String answer = call(claude, "create_recipe", recipe(name, null));
    assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    return JsonPath.read(answer, "$.recipe.id");
  }

  String uploadUrl(String recipeId, Object... more) {
    Map<String, Object> arguments =
        arguments("recipeId", recipeId, "mimeType", "image/jpeg", "size", PHOTO.length);
    arguments.putAll(arguments(more));
    return JsonPath.read(call(claude, "start_cover_upload", arguments), "$.uploadUrl");
  }

  void coverImported(String recipeId) throws Exception {
    HttpResponse<String> put = McpClients.put(port, uploadUrl(recipeId, "importId", IMPORT), PHOTO);
    assertThat(put.statusCode()).as(put.body()).isEqualTo(201);
  }

  String undone() {
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));
    return call(claude, "undo_import", arguments("importId", IMPORT));
  }

  List<String> names() {
    return JsonPath.read(call(claude, "list_recipes", Map.of()), "$.recipes[*].name");
  }

  void change(Browser device, String recipeId, String fieldsJson) throws Exception {
    SyncRequests.pushApplied(
        device, SyncRequests.upsert("recipe", UUID.fromString(recipeId), fieldsJson));
  }

  @Test
  void aDryRunChecksAndShowsTheRecipeAndWritesNothing() throws Exception {
    Map<String, Object> borsch = recipe("Борщ", "https://example.com/borsch");
    borsch.put("dryRun", true);

    String shown = call(claude, "create_recipe", borsch);
    borsch.put("kcal", -1);
    String refused = error(claude, "create_recipe", borsch);

    assertThat(JsonPath.<Boolean>read(shown, "$.dryRun")).isTrue();
    assertThat(JsonPath.<String>read(shown, "$.recipe.name")).isEqualTo("Борщ");
    assertThat(JsonPath.<Object>read(shown, "$.recipe.id")).isNull();
    assertThat(JsonPath.<Object>read(shown, "$.recipe.url")).isNull();
    assertThat(JsonPath.<String>read(refused, "$.params.errors[0].field")).isEqualTo("kcal");
    assertThat(SyncRequests.changes(boris, "recipe")).isEmpty();
    anna.get("/api/assistants/actions").andExpect(jsonPath("$.actions").isEmpty());
  }

  @Test
  void anImportIsOneRowCountingItsRecipes() throws Exception {
    String borsch = imported("Борщ");
    imported("Плов");
    coverImported(borsch);

    anna.get("/api/assistants/actions")
        .andExpect(jsonPath("$.actions[*].summary").value(contains("Импорт: 2 рецепта")))
        .andExpect(jsonPath("$.actions[*].url").value(contains("https://localhost/recipes")));
  }

  @Test
  void theSameImportAgainAlsoAfterAPartlyFinishedRunMakesNoDuplicates() throws Exception {
    // The first run stopped after two of the three.
    String borsch = imported("Борщ");
    call(claude, "create_recipe", recipe("Плов", "https://example.com/plov"));

    String again = call(claude, "create_recipe", recipe(" борщ ", null));
    String plovAgain = call(claude, "create_recipe", recipe("Плов", " https://example.com/plov "));
    String third = call(claude, "create_recipe", recipe("Рагу", null));

    assertThat(JsonPath.<Boolean>read(again, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(again, "$.recipe.id")).isEqualTo(borsch);
    assertThat(JsonPath.<Boolean>read(plovAgain, "$.existing")).isTrue();
    assertThat(JsonPath.<Boolean>read(third, "$.existing")).isFalse();
    assertThat(names()).containsExactlyInAnyOrder("Борщ", "Плов", "Рагу");
    anna.get("/api/assistants/actions")
        .andExpect(jsonPath("$.actions[*].summary").value(contains("Импорт: 3 рецепта")));
  }

  @Test
  void onlyTheSameNameAndSourceInTheSameImportIsAlreadyThere() throws Exception {
    imported("Борщ");

    String otherSource = call(claude, "create_recipe", recipe("Борщ", "https://example.com/b"));
    String otherImport =
        call(claude, "create_recipe", arguments("name", "Борщ", "importId", "book"));
    String noImport = call(claude, "create_recipe", arguments("name", "Борщ"));

    for (String answer : List.of(otherSource, otherImport, noImport)) {
      assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    }
    assertThat(names()).hasSize(4);
  }

  @Test
  void aRecipeDeletedSinceIsNotAlreadyThere() throws Exception {
    String borsch = imported("Борщ");
    SyncRequests.pushApplied(boris, SyncRequests.delete("recipe", UUID.fromString(borsch)));

    assertThat(imported("Борщ")).isNotEqualTo(borsch);
    assertThat(names()).containsExactly("Борщ");
  }

  @Test
  void undoTakesBackTheImportsRecipesWithTheirCoversOnBothMembersDevices() throws Exception {
    String own = JsonPath.read(call(claude, "create_recipe", Map.of("name", "Чай")), "$.recipe.id");
    String borsch = imported("Борщ");
    coverImported(borsch);
    coverImported(borsch);
    String plov = imported("Плов");
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    String undone = undone();

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(2);
    assertThat(JsonPath.<List<Object>>read(undone, "$.kept")).isEmpty();
    assertThat(files.keys()).isEmpty();
    for (Browser device : List.of(anna, boris)) {
      for (String recipe : List.of(borsch, plov)) {
        assertThat(SyncRequests.change(device, before, "recipe", UUID.fromString(recipe)))
            .containsEntry("deleted", true);
      }
    }
    assertThat(SyncRequests.change(boris, before, "recipe", UUID.fromString(own))).isNull();
    anna.get("/api/assistants/actions")
        .andExpect(jsonPath("$.actions[0].summary").value("Отмена импорта: удалено 2, оставлено 0"))
        .andExpect(jsonPath("$.actions[0].url").value("https://localhost/recipes"));
    imported("Борщ"); // undone, so not already there
  }

  @Test
  void aRecipeChangedSinceIsKeptAndNamed() throws Exception {
    String borsch = imported("Борщ");
    String plov = imported("Плов");
    String ragu = imported("Рагу");
    imported("Сырники");
    // Changed before its cover came, by the Member after it, and by a cover from the app.
    change(boris, borsch, "{\"note\":\"Вкусно\"}");
    coverImported(borsch);
    coverImported(plov);
    change(anna, plov, "{\"favourite\":true}");
    anna.postMultipart(
            "/api/recipes/" + ragu + "/cover",
            Map.of(),
            new MockMultipartFile("file", "a.jpg", "image/jpeg", PHOTO))
        .andExpect(status().isCreated());

    String undone = undone();

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(1);
    assertThat(JsonPath.<List<String>>read(undone, "$.kept[*].name"))
        .containsExactlyInAnyOrder("Борщ", "Плов", "Рагу");
    assertThat(JsonPath.<List<Map<String, Object>>>read(undone, "$.kept[?(@.name=='Борщ')]"))
        .containsExactly(
            Map.of(
                "id",
                borsch,
                "kind",
                "recipe",
                "name",
                "Борщ",
                "reason",
                "changed",
                "url",
                "https://localhost/recipes/" + borsch));
    assertThat(names()).containsExactlyInAnyOrder("Борщ", "Плов", "Рагу");
    assertThat(files.keys()).hasSize(3);
  }

  @Test
  void aCoverIsPartOnlyOfTheImportThatMadeItsRecipe() throws Exception {
    String own = JsonPath.read(call(claude, "create_recipe", Map.of("name", "Чай")), "$.recipe.id");
    imported("Борщ");

    String refused =
        error(
            claude,
            "start_cover_upload",
            arguments("recipeId", own, "mimeType", "image/jpeg", "size", 100, "importId", IMPORT));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<String>read(refused, "$.params.errors[0].field")).isEqualTo("importId");
  }

  @Test
  void anotherMembersOrAssistantsImportIdIsNotFound() throws Exception {
    imported("Борщ");

    McpSyncClient chatGpt =
        clients.writingMedicalOf(anna, "ChatGPT", AssistantConnectionsTest.CHATGPT);
    for (McpSyncClient other : List.of(clients.assistantOf(boris), chatGpt)) {
      String refused = error(other, "undo_import", arguments("importId", IMPORT));
      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("assistant_import.not_found");
      assertThat(JsonPath.<String>read(refused, "$.message")).doesNotContainIgnoringCase("медкарт");
    }
    assertThat(names()).containsExactly("Борщ");
  }

  @Test
  void anImportIsUndoneForSevenDaysAndNotAfter() throws Exception {
    imported("Борщ");
    clock.set(clock.instant().plus(Duration.ofDays(7)));
    assertThat(
            JsonPath.<Integer>read(
                call(claude, "undo_import", arguments("importId", IMPORT)), "$.deleted"))
        .isEqualTo(1);

    imported("Плов");
    clock.set(clock.instant().plus(Duration.ofDays(7)).plusSeconds(1));
    String expired = error(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<String>read(expired, "$.code")).isEqualTo("assistant_import.expired");
    assertThat(JsonPath.<String>read(expired, "$.message"))
        .contains("7 дней")
        .doesNotContainIgnoringCase("медкарт");
    assertThat(names()).containsExactly("Плов");
  }

  @Test
  void anImportWithMedicalRecordsNeedsMedicalWriteToBeUndone() throws Exception {
    McpSyncClient withMedical = clients.writingMedicalOf(anna);
    call(
        withMedical,
        "create_illness",
        arguments("person", "me", "name", "Грипп", "importId", IMPORT));
    imported("Борщ");

    String refused = error(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.scope_required");
    assertThat(JsonPath.<String>read(refused, "$.params.scope")).isEqualTo("medical_write");
    assertThat(names()).containsExactly("Борщ");
    anna.get("/api/assistants/actions")
        .andExpect(jsonPath("$.actions[*].summary").value(contains("Импорт: 1 болезнь, 1 рецепт")));
    assertThat(
            JsonPath.<Integer>read(
                call(withMedical, "undo_import", arguments("importId", IMPORT)), "$.deleted"))
        .isEqualTo(2);
  }
}
