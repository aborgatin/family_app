package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.text.IsBlankString.blankOrNullString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Saving a Link through the iOS Shortcut «В Семью» (spec #235, ticket #266). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
@RecordApplicationEvents
class ShortcutSaveTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ApplicationEvents events;

  Browser anna;
  Browser boris;
  ShortcutPhone phone;
  final UUID cinema = UUID.randomUUID();

  @BeforeEach
  void folders() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    phone = ShortcutPhone.of(mvc, anna);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"));
  }

  @Test
  void aSavedLinkIsTheMembersOwnAndItsFolderTheLastUsed() throws Exception {
    phone
        .save(
            Map.of("shared", "https://example.com/dune", "folder", "Кино", "note", " На выходные "))
        .andExpect(status().isCreated())
        .andExpect(content().json("{\"message\":\"Сохранено в «Кино»\"}", JsonCompareMode.STRICT));

    assertThat(saved(boris))
        .containsEntry("address", "https://example.com/dune")
        .containsEntry("note", "На выходные")
        .containsEntry("title", null)
        .containsEntry("folderId", cinema.toString())
        .containsEntry("creatorId", SyncRequests.memberId(anna));
    // The last used in the app too, and on the phone's next list.
    List<Map<String, Object>> last = SyncRequests.changes(anna, "last_folder");
    assertThat(last).hasSize(1);
    assertThat(last.get(0).get("fields")).isEqualTo(Map.of("folderId", cinema.toString()));
    phone.folders().andExpect(jsonPath("$.folders", contains("Кино", "Моё")));
    List<LinkAdded> added = events.stream(LinkAdded.class).toList();
    assertThat(added).hasSize(1);
    assertThat(added.get(0).folderId()).isEqualTo(cinema);
    assertThat(added.get(0).byMemberId()).hasToString(SyncRequests.memberId(anna));
    assertThat(added.get(0).via()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  "})
  void theNoteCanBeSkipped(String skipped) throws Exception {
    phone
        .save(Map.of("shared", "https://example.com", "folder", "Моё", "note", skipped))
        .andExpect(status().isCreated());

    assertThat(saved(anna)).containsEntry("note", null);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "https://youtu.be/a?si=b&t=1.                         | https://youtu.be/a?si=b&t=1.",
        "Смотри: https://youtu.be/a?si=b                      | https://youtu.be/a?si=b",
        "Рецепт (https://example.com/soup).                   | https://example.com/soup",
        "https://en.wikipedia.org/wiki/Dune_(novel) о книге   | https://en.wikipedia.org/wiki/Dune_(novel)",
        "«https://example.com/a», вот                         | https://example.com/a",
        "HTTPS://Example.com/A и всё                          | HTTPS://Example.com/A",
        "https://a.com/x?u=https://b.com/y                    | https://a.com/x?u=https://b.com/y",
        "https://example.com/a и снова https://example.com/a  | https://example.com/a",
      })
  void theAddressIsFoundInWhatTheShareSheetGives(String shared, String address) throws Exception {
    phone.save(shared, "Моё").andExpect(status().isCreated());

    assertThat(saved(anna)).containsEntry("address", address);
  }

  @Test
  void theAddressIsFoundOnALineOfItsOwn() throws Exception {
    phone.save("Дюна\nhttps://example.com/dune\nтрейлер\n", "Моё").andExpect(status().isCreated());

    assertThat(saved(anna)).containsEntry("address", "https://example.com/dune");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"просто текст", "", "ftp://example.com/a", "javascript:alert(1)", "https://"})
  void withoutAWebAddressNothingIsSaved(String shared) throws Exception {
    refused(
        Map.of("shared", shared, "folder", "Моё"),
        400,
        "link.address_invalid",
        "Не сохранено: здесь нет адреса сайта.");
  }

  @Test
  void twoAddressesAreNotGuessedBetween() throws Exception {
    refused(
        Map.of("shared", "https://a.com или https://b.com", "folder", "Моё"),
        400,
        "shortcut.several_addresses",
        "Не сохранено: здесь несколько адресов, а нужен один.");
  }

  @Test
  void whatTheListOfferedNamesExactlyOneFolder() throws Exception {
    UUID own = UUID.randomUUID();
    pushApplied(anna, folder(own, "Кино", "PRIVATE"));

    phone
        .save("https://example.com/secret", "Кино · личная")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.message").value("Сохранено в «Кино · личная»"));

    assertThat(saved(anna)).containsEntry("folderId", own.toString());
    // The bare name was offered before there were two, and says no more which one it was.
    phone.save("https://example.com/x", "Кино").andExpect(status().isNotFound());
  }

  @Test
  void anotherMembersPrivateFolderAndOneThatIsGoneAreNotThere() throws Exception {
    pushApplied(boris, folder(UUID.randomUUID(), "Секреты Бориса", "PRIVATE"));

    for (String name : List.of("Секреты Бориса", "Нет такой")) {
      refused(
          Map.of("shared", "https://example.com", "folder", name),
          404,
          "shortcut.folder_gone",
          "Не сохранено: такой папки больше нет. Попробуйте ещё раз.");
    }
  }

  @Test
  void whatIsTooLongIsNamed() throws Exception {
    refused(
        Map.of("shared", "https://example.com", "folder", "Моё", "note", "я".repeat(4001)),
        400,
        "validation.failed",
        "Не сохранено: заметка слишком длинная.");
    refused(
        Map.of("shared", "https://example.com/" + "a".repeat(4000), "folder", "Моё"),
        400,
        "validation.failed",
        "Не сохранено: адрес слишком длинный.");
  }

  /** Whatever goes wrong, there is a text to show: also what no handler of the Shortcut's sees. */
  @Test
  void everyOtherErrorHasATextToo() throws Exception {
    String text = "Не получилось. Попробуйте ещё раз.";
    phone
        .send(MockMvcRequestBuilders.get("/api/shortcut/nothing-here"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("not_found"))
        .andExpect(jsonPath("$.message").value(text));
    phone
        .send(MockMvcRequestBuilders.delete(ShortcutPhone.LINKS))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.message").value(text));
    phone
        .send(
            MockMvcRequestBuilders.post(ShortcutPhone.LINKS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value(text));
    // The app's own API keeps its codes without text (I1).
    anna.get("/api/nothing-here")
        .andExpect(jsonPath("$.code").value("not_found"))
        .andExpect(jsonPath("$.message").doesNotExist());
  }

  @Test
  void aMissingFolderIsNotThere() throws Exception {
    phone
        .save(Map.of("shared", "https://example.com"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message", not(blankOrNullString())));
  }

  /** No page is read in this test, so the Link waits ({@code KeptPagesTest} has the rest). */
  @Test
  void aSavedPostOfAKnownSourceIsToBeKept() throws Exception {
    phone
        .save(Map.of("shared", ThreadsPage.address("olga.hike", 1), "folder", "Кино"))
        .andExpect(status().isCreated());

    assertThat(saved(boris)).containsEntry("pageState", "SAVING");
  }

  private void refused(Map<String, Object> body, int status, String code, String message)
      throws Exception {
    phone
        .save(body)
        .andExpect(status().is(status))
        .andExpect(jsonPath("$.code").value(code))
        .andExpect(jsonPath("$.message").value(message));
    assertThat(SyncRequests.changes(anna, "link")).isEmpty();
  }

  /** The fields of the one Link there is, as this Member's device pulls it. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  private static Map<String, Object> saved(Browser device) throws Exception {
    List<Map<String, Object>> links = SyncRequests.changes(device, "link");
    assertThat(links).hasSize(1);
    return (Map<String, Object>) links.get(0).get("fields");
  }
}
