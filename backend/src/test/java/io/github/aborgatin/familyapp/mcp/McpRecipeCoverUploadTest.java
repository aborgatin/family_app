package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.RecipeOperations.recipe;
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
import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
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
 * Uploading a Recipe's cover in two steps (spec #218, ticket #254): {@code start_cover_upload} by a
 * Claude connected without «Медкарты», then an HTTP PUT of the photo to its one-time URL, as {@code
 * curl -T} sends it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryFileStore.Config.class})
class McpRecipeCoverUploadTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired InMemoryFileStore files;
  @LocalServerPort int port;

  final UUID borsch = UUID.randomUUID();
  Browser anna;
  Browser boris;
  McpClients clients;
  McpSyncClient claude;

  @BeforeEach
  void annaHasARecipe() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.set(Instant.parse("2026-12-20T09:30:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(anna, recipe(borsch, "Борщ"));
    claude = clients.assistantOf(anna);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void anUploadedPhotoIsTheRecipesCoverAsUploadedInTheApp() throws Exception {
    byte[] photo = Photos.jpeg(4000, 3000);

    HttpResponse<String> put = put(uploadUrl(photo.length), photo);

    assertThat(put.statusCode()).as(put.body()).isEqualTo(201);
    String coverId = JsonPath.read(put.body(), "$.coverId");
    assertThat(JsonPath.<String>read(put.body(), "$.recipeId")).isEqualTo(borsch.toString());
    assertThat(JsonPath.<String>read(put.body(), "$.url"))
        .isEqualTo("https://localhost/recipes/" + borsch);
    assertThat(SyncRequests.fields(boris, "recipe", borsch)).containsEntry("coverId", coverId);
    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
    byte[] shown =
        boris
            .get("/api/recipes/covers/" + coverId)
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(ImageIO.read(new ByteArrayInputStream(shown)).getWidth()).isEqualTo(1280);
    assertThat(
            JsonPath.<Boolean>read(
                call(claude, "get_recipe", arguments("recipeId", borsch.toString())), "$.hasCover"))
        .isTrue();
    anna.get("/api/assistants/actions")
        .andExpect(jsonPath("$.actions[*].summary").value(contains("Загрузил фото рецепта «Борщ»")))
        .andExpect(
            jsonPath("$.actions[*].url").value(contains("https://localhost/recipes/" + borsch)));
  }

  @Test
  void aCoversUrlTakesOneUploadWithinTenMinutes() throws Exception {
    byte[] photo = Photos.jpeg(60, 40);
    String used = uploadUrl(photo.length);
    String late = uploadUrl(photo.length);
    put(used, photo);
    HttpResponse<String> again = put(used, photo);
    clock.set(clock.instant().plus(Duration.ofMinutes(10)));
    HttpResponse<String> tooLate = put(late, photo);

    for (HttpResponse<String> gone : List.of(again, tooLate)) {
      assertThat(gone.statusCode()).isEqualTo(410);
      assertThat(JsonPath.<String>read(gone.body(), "$.code")).isEqualTo("assistant_upload.gone");
    }
    assertThat(files.keys()).hasSize(1);
  }

  @Test
  void aCoversUrlIsOfItsOwnRecipeAndEndsWithTheConnection() throws Exception {
    byte[] photo = Photos.jpeg(60, 40);
    UUID plov = UUID.randomUUID();
    SyncRequests.pushApplied(anna, recipe(plov, "Плов"));
    String used = uploadUrl(photo.length);
    String unused = uploadUrl(photo.length);
    put(used, photo);

    anna.delete("/api/assistants/connections/CLAUDE").andExpect(status().isNoContent());

    HttpResponse<String> ended = put(unused, photo);
    assertThat(ended.statusCode()).isEqualTo(410);
    assertThat(JsonPath.<String>read(ended.body(), "$.code")).isEqualTo("assistant_upload.gone");
    assertThat(files.keys()).hasSize(1);
    assertThat(SyncRequests.fields(boris, "recipe", borsch).get("coverId")).isNotNull();
    assertThat(SyncRequests.fields(boris, "recipe", plov).get("coverId")).isNull();
  }

  @Test
  void whatIsNoPhotoOrIsTooLargeIsRefusedAsInTheApp() throws Exception {
    byte[] text = "Борщ".getBytes(StandardCharsets.UTF_8);
    byte[] photo = Photos.jpeg(60, 40);

    HttpResponse<String> noPhoto = put(uploadUrl(text.length), text);
    HttpResponse<String> larger = put(uploadUrl(photo.length - 1), photo);
    String pdf =
        error(
            claude,
            "start_cover_upload",
            arguments("recipeId", borsch.toString(), "mimeType", "application/pdf", "size", 100));
    String huge =
        error(
            claude,
            "start_cover_upload",
            arguments(
                "recipeId",
                borsch.toString(),
                "mimeType",
                "image/jpeg",
                "size",
                20 * 1024 * 1024 + 1));

    assertThat(noPhoto.statusCode()).isEqualTo(415);
    assertThat(JsonPath.<String>read(noPhoto.body(), "$.code"))
        .isEqualTo("recipe.cover_unsupported_type");
    assertThat(larger.statusCode()).isEqualTo(413);
    assertThat(JsonPath.<String>read(larger.body(), "$.code")).isEqualTo("recipe.cover_too_large");
    assertThat(JsonPath.<String>read(pdf, "$.code")).isEqualTo("recipe.cover_unsupported_type");
    assertThat(JsonPath.<String>read(huge, "$.code")).isEqualTo("recipe.cover_too_large");
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void aSmallFileThatWouldTakeTheServersMemoryOrTimeIsRefusedAsInTheApp() throws Exception {
    for (byte[] trap :
        List.of(Photos.plainPng(1_000_000, 60), Photos.jpegOfScans(2000, 2000, 2000))) {
      HttpResponse<String> refused = put(uploadUrl(trap.length), trap);

      assertThat(refused.statusCode()).isEqualTo(413);
      assertThat(JsonPath.<String>read(refused.body(), "$.code"))
          .isEqualTo("recipe.cover_too_large");
    }
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void aRecipeDeletedMeanwhileOrUnknownTakesNoCover() throws Exception {
    byte[] photo = Photos.jpeg(60, 40);
    String url = uploadUrl(photo.length);
    SyncRequests.pushApplied(boris, SyncRequests.delete("recipe", borsch));

    HttpResponse<String> put = put(url, photo);
    String unknown =
        error(
            claude,
            "start_cover_upload",
            arguments("recipeId", borsch.toString(), "mimeType", "image/jpeg", "size", 100));

    assertThat(put.statusCode()).isEqualTo(404);
    assertThat(JsonPath.<String>read(put.body(), "$.code")).isEqualTo("recipe.not_found");
    assertThat(JsonPath.<String>read(unknown, "$.code")).isEqualTo("recipe.not_found");
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void uploadingToAMedicalCardStillNeedsItsPermission() throws Exception {
    String refused =
        error(
            claude,
            "start_upload",
            arguments("person", "me", "fileName", "a.jpg", "mimeType", "image/jpeg", "size", 100));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.scope_required");
  }

  private String uploadUrl(int size) {
    return JsonPath.read(
        call(
            claude,
            "start_cover_upload",
            arguments("recipeId", borsch.toString(), "mimeType", "image/jpeg", "size", size)),
        "$.uploadUrl");
  }

  private HttpResponse<String> put(String uploadUrl, byte[] file) throws Exception {
    return McpClients.put(port, uploadUrl, file);
  }
}
