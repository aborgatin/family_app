package io.github.aborgatin.familyapp.home;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.SyncRequests.upsert;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Module choices through the sync push and pull (ticket #234): whether a Member's Home shows a
 * Module, and its place, each set only when the Member sets it. Two {@code Browser}s play Anna's
 * phone and Boris's phone.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class ModuleChoicesSyncTest {

  static final String TABLE = "module_choice";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  final UUID ideas = UUID.randomUUID();

  @BeforeEach
  void anna() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @Test
  void hidingAModuleReachesTheMembersOtherDeviceAndLeavesItsPlaceUnset() throws Exception {
    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"shown\":false}"));

    assertThat(SyncRequests.fields(SyncRequests.loginAnna(mvc), TABLE, ideas))
        .containsEntry("module", "ideas")
        .containsEntry("shown", false)
        .containsEntry("position", null)
        .hasSize(3);
  }

  @Test
  void movingAModuleStoresNoChoiceToShowIt() throws Exception {
    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"position\":1.5}"));

    assertThat(SyncRequests.fields(anna, TABLE, ideas))
        .containsEntry("shown", null)
        .containsEntry("position", 1.5);
  }

  @Test
  void theOtherMembersPullNeverCarriesThem() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"shown\":false}"));

    assertThat(SyncRequests.change(boris, before, TABLE, ideas)).isNull();
    assertThat(SyncRequests.change(boris, 0, TABLE, ideas)).isNull();
  }

  @Test
  void twoDevicesChangingTheSameModuleOfflineEndWithOneRowTheLastWritePerField() throws Exception {
    Browser annasMac = SyncRequests.loginAnna(mvc);

    // Both made offline, so each creates the row, under the id every device gives it.
    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"shown\":false}"));
    pushApplied(annasMac, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"position\":3}"));
    pushApplied(anna, upsert(TABLE, ideas, "{\"shown\":true}"));

    assertThat(SyncRequests.changes(anna, TABLE)).hasSize(1);
    assertThat(SyncRequests.fields(anna, TABLE, ideas))
        .containsEntry("shown", true)
        .containsEntry("position", 3.0);
    assertThat(SyncRequests.fields(annasMac, TABLE, ideas))
        .isEqualTo(SyncRequests.fields(anna, TABLE, ideas));
  }

  @Test
  void aSecondRowOfTheSameModuleIsIgnoredButTheOtherMemberHasTheirOwn() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"shown\":false}"));

    SyncRequests.push(
            anna, upsert(TABLE, UUID.randomUUID(), "{\"module\":\"ideas\",\"shown\":true}"))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
    pushApplied(boris, upsert(TABLE, UUID.randomUUID(), "{\"module\":\"ideas\",\"shown\":true}"));

    assertThat(SyncRequests.changes(anna, TABLE)).hasSize(1);
    assertThat(SyncRequests.fields(anna, TABLE, ideas)).containsEntry("shown", false);
  }

  @Test
  void aModuleTheServerDoesNotKnowIsKept() throws Exception {
    // The Modules are the web app's; an older or a newer app may name others.
    UUID gone = UUID.randomUUID();

    pushApplied(anna, upsert(TABLE, gone, "{\"module\":\"weather\",\"shown\":true}"));

    assertThat(SyncRequests.fields(anna, TABLE, gone)).containsEntry("module", "weather");
  }

  @Test
  void aNewChoiceNeedsItsModuleAndEachFieldItsType() throws Exception {
    SyncRequests.push(
            anna,
            upsert(TABLE, UUID.randomUUID(), "{\"shown\":true}"),
            upsert(TABLE, UUID.randomUUID(), "{\"module\":\"" + "m".repeat(51) + "\"}"),
            upsert(TABLE, UUID.randomUUID(), "{\"module\":\"ideas\",\"shown\":\"yes\"}"),
            upsert(TABLE, UUID.randomUUID(), "{\"module\":\"ideas\",\"position\":\"first\"}"))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='module')].code").value("required"))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='module')].code").value("too_long"))
        .andExpect(
            jsonPath("$.results[2].params.errors[?(@.field=='shown')].code").value("value.invalid"))
        .andExpect(
            jsonPath("$.results[3].params.errors[?(@.field=='position')].code")
                .value("value.invalid"));

    assertThat(SyncRequests.changes(anna, TABLE)).isEmpty();
  }

  @Test
  void anotherMembersChoiceIsUnknownToThePushAndNoneIsEverDeleted() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, upsert(TABLE, ideas, "{\"module\":\"ideas\",\"shown\":false}"));

    SyncRequests.push(boris, upsert(TABLE, ideas, "{\"shown\":true}"))
        .andExpect(jsonPath("$.results[0].code").value("module_choice.not_found"))
        .andExpect(jsonPath("$.results[0].params.moduleChoiceId").value(ideas.toString()));
    SyncRequests.push(anna, SyncRequests.delete(TABLE, ideas))
        .andExpect(jsonPath("$.results[0].code").value("sync.read_only"));

    assertThat(SyncRequests.fields(anna, TABLE, ideas)).containsEntry("shown", false);
  }
}
