package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.folderPin;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

/** The Folders the iOS Shortcut «В Семью» offers (spec #235, ticket #266). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class ShortcutFoldersTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  ShortcutPhone phone;
  final UUID cinema = UUID.randomUUID();
  final UUID food = UUID.randomUUID();

  @BeforeEach
  void members() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    phone = ShortcutPhone.of(mvc, anna);
  }

  @Test
  void theFoldersOfTheMemberByNameTheLastUsedFirst() throws Exception {
    pushApplied(
        anna,
        folder(cinema, "Кино", "SHARED"),
        folder(food, "Еда", "SHARED"),
        folderPin(UUID.randomUUID(), cinema));
    pushApplied(boris, folder(UUID.randomUUID(), "Секреты Бориса", "PRIVATE"));

    // Nothing saved yet: the Folder she started with, then as «Ссылки» shows them.
    phone
        .folders()
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    "{\"folders\":[\"Моё\",\"Кино\",\"Еда\"],\"message\":\"Куда сохранить?\"}",
                    JsonCompareMode.STRICT));

    pushApplied(anna, link(UUID.randomUUID(), food, "https://example.com/soup"));
    phone.folders().andExpect(jsonPath("$.folders", contains("Еда", "Кино", "Моё")));
  }

  @Test
  void foldersOfOneNameAreToldApart() throws Exception {
    UUID shared = UUID.fromString("aaaa1111-0000-4000-8000-000000000001");
    UUID sharedToo = UUID.fromString("bbbb2222-0000-4000-8000-000000000002");
    pushApplied(
        anna,
        folder(shared, "Кино", "SHARED"),
        folder(sharedToo, "Кино", "SHARED"),
        folder(UUID.randomUUID(), "Кино", "PRIVATE"),
        folder(UUID.randomUUID(), "Еда", "PRIVATE"),
        folder(UUID.randomUUID(), "Еда", "SHARED"),
        // A Folder really called what another one would be shown as.
        folder(food, "Еда · общая", "SHARED"));

    List<String> names = offered();

    assertThat(names)
        .doesNotHaveDuplicates()
        .hasSize(7)
        .contains("Моё", "Кино · личная", "Кино · общая · aaaa", "Кино · общая · bbbb")
        .contains("Еда · личная");
  }

  @Test
  void withoutFoldersItSaysSo() throws Exception {
    UUID starting = UUID.fromString((String) SyncRequests.changes(anna, "folder").get(0).get("id"));
    pushApplied(anna, SyncRequests.delete("folder", starting));

    phone
        .folders()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("shortcut.no_folders"))
        .andExpect(jsonPath("$.folders").doesNotExist())
        .andExpect(
            jsonPath("$.message")
                .value(
                    "В «Ссылках» пока нет папок. Создайте папку в «Семье» и попробуйте ещё раз."));
  }

  private List<String> offered() throws Exception {
    return JsonPath.read(
        phone.folders().andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
        "$.folders");
  }
}
