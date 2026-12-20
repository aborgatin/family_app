package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.LocalDate;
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
 * Area ratings (spec #151 "Rating and the wheel", ticket #156): the {@code area_rating} table of
 * the push and pull, a Life area's 1–10 for the current or the previous month in the server's time
 * zone (one day's leeway either way). Its id is derived from the Life area and the month, so a
 * rating saved again, from any device, is the same row: the last write wins, and rating after
 * taking it back restores it. Deleted with its Life area.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class AreaRatingsSyncTest {

  static final String RATING = "area_rating";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  UUID sport;

  @BeforeEach
  void annaWithALifeArea() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 10));
    anna = SyncRequests.bootstrapAnna(mvc);
    sport = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":1}"));
  }

  @Test
  void aRatingIsALifeAreasValueForAMonth() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));

    assertThat(SyncRequests.fields(anna, RATING, id))
        .containsEntry("lifeAreaId", sport.toString())
        .containsEntry("month", "2026-12")
        .containsEntry("value", 7)
        .containsEntry("memberId", SyncRequests.memberId(anna));
  }

  @Test
  void savingAgainReplacesTheRating() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));

    SyncRequests.pushApplied(anna, SyncRequests.upsert(RATING, id, "{\"value\":8}"));

    assertThat(SyncRequests.fields(anna, RATING, id)).containsEntry("value", 8);
  }

  @Test
  void twoDevicesRatingTheSameMonthWriteOneRowAndTheLastWins() throws Exception {
    // Both devices derive the id from the Life area and the month (UUID v5), so they push the same.
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));

    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 5));

    assertThat(SyncRequests.fields(anna, RATING, id)).containsEntry("value", 5);
  }

  @Test
  void ratingAgainAfterTakingTheRatingBackRestoresIt() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));
    SyncRequests.pushApplied(anna, SyncRequests.delete(RATING, id));

    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 4));

    assertThat(SyncRequests.fields(anna, RATING, id)).containsEntry("value", 4);
  }

  @Test
  void aRatingDeletedWithItsLifeAreaStaysDeleted() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));
    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));

    SyncRequests.push(anna, rating(id, sport, "2026-12", 4))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.fields(anna, RATING, id)).isNull();
  }

  @Test
  void aRatingIsFromOneToTen() throws Exception {
    SyncRequests.push(
            anna,
            rating(UUID.randomUUID(), sport, "2026-12", 0),
            rating(UUID.randomUUID(), sport, "2026-12", 11),
            rating(UUID.randomUUID(), sport, "2026-12", 1),
            rating(UUID.randomUUID(), sport, "2026-11", 10))
        .andExpect(
            jsonPath("$.results[*].status", contains("rejected", "rejected", "applied", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("area_rating.value_out_of_range"))
        .andExpect(jsonPath("$.results[1].code").value("area_rating.value_out_of_range"));
  }

  @Test
  void aRatingCantBeChangedToOutsideOneToTen() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-12", 7));

    SyncRequests.push(anna, SyncRequests.upsert(RATING, id, "{\"value\":12}"))
        .andExpect(jsonPath("$.results[0].code").value("area_rating.value_out_of_range"));

    assertThat(SyncRequests.fields(anna, RATING, id)).containsEntry("value", 7);
  }

  @Test
  void aNewRatingNeedsALifeAreaAMonthAndAValue() throws Exception {
    SyncRequests.push(anna, SyncRequests.upsert(RATING, UUID.randomUUID(), "{}"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(
            jsonPath("$.results[0].params.errors[*].field")
                .value(org.hamcrest.Matchers.containsInAnyOrder("lifeAreaId", "month", "value")));
  }

  @Test
  void aMonthIsWrittenAsYearDashMonth() throws Exception {
    SyncRequests.push(
            anna,
            rating(UUID.randomUUID(), sport, "2026-13", 7),
            rating(UUID.randomUUID(), sport, "12-2026", 7))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='month')].code").value("value.invalid"))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='month')].code")
                .value("value.invalid"));
  }

  @Test
  void onlyTheCurrentAndThePreviousMonthCanBeRated() throws Exception {
    SyncRequests.push(
            anna,
            rating(UUID.randomUUID(), sport, "2026-12", 7),
            rating(UUID.randomUUID(), sport, "2026-11", 7),
            rating(UUID.randomUUID(), sport, "2026-10", 7),
            rating(UUID.randomUUID(), sport, "2027-01", 7))
        .andExpect(
            jsonPath("$.results[*].status", contains("applied", "applied", "rejected", "rejected")))
        .andExpect(jsonPath("$.results[2].code").value("area_rating.month_out_of_range"))
        .andExpect(jsonPath("$.results[3].code").value("area_rating.month_out_of_range"));
  }

  @Test
  void onTheFirstTheMonthBeforeLastIsStillAllowedForADayBehind() throws Exception {
    clock.setToday(LocalDate.of(2026, 12, 1));
    SyncRequests.pushApplied(anna, rating(UUID.randomUUID(), sport, "2026-10", 7));

    clock.setToday(LocalDate.of(2026, 12, 2));
    SyncRequests.push(anna, rating(UUID.randomUUID(), sport, "2026-10", 7))
        .andExpect(jsonPath("$.results[0].code").value("area_rating.month_out_of_range"));
  }

  @Test
  void onTheLastDayTheNextMonthIsAllowedForADayAhead() throws Exception {
    clock.setToday(LocalDate.of(2026, 11, 30));
    SyncRequests.pushApplied(anna, rating(UUID.randomUUID(), sport, "2026-12", 7));

    clock.setToday(LocalDate.of(2026, 11, 29));
    SyncRequests.push(anna, rating(UUID.randomUUID(), sport, "2026-12", 7))
        .andExpect(jsonPath("$.results[0].code").value("area_rating.month_out_of_range"));
  }

  @Test
  void aRatingOfAMonthNowPastCantBeChanged() throws Exception {
    UUID id = UUID.randomUUID();
    clock.setToday(LocalDate.of(2026, 11, 10));
    SyncRequests.pushApplied(anna, rating(id, sport, "2026-10", 7));

    clock.setToday(LocalDate.of(2026, 12, 10));
    SyncRequests.push(
            anna, SyncRequests.upsert(RATING, id, "{\"value\":8}"), SyncRequests.delete(RATING, id))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("area_rating.month_out_of_range", "area_rating.month_out_of_range")));

    assertThat(SyncRequests.fields(anna, RATING, id)).containsEntry("value", 7);
  }

  @Test
  void aRatingOfAnotherMembersOrAnUnknownLifeAreaIsNotFound() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID unknown = UUID.randomUUID();

    SyncRequests.push(
            boris,
            rating(UUID.randomUUID(), sport, "2026-12", 7),
            rating(UUID.randomUUID(), unknown, "2026-12", 7))
        .andExpect(jsonPath("$.results[*].code", contains("goals.not_found", "goals.not_found")))
        .andExpect(jsonPath("$.results[0].params.lifeAreaId").value(sport.toString()))
        .andExpect(jsonPath("$.results[1].params.lifeAreaId").value(unknown.toString()));
  }

  @Test
  void aRatingOfADeletedLifeAreaIsIgnored() throws Exception {
    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));
    UUID id = UUID.randomUUID();

    SyncRequests.push(anna, rating(id, sport, "2026-12", 7))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.change(anna, 0, RATING, id)).isNull();
  }

  @Test
  void deletingALifeAreaDeletesItsRatingsOfEveryMonth() throws Exception {
    UUID october = UUID.randomUUID();
    UUID november = UUID.randomUUID();
    UUID ofAnotherArea = UUID.randomUUID();
    UUID work = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", work, "{\"name\":\"Работа\",\"position\":2}"));
    clock.setToday(LocalDate.of(2026, 11, 10));
    SyncRequests.pushApplied(
        anna,
        rating(october, sport, "2026-10", 6),
        rating(november, sport, "2026-11", 7),
        rating(ofAnotherArea, work, "2026-11", 5));
    clock.setToday(LocalDate.of(2026, 12, 10));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));

    assertThat(SyncRequests.change(anna, before, RATING, october)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, RATING, november)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, RATING, ofAnotherArea)).isNull();
  }

  static String rating(UUID id, UUID lifeAreaId, String month, int value) {
    return SyncRequests.upsert(
        RATING,
        id,
        "{\"lifeAreaId\":\""
            + lifeAreaId
            + "\",\"month\":\""
            + month
            + "\",\"value\":"
            + value
            + "}");
  }
}
