package io.github.aborgatin.familyapp.mcp.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The web app's Russian message of an error code (spec #167 "Tools": a tool error carries "a short
 * Russian message"), read from the web's own files the build copies: its code → i18n key maps and
 * {@code ru.errors.json}.
 */
class WebErrorMessagesTest {

  @Test
  void aCodeOfTheWebsMapsGetsItsRussianMessage() {
    WebErrorMessages web = WebErrorMessages.fromClasspath(new ObjectMapper());

    assertThat(web.message("list.owner_only", Map.of()))
        .contains("Не удалось сохранить: это может сделать только владелец списка");
    assertThat(web.message("medicine.duplicate", Map.of())).contains("Такое лекарство уже есть");
  }

  @Test
  void aCodeTheWebDoesNotKnowOrShowsOnlyGenericallyHasNone() {
    WebErrorMessages web = WebErrorMessages.fromClasspath(new ObjectMapper());

    assertThat(web.message("mcp.rate_limited", Map.of())).isEmpty();
    assertThat(web.message("item.category_not_found", Map.of())).isEmpty();
  }

  @Test
  void placeholdersAreFilledFromTheParams() {
    WebErrorMessages web =
        new WebErrorMessages(
            new ObjectMapper(),
            """
            {"errors": {"generic": "Ошибка", "tooBig": "Не больше {{max}} МБ, а тут {{size}}"}}
            """,
            List.of(
                """
                const ERROR_KEYS = {
                  'file.too_big': 'errors.tooBig',
                  'other.failure':
                    'errors.generic',
                };
                """));

    assertThat(web.message("file.too_big", Map.of("max", 20, "size", "31 МБ")))
        .contains("Не больше 20 МБ, а тут 31 МБ");
    assertThat(web.message("file.too_big", Map.of("max", 20))).isEmpty();
    assertThat(web.message("other.failure", Map.of())).isEmpty();
  }
}
