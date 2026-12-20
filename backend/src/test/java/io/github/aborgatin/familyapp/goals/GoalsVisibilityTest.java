package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.time.LocalDate;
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
 * goals.not_found}. A ticket adding a table to the module adds its case to {@link #tables()}. A
 * Goal list and its Items follow the same rule, kept by {@code lists}: their Member is the List's
 * Owner (the Item's Creator), and an operation on them is {@code list.not_found}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class GoalsVisibilityTest {

  /**
   * A module table, how Anna makes and then changes a row of it on her phone, the field that names
   * her as its Member, and the rejection of the other Member's operation on it.
   */
  record ModuleTable(
      String name, RowMaker create, RowMaker change, String memberField, String notFound) {

    ModuleTable(String name, RowMaker create, RowMaker change) {
      this(name, create, change, "memberId", "goals.not_found");
    }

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
        new ModuleTable("goal", anna -> goal(anna, "Полумарафон"), anna -> goal(anna, "Марафон")),
        new ModuleTable("habit", anna -> habit(anna, "Бег"), anna -> habit(anna, "Плавание")),
        new ModuleTable("check_in", GoalsVisibilityTest::checkIn, GoalsVisibilityTest::uncheck),
        new ModuleTable(
            "monthly_review",
            anna -> monthlyReview(anna, "Бегала"),
            anna -> monthlyReview(anna, "Плавала")),
        new ModuleTable(
            "list",
            GoalsVisibilityTest::goalList,
            anna -> renamedGoalList(anna, "Шаги"),
            "ownerId",
            "list.not_found"),
        new ModuleTable(
            "item",
            anna -> goalListItem(anna, "Записаться на забег"),
            anna -> goalListItem(anna, "Купить кроссовки"),
            "creatorId",
            "list.not_found"));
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
        .containsEntry(table.memberField(), SyncRequests.memberId(anna));
  }

  @ParameterizedTest
  @MethodSource("tables")
  void theOtherMemberPullsNoRowAndNoTombstone(ModuleTable table) throws Exception {
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));
    // His own rows of the table, if it has any (his Default Shopping lists, for the Goal list).
    List<Map<String, Object>> his = SyncRequests.changes(boris, table.name());

    UUID id = table.create().make(anna);
    table.change().make(anna);

    assertThat(SyncRequests.change(boris, 0, table.name(), id)).isNull();
    assertThat(SyncRequests.change(boris, before, table.name(), id)).isNull();
    assertThat(SyncRequests.changes(boris, table.name())).isEqualTo(his);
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
        .andExpect(jsonPath("$.results[*].code", contains(table.notFound(), table.notFound())));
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

  /** The id of Anna's one Habit, in her Life area. */
  static final UUID HABIT = UUID.fromString("4ab10000-0000-4000-8000-000000000001");

  static UUID habit(Browser anna, String name) throws Exception {
    lifeArea(anna, "{\"name\":\"Спорт\",\"position\":1}");
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "habit",
            HABIT,
            """
            {"name":"%s","lifeAreaId":"%s","period":"DAY","timesPerPeriod":1,
             "createdOn":"2026-12-01"}
            """
                .formatted(name, LIFE_AREA)));
    return HABIT;
  }

  /** The id of Anna's one Check-in, of her Habit today. */
  static final UUID CHECK_IN = UUID.fromString("c4ec0000-0000-4000-8000-000000000001");

  static UUID checkIn(Browser anna) throws Exception {
    habit(anna, "Бег");
    SyncRequests.pushApplied(
        anna,
        CheckInsSyncTest.checkIn(
            CHECK_IN, HABIT, LocalDate.now(ZoneId.systemDefault()).toString()));
    return CHECK_IN;
  }

  /** Unchecks Anna's one Check-in. */
  static UUID uncheck(Browser anna) throws Exception {
    SyncRequests.pushApplied(anna, SyncRequests.delete("check_in", CHECK_IN));
    return CHECK_IN;
  }

  /** The id of Anna's one Monthly review, of this month. */
  static final UUID MONTHLY_REVIEW = UUID.fromString("4e710000-0000-4000-8000-000000000001");

  static UUID monthlyReview(Browser anna, String worked) throws Exception {
    SyncRequests.pushApplied(
        anna,
        MonthlyReviewsSyncTest.review(
            MONTHLY_REVIEW,
            YearMonth.now(ZoneId.systemDefault()).toString(),
            "\"worked\":\"%s\"".formatted(worked)));
    return MONTHLY_REVIEW;
  }

  /** The id of the Goal list of Anna's one Goal. */
  static final UUID GOAL_LIST = UUID.fromString("90a11150-0000-4000-8000-000000000001");

  static UUID goalList(Browser anna) throws Exception {
    goal(anna, "Полумарафон");
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "list",
            GOAL_LIST,
            "{\"name\":\"Задачи\",\"kind\":\"TODO\",\"visibility\":\"PRIVATE\",\"goalId\":\"%s\"}"
                .formatted(GOAL)));
    return GOAL_LIST;
  }

  static UUID renamedGoalList(Browser anna, String name) throws Exception {
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("list", GOAL_LIST, "{\"name\":\"%s\"}".formatted(name)));
    return GOAL_LIST;
  }

  /** The id of the one Item of the Goal list of Anna's one Goal. */
  static final UUID GOAL_LIST_ITEM = UUID.fromString("90a11171-0000-4000-8000-000000000001");

  static UUID goalListItem(Browser anna, String text) throws Exception {
    goalList(anna);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "item",
            GOAL_LIST_ITEM,
            "{\"listId\":\"%s\",\"text\":\"%s\"}".formatted(GOAL_LIST, text)));
    return GOAL_LIST_ITEM;
  }
}
