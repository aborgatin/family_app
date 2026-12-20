package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Life areas (spec #151 "Life areas", ticket #155): the starter set the first time the Goals switch
 * goes on, and the {@code life_area} table of the push and pull (rename, Anchor, move, add, delete,
 * no limit).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class LifeAreasSyncTest {

  static final String AREA = "life_area";

  /** Written out, not {@code LifeAreaService.STARTER_SET}: the spec's list, checked against it. */
  static final List<String> STARTER_SET =
      List.of(
          "Здоровье и спорт",
          "Семья и дети",
          "Отношения",
          "Работа",
          "Деньги",
          "Развитие",
          "Друзья",
          "Отдых и хобби",
          "Дом");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;

  @BeforeEach
  void anna() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @Test
  void noLifeAreasUntilTheSwitchFirstGoesOn() throws Exception {
    GoalsSwitchTest.turn(anna, false);

    assertThat(areas(anna)).isEmpty();
  }

  @Test
  void turningTheSwitchOnCreatesTheStarterSetInOrderWithoutAnchors() throws Exception {
    GoalsSwitchTest.turn(anna, true);

    List<Map<String, Object>> areas = areas(anna);
    assertThat(areas).extracting(area -> area.get("name")).containsExactlyElementsOf(STARTER_SET);
    assertThat(areas).allSatisfy(area -> assertThat(area.get("anchor")).isNull());
    String annaId = SyncRequests.memberId(anna);
    assertThat(areas).allSatisfy(area -> assertThat(area.get("memberId")).isEqualTo(annaId));
    assertThat(GoalsSwitchTest.fieldsOf(GoalsSwitchTest.profiles(anna).get(0)))
        .containsEntry("areasSeeded", true);
  }

  @Test
  void enablingAgainOrFromAnotherDeviceCreatesNoSecondSet() throws Exception {
    Browser annasLaptop = SyncRequests.loginAnna(mvc);
    GoalsSwitchTest.turn(anna, true);

    GoalsSwitchTest.turn(anna, true);
    GoalsSwitchTest.turn(annasLaptop, true);
    GoalsSwitchTest.turn(anna, false);
    GoalsSwitchTest.turn(anna, true);

    assertThat(areas(anna)).hasSize(STARTER_SET.size());
  }

  @Test
  void enablingFromTwoDevicesCreatesTheNineLifeAreasOnce() throws Exception {
    Browser annasLaptop = SyncRequests.loginAnna(mvc);

    GoalsSwitchTest.turn(anna, true);
    GoalsSwitchTest.turn(annasLaptop, true);

    assertThat(areas(annasLaptop))
        .extracting(area -> area.get("name"))
        .containsExactlyElementsOf(STARTER_SET);
  }

  @Test
  void turningTheSwitchOffDeletesNoLifeArea() throws Exception {
    GoalsSwitchTest.turn(anna, true);

    GoalsSwitchTest.turn(anna, false);

    assertThat(areas(anna)).hasSize(STARTER_SET.size());
  }

  @Test
  void lifeAreasDeletedByTheMemberDoNotComeBackWhenTheSwitchGoesOnAgain() throws Exception {
    GoalsSwitchTest.turn(anna, true);
    SyncRequests.pushApplied(
        anna,
        areas(anna).stream()
            .map(area -> SyncRequests.delete(AREA, idOf(area)))
            .toArray(String[]::new));

    GoalsSwitchTest.turn(anna, false);
    GoalsSwitchTest.turn(anna, true);

    assertThat(areas(anna)).isEmpty();
  }

  @Test
  void aNewLifeAreaHasANameAndOptionallyAnAnchor() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            AREA,
            id,
            "{\"name\":\" Спорт \",\"anchor\":\"8 — тренируюсь 3 раза\",\"position\":10}"));

    assertThat(SyncRequests.fields(anna, AREA, id))
        .containsEntry("name", "Спорт")
        .containsEntry("anchor", "8 — тренируюсь 3 раза")
        .containsEntry("position", 10.0)
        .containsEntry("memberId", SyncRequests.memberId(anna));
  }

  @Test
  void aNewLifeAreaNeedsANameAndAPosition() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(AREA, UUID.randomUUID(), "{\"name\":\"  \",\"position\":1}"),
            SyncRequests.upsert(AREA, UUID.randomUUID(), "{\"name\":\"Спорт\"}"))
        .andExpect(
            jsonPath("$.results[*].code", contains("validation.failed", "validation.failed")))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='name')].code").value("required"))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='position')].code").value("required"));

    assertThat(areas(anna)).isEmpty();
  }

  @Test
  void aLifeAreaIsRenamedGivenAnAnchorAndMoved() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(AREA, id, "{\"name\":\"Спорт\",\"position\":1}"));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(AREA, id, "{\"name\":\"Здоровье\"}"),
        SyncRequests.upsert(AREA, id, "{\"anchor\":\"8 — бегаю\"}"),
        SyncRequests.upsert(AREA, id, "{\"position\":2.5}"));

    assertThat(SyncRequests.fields(anna, AREA, id))
        .containsEntry("name", "Здоровье")
        .containsEntry("anchor", "8 — бегаю")
        .containsEntry("position", 2.5);

    SyncRequests.pushApplied(anna, SyncRequests.upsert(AREA, id, "{\"anchor\":\" \"}"));
    assertThat(SyncRequests.fields(anna, AREA, id)).containsEntry("anchor", null);
  }

  @Test
  void aLifeAreaCantBeRenamedToNothing() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(AREA, id, "{\"name\":\"Спорт\",\"position\":1}"));

    SyncRequests.push(anna, SyncRequests.upsert(AREA, id, "{\"name\":\"\"}"))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='name')].code").value("required"));

    assertThat(SyncRequests.fields(anna, AREA, id)).containsEntry("name", "Спорт");
  }

  @Test
  void aDeletedLifeAreaGoesAsATombstone() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(AREA, id, "{\"name\":\"Спорт\",\"position\":1}"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(AREA, id));

    assertThat(SyncRequests.change(anna, before, AREA, id)).containsEntry("deleted", true);
    SyncRequests.push(anna, SyncRequests.upsert(AREA, id, "{\"name\":\"Снова\"}"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));
  }

  @Test
  void thereIsNoLimitOnTheNumberOfLifeAreas() throws Exception {
    GoalsSwitchTest.turn(anna, true);

    SyncRequests.pushApplied(
        anna,
        IntStream.range(0, 40)
            .mapToObj(
                i ->
                    SyncRequests.upsert(
                        AREA,
                        UUID.randomUUID(),
                        "{\"name\":\"Сфера " + i + "\",\"position\":" + (100 + i) + "}"))
            .toArray(String[]::new));

    assertThat(areas(anna)).hasSize(STARTER_SET.size() + 40);
  }

  /** The device's live Life areas after a first pull, as fields with their id, by position. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON objects as Maps.
  static List<Map<String, Object>> areas(Browser device) throws Exception {
    String body = SyncRequests.pull(device, 0).andReturn().getResponse().getContentAsString();
    List<Map<String, Object>> changes =
        JsonPath.read(body, "$.changes[?(@.table=='" + AREA + "' && @.deleted==false)]");
    return changes.stream()
        .map(
            change -> {
              Map<String, Object> fields =
                  new HashMap<>((Map<String, Object>) change.get("fields"));
              fields.put("id", change.get("id"));
              return fields;
            })
        .sorted(Comparator.comparingDouble(area -> ((Number) area.get("position")).doubleValue()))
        .toList();
  }

  static UUID idOf(Map<String, Object> area) {
    return UUID.fromString((String) area.get("id"));
  }
}
