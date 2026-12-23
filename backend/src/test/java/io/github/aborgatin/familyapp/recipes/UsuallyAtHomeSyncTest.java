package io.github.aborgatin.familyapp.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.RuleCases;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.lists.ItemNames;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * «Обычно есть дома» (spec #218, ticket #255): the {@code usually_at_home} table of the push and
 * pull, the Family's, one row per Ingredient name. The Defaults stay as the migration made them, so
 * each test teaches a name of its own.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class UsuallyAtHomeSyncTest {

  static final String TABLE = "usually_at_home";

  /** As the web has it ({@code useUsuallyAtHome.ts}). */
  static final UUID NAMESPACE = UUID.fromString("5b1f0a52-6c0e-4d0b-9a63-0e6f8f3d2c17");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  final String name = "продукт " + UUID.randomUUID();

  @BeforeEach
  void twoMembers() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @Test
  void itStartsWithTheDefaults() throws Exception {
    List<Map<String, Object>> rows = SyncRequests.changes(anna, TABLE);

    assertThat(rows)
        .filteredOn(row -> Boolean.TRUE.equals(SyncRequests.fieldsOf(row).get("atHome")))
        .extracting(row -> SyncRequests.fieldsOf(row).get("name"))
        .contains("соль", "перец", "сахар", "масло", "вода", "лавровый лист", "черный перец");
    assertThat(rows)
        .allSatisfy(
            row -> {
              String key = (String) SyncRequests.fieldsOf(row).get("name");
              assertThat(key).isEqualTo(ItemNames.key(key));
              assertThat(row).containsEntry("id", NameBasedId.of(NAMESPACE, key).toString());
            });
  }

  @Test
  void whatOneMemberTeachesItTheOtherPulls() throws Exception {
    SyncRequests.pushApplied(anna, teach(name, true));

    assertThat(SyncRequests.fields(boris, TABLE, id(name)))
        .containsExactlyInAnyOrderEntriesOf(Map.of("name", name, "atHome", true));

    SyncRequests.pushApplied(boris, SyncRequests.upsert(TABLE, id(name), "{\"atHome\":false}"));

    assertThat(SyncRequests.fields(anna, TABLE, id(name))).containsEntry("atHome", false);
  }

  @Test
  void twoDevicesTeachingItOneNameOfflineEndWithTheOneThatArrivedLast() throws Exception {
    // Each spelled it its own way and has never seen the other's row.
    SyncRequests.pushApplied(anna, teach(" " + name.toUpperCase(Locale.ROOT), true));
    SyncRequests.pushApplied(boris, teach(name, false));

    for (Browser device : List.of(anna, boris)) {
      assertThat(SyncRequests.changes(device, TABLE))
          .filteredOn(row -> name.equals(SyncRequests.fieldsOf(row).get("name")))
          .hasSize(1)
          .allSatisfy(row -> assertThat(SyncRequests.fieldsOf(row)).containsEntry("atHome", false));
    }
  }

  static Stream<Arguments> itsIdIsTheOneTheWebGives() {
    return RuleCases.of("shared/cases/ingredientNames.json", "usuallyAtHomeId");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void itsIdIsTheOneTheWebGives(String name, JsonNode c) throws Exception {
    // Any other id is refused (aRowUnderAnotherIdThanItsNamesIsRefused).
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            TABLE,
            UUID.fromString(c.path("id").asText()),
            fieldsOf(c.path("ingredient").asText(), true)));
  }

  @Test
  void aRowUnderAnotherIdThanItsNamesIsRefused() throws Exception {
    UUID known = id(name);
    SyncRequests.pushApplied(anna, teach(name, true));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(TABLE, UUID.randomUUID(), fieldsOf(name, false)),
            SyncRequests.upsert(TABLE, known, "{\"name\":\"другое\"}"))
        .andExpect(jsonPath("$.results[*].code", contains(FAILED, FAILED)))
        .andExpect(
            jsonPath(
                "$.results[*].params.errors[0].code", contains("value.invalid", "value.invalid")));

    assertThat(SyncRequests.fields(anna, TABLE, known))
        .containsExactlyInAnyOrderEntriesOf(Map.of("name", name, "atHome", true));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"atHome\":true}",
        "{\"name\":\" \",\"atHome\":true}",
        "{\"name\":\"лук\"}",
        "{\"name\":\"лук\",\"atHome\":null}",
        "{\"name\":\"лук\",\"atHome\":\"да\"}"
      })
  void aNewRowNeedsItsNameAndWhetherItIsAtHome(String fields) throws Exception {
    SyncRequests.push(anna, SyncRequests.upsert(TABLE, id("лук"), fields))
        .andExpect(jsonPath("$.results[*].code", contains(FAILED)));
  }

  @Test
  void aNameIsAsLongAsAnIngredientsAtMost() throws Exception {
    String longest = name + "я".repeat(100 - name.length());

    SyncRequests.push(anna, teach(longest, true), teach(longest + "я", true))
        .andExpect(jsonPath("$.results[*].status", contains("applied", "rejected")))
        .andExpect(jsonPath("$.results[1].params.errors[0].code").value("too_long"));
  }

  @Test
  void aRowIsNeverDeletedOnlySetAgain() throws Exception {
    SyncRequests.pushApplied(anna, teach(name, true));

    SyncRequests.push(anna, SyncRequests.delete(TABLE, id(name)))
        .andExpect(jsonPath("$.results[*].code", contains("sync.read_only")));
  }

  static final String FAILED = "validation.failed";

  private static UUID id(String name) {
    return NameBasedId.of(NAMESPACE, ItemNames.key(name));
  }

  private static String teach(String name, boolean atHome) {
    return SyncRequests.upsert(TABLE, id(name), fieldsOf(name, atHome));
  }

  private static String fieldsOf(String name, boolean atHome) {
    return "{\"name\":\"%s\",\"atHome\":%s}".formatted(name, atHome);
  }
}
