package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The Goals switch (spec #151 "The Goals switch", ticket #154): {@code PUT /api/goals/switch} turns
 * it on and off, online only and idempotently; the Member's {@code goals_profile} row carries it to
 * their devices through the pull.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class GoalsSwitchTest {

  static final String PROFILE = "goals_profile";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  String annaId;

  @BeforeEach
  void anna() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    annaId = SyncRequests.memberId(anna);
  }

  @Test
  void isOffWithNoRowUntilTheMemberTurnsItOn() throws Exception {
    assertThat(profiles(anna)).isEmpty();
  }

  @Test
  void turningItOnCreatesTheMembersProfile() throws Exception {
    turn(anna, true).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));

    List<Map<String, Object>> profiles = profiles(anna);
    assertThat(profiles).hasSize(1);
    assertThat(fieldsOf(profiles.get(0)))
        .containsEntry("memberId", annaId)
        .containsEntry("enabled", true);
  }

  @Test
  void turningItOnTwiceKeepsOneProfile() throws Exception {
    turn(anna, true);
    UUID first = idOf(profiles(anna).get(0));

    turn(anna, true).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));

    assertThat(profiles(anna)).extracting(GoalsSwitchTest::idOf).containsExactly(first);
  }

  @Test
  void turningItOffKeepsTheProfileWithTheSwitchOff() throws Exception {
    turn(anna, true);
    UUID id = idOf(profiles(anna).get(0));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    turn(anna, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
    turn(anna, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));

    Map<String, Object> change = SyncRequests.change(anna, before, PROFILE, id);
    assertThat(change).containsEntry("deleted", false);
    assertThat(fieldsOf(change)).containsEntry("enabled", false);
    turn(anna, true);
    assertThat(profiles(anna)).extracting(GoalsSwitchTest::idOf).containsExactly(id);
    assertThat(fieldsOf(profiles(anna).get(0))).containsEntry("enabled", true);
  }

  @Test
  void turningItOffWhenItWasNeverOnCreatesNothing() throws Exception {
    turn(anna, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));

    assertThat(profiles(anna)).isEmpty();
  }

  @Test
  void reachesTheMembersOtherDevices() throws Exception {
    Browser annasLaptop = SyncRequests.loginAnna(mvc);
    long before = SyncRequests.version(SyncRequests.pull(annasLaptop, 0));

    turn(anna, true);

    UUID id = idOf(profiles(anna).get(0));
    assertThat(fieldsOf(SyncRequests.change(annasLaptop, before, PROFILE, id)))
        .containsEntry("enabled", true);
  }

  @Test
  void needsASession() throws Exception {
    Browser stranger = new Browser(mvc);
    stranger.openApp();

    turn(stranger, true).andExpect(status().isUnauthorized());
  }

  @Test
  void isChangedOnlyThroughRestNotThroughThePush() throws Exception {
    turn(anna, true);
    UUID id = idOf(profiles(anna).get(0));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(PROFILE, id, "{\"enabled\":false}"),
            SyncRequests.upsert(PROFILE, UUID.randomUUID(), "{\"enabled\":true}"))
        .andExpect(jsonPath("$.results[*].code", contains("sync.read_only", "sync.read_only")));

    assertThat(fieldsOf(profiles(anna).get(0))).containsEntry("enabled", true);
  }

  static ResultActions turn(Browser device, boolean enabled) throws Exception {
    return device.putJson("/api/goals/switch", "{\"enabled\":" + enabled + "}");
  }

  /** The {@code goals_profile} rows a first pull brings to the device. */
  static List<Map<String, Object>> profiles(Browser device) throws Exception {
    String body = SyncRequests.pull(device, 0).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.changes[?(@.table=='" + PROFILE + "')]");
  }

  static UUID idOf(Map<String, Object> change) {
    return UUID.fromString((String) change.get("id"));
  }

  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  static Map<String, Object> fieldsOf(Map<String, Object> change) {
    return (Map<String, Object>) change.get("fields");
  }
}
