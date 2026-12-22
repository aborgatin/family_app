package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.links.ShortcutPhone.NewKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Shortcut keys in Settings (spec #235, ticket #266): a Member creates, sees and revokes theirs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class ShortcutKeysTest {

  private static final String KEYS = "/api/shortcut-keys";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;

  @BeforeEach
  void members() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.set(Instant.parse("2026-12-22T09:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @Test
  void aNewKeyIsShownOnceAndThenListedWithoutIt() throws Exception {
    NewKey phone = ShortcutPhone.newKey(anna, "  iPhone Ани ");
    clock.set(Instant.parse("2026-12-22T10:00:00Z"));
    NewKey pad = ShortcutPhone.newKey(anna, "iPad");

    assertThat(phone.key()).matches("[A-Za-z0-9_-]{43}").isNotEqualTo(pad.key());
    String listed =
        anna.get(KEYS)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(pad.id(), phone.id())))
            .andExpect(jsonPath("$[*].name", contains("iPad", "iPhone Ани")))
            .andExpect(jsonPath("$[1].createdAt").value("2026-12-22T09:00:00Z"))
            .andExpect(jsonPath("$[1].lastUsedAt").value((Object) null))
            .andExpect(jsonPath("$[1].length()").value(4))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(listed).doesNotContain(phone.key()).doesNotContain(pad.key());
  }

  /** The database is the only place that can show it (T1's exception for what no answer tells). */
  @Test
  void onlyTheKeysHashIsStored() throws Exception {
    NewKey phone = ShortcutPhone.newKey(anna, "iPhone");

    Map<String, Object> row = jdbc.queryForMap("SELECT * FROM shortcut_key");

    assertThat((byte[]) row.get("key_hash"))
        .isEqualTo(
            MessageDigest.getInstance("SHA-256")
                .digest(phone.key().getBytes(StandardCharsets.UTF_8)));
    assertThat(row.toString()).doesNotContain(phone.key());
  }

  @Test
  void aKeyNeedsADeviceName() throws Exception {
    for (String name : List.of("", "   ")) {
      anna.postJson(KEYS, "{\"name\":\"%s\"}".formatted(name))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.params.errors[0].field").value("name"))
          .andExpect(jsonPath("$.params.errors[0].code").value("required"));
    }
    anna.postJson(KEYS, "{\"name\":\"%s\"}".formatted("я".repeat(101)))
        .andExpect(jsonPath("$.params.errors[0].code").value("too_long"));
    anna.get(KEYS).andExpect(jsonPath("$", empty()));
  }

  @Test
  void aMemberNeitherSeesNorRevokesTheOthersKeys() throws Exception {
    NewKey annas = ShortcutPhone.newKey(anna, "iPhone");

    boris.get(KEYS).andExpect(jsonPath("$", empty()));
    // As for a key that isn't there: the answer doesn't tell them apart.
    boris.delete(KEYS + "/" + annas.id()).andExpect(status().isNoContent());

    anna.get(KEYS).andExpect(jsonPath("$[*].id", contains(annas.id())));
  }

  @Test
  void aRevokedKeyLeavesTheList() throws Exception {
    NewKey phone = ShortcutPhone.newKey(anna, "iPhone");
    NewKey pad = ShortcutPhone.newKey(anna, "iPad");

    anna.delete(KEYS + "/" + phone.id()).andExpect(status().isNoContent());
    anna.delete(KEYS + "/" + phone.id()).andExpect(status().isNoContent());

    anna.get(KEYS).andExpect(jsonPath("$[*].id", contains(pad.id())));
  }

  @Test
  void keysNeedALogin() throws Exception {
    Browser nobody = new Browser(mvc);
    nobody.openApp();

    nobody.get(KEYS).andExpect(status().isUnauthorized());
    nobody.postJson(KEYS, "{\"name\":\"iPhone\"}").andExpect(status().isUnauthorized());
    nobody
        .delete(KEYS + "/00000000-0000-4000-8000-000000000000")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("auth.required"));
  }
}
