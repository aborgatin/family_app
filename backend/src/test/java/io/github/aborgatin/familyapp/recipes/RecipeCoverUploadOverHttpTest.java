package io.github.aborgatin.familyapp.recipes;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A cover uploaded on a real port, where the servlet container reads the multipart body and refuses
 * a file over 20 MB itself: still {@code recipe.cover_too_large}, not a Document's code. {@code
 * RecipeCoversTest} covers the rest with MockMvc, which reads no body.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, InMemoryFileStore.Config.class})
class RecipeCoverUploadOverHttpTest {

  @Autowired ConfigurableApplicationContext app;
  @Autowired JdbcTemplate jdbc;

  @Test
  void aFileOver20MbIsRefusedWhileItIsReadAsTooLarge() throws Exception {
    FreshInstallation.reset(jdbc);
    HttpDevice anna = new HttpDevice().at(app);
    anna.send("GET", "/api/auth/session", null);
    anna.send(
        "POST",
        "/api/auth/bootstrap",
        """
        {"email":"anna@example.com","password":"secret123","displayName":"Анна",
         "grammaticalGender":"FEMININE"}
        """);

    HttpResponse<String> response =
        anna.sendFile(
            "/api/recipes/" + UUID.randomUUID() + "/cover",
            Map.of(),
            Arrays.copyOf(Photos.jpeg(60, 40), 20 * 1024 * 1024 + 1));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
    assertThat(JsonPath.<String>read(response.body(), "$.code"))
        .isEqualTo("recipe.cover_too_large");
  }
}
