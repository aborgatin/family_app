package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The visibility rule of the {@code goals} module (spec #151 "Visibility", as the Medical card's),
 * one case per module table: a row goes only to its Member, on all their devices; the other Member
 * pulls neither the row nor a tombstone of it, and any operation of theirs on it is {@code
 * goals.not_found}. A ticket adding a table to the module adds its case to {@link #tables()}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class GoalsVisibilityTest {

  /** A module table, and how Anna makes and then changes a row of it on her phone. */
  record ModuleTable(String name, RowMaker create, RowMaker change) {
    @Override
    public String toString() {
      return name;
    }
  }

  @FunctionalInterface
  interface RowMaker {
    /** Makes (or changes) Anna's row; returns its id. */
    UUID make(Browser anna) throws Exception;
  }

  static Stream<ModuleTable> tables() {
    return Stream.of(
        new ModuleTable(
            "goals_profile", anna -> switchedTo(anna, true), anna -> switchedTo(anna, false)),
        new ModuleTable(
            "life_area",
            anna -> lifeArea(anna, "{\"name\":\"Спорт\",\"position\":1}"),
            anna -> lifeArea(anna, "{\"name\":\"Здоровье\"}")),
        new ModuleTable("area_rating", anna -> areaRating(anna, 7), anna -> areaRating(anna, 8)),
        new ModuleTable("goal", anna -> goal(anna, "Полумарафон"), anna -> goal(anna, "Марафон")));
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @ParameterizedTest
  @MethodSource("tables")
  void aRowReachesEveryDeviceOfItsMember(ModuleTable table) throws Exception {
    Browser annasLaptop = SyncRequests.loginAnna(mvc);
    long before = SyncRequests.version(SyncRequests.pull(annasLaptop, 0));

    UUID id = table.create().make(anna);

    assertThat(SyncRequests.change(annasLaptop, before, table.name(), id))
        .containsEntry("deleted", false);
    assertThat(SyncRequests.fields(annasLaptop, table.name(), id))
        .containsEntry("memberId", SyncRequests.memberId(anna));
  }

  @ParameterizedTest
  @MethodSource("tables")
  void theOtherMemberPullsNoRowAndNoTombstone(ModuleTable table) throws Exception {
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    UUID id = table.create().make(anna);
    table.change().make(anna);

    assertThat(SyncRequests.change(boris, 0, table.name(), id)).isNull();
    assertThat(SyncRequests.change(boris, before, table.name(), id)).isNull();
    assertThat(changesOf(boris, table.name())).isEmpty();
  }

  @ParameterizedTest
  @MethodSource("tables")
  void anOperationOfTheOtherMemberOnItIsNotFound(ModuleTable table) throws Exception {
    UUID id = table.create().make(anna);

    SyncRequests.push(
            boris,
            SyncRequests.upsert(table.name(), id, "{}"),
            SyncRequests.delete(table.name(), id))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[*].code", contains("goals.not_found", "goals.not_found")));
  }

  /** Turns Anna's Goals switch; returns her profile's id. */
  static UUID switchedTo(Browser anna, boolean enabled) throws Exception {
    GoalsSwitchTest.turn(anna, enabled);
    List<Map<String, Object>> profiles = GoalsSwitchTest.profiles(anna);
    return GoalsSwitchTest.idOf(profiles.get(0));
  }

  /** The id of Anna's one Life area, written with these fields: created first, then changed. */
  static final UUID LIFE_AREA = UUID.fromString("1a7e0000-0000-4000-8000-000000000001");

  static UUID lifeArea(Browser anna, String fields) throws Exception {
    SyncRequests.pushApplied(anna, SyncRequests.upsert("life_area", LIFE_AREA, fields));
    return LIFE_AREA;
  }

  /** The id of Anna's one Area rating, of her Life area for this month. */
  static final UUID AREA_RATING = UUID.fromString("a7a10000-0000-4000-8000-000000000001");

  static UUID areaRating(Browser anna, int value) throws Exception {
    lifeArea(anna, "{\"name\":\"Спорт\",\"position\":1}");
    SyncRequests.pushApplied(
        anna,
        AreaRatingsSyncTest.rating(
            AREA_RATING, LIFE_AREA, YearMonth.now(ZoneId.systemDefault()).toString(), value));
    return AREA_RATING;
  }

  /** The id of Anna's one Goal, of this year, in her Life area. */
  static final UUID GOAL = UUID.fromString("90a10000-0000-4000-8000-000000000001");

  static UUID goal(Browser anna, String name) throws Exception {
    lifeArea(anna, "{\"name\":\"Спорт\",\"position\":1}");
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "goal",
            GOAL,
            """
            {"year":%d,"name":"%s","lifeAreaId":"%s","status":"ACTIVE","progressKind":"NONE"}
            """
                .formatted(Year.now(ZoneId.systemDefault()).getValue(), name, LIFE_AREA)));
    return GOAL;
  }

  static List<Map<String, Object>> changesOf(Browser device, String table) throws Exception {
    String body = SyncRequests.pull(device, 0).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.changes[?(@.table=='" + table + "')]");
  }
}
