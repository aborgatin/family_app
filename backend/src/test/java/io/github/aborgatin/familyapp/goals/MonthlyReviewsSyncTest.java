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
 * Monthly reviews (spec #151 "Monthly review", ticket #162): the {@code monthly_review} table of
 * the push and pull, a Member's three optional answers for the current or the previous month in the
 * server's time zone (one day's leeway either way), each at most 2000 characters. Its id is derived
 * from the Member and the month, so every device answers a month in the same row; each answer saved
 * is its own field (Last write wins per field).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class MonthlyReviewsSyncTest {

  static final String REVIEW = "monthly_review";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;

  @BeforeEach
  void anna() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 10));
    anna = SyncRequests.bootstrapAnna(mvc);
  }

  @Test
  void aReviewHoldsAMonthsThreeAnswers() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        review(
            id, "2026-12", "\"worked\":\"  Бегала  \",\"didnt\":\"Не читала\",\"focus\":\"Сон\""));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("memberId", SyncRequests.memberId(anna))
        .containsEntry("month", "2026-12")
        .containsEntry("worked", "Бегала")
        .containsEntry("didnt", "Не читала")
        .containsEntry("focus", "Сон");
  }

  @Test
  void everyAnswerIsOptionalAndSavedOnItsOwn() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"worked\":\"Бегала\""));

    SyncRequests.pushApplied(anna, SyncRequests.upsert(REVIEW, id, "{\"focus\":\"Сон\"}"));
    SyncRequests.pushApplied(anna, SyncRequests.upsert(REVIEW, id, "{\"worked\":\"  \"}"));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("worked", null)
        .containsEntry("didnt", null)
        .containsEntry("focus", "Сон");
  }

  @Test
  void aNewReviewNeedsItsMonthWrittenAsYearDashMonth() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(REVIEW, UUID.randomUUID(), "{\"worked\":\"Бегала\"}"),
            review(UUID.randomUUID(), "2026-13", "\"worked\":\"Бегала\""))
        .andExpect(
            jsonPath("$.results[0].params.errors[?(@.field=='month')].code").value("required"))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='month')].code")
                .value("value.invalid"));
  }

  @Test
  void anAnswerIsAtMost2000Characters() throws Exception {
    UUID id = UUID.randomUUID();
    // 2000 characters, one of them outside the BMP: counted as one, as the client counts.
    String longest = "😀" + "а".repeat(1999);

    SyncRequests.push(
            anna,
            review(id, "2026-12", "\"worked\":\"" + longest + "\""),
            SyncRequests.upsert(REVIEW, id, "{\"didnt\":\"" + longest + "а\"}"),
            SyncRequests.upsert(REVIEW, id, "{\"focus\":\"" + longest + "а\"}"))
        .andExpect(jsonPath("$.results[*].status", contains("applied", "rejected", "rejected")))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='didnt')].code").value("too_long"))
        .andExpect(
            jsonPath("$.results[2].params.errors[?(@.field=='focus')].code").value("too_long"));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("worked", longest)
        .containsEntry("didnt", null);
  }

  @Test
  void twoDevicesAnsweringTheSameMonthWriteOneRow() throws Exception {
    // Both devices derive the id from the Member and the month (UUID v5), so they push the same.
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"worked\":\"Бегала\""));

    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"focus\":\"Сон\""));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("worked", "Бегала")
        .containsEntry("focus", "Сон");
  }

  @Test
  void aSecondReviewOfTheSameMonthUnderAnotherIdIsIgnored() throws Exception {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(first, "2026-12", "\"worked\":\"Бегала\""));

    SyncRequests.push(anna, review(second, "2026-12", "\"worked\":\"Плавала\""))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.fields(anna, REVIEW, first)).containsEntry("worked", "Бегала");
    assertThat(SyncRequests.change(anna, 0, REVIEW, second)).isNull();
  }

  @Test
  void eachMemberHasTheirOwnReviewOfAMonth() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID hers = UUID.randomUUID();
    UUID his = UUID.randomUUID();

    SyncRequests.pushApplied(anna, review(hers, "2026-12", "\"worked\":\"Бегала\""));
    SyncRequests.pushApplied(boris, review(his, "2026-12", "\"worked\":\"Плавал\""));

    assertThat(SyncRequests.fields(boris, REVIEW, his)).containsEntry("worked", "Плавал");
  }

  @Test
  void onlyTheCurrentAndThePreviousMonthCanBeAnswered() throws Exception {
    SyncRequests.push(
            anna,
            review(UUID.randomUUID(), "2026-12", "\"worked\":\"Бегала\""),
            review(UUID.randomUUID(), "2026-11", "\"worked\":\"Бегала\""),
            review(UUID.randomUUID(), "2026-10", "\"worked\":\"Бегала\""),
            review(UUID.randomUUID(), "2027-01", "\"worked\":\"Бегала\""))
        .andExpect(
            jsonPath("$.results[*].status", contains("applied", "applied", "rejected", "rejected")))
        .andExpect(jsonPath("$.results[2].code").value("area_rating.month_out_of_range"))
        .andExpect(jsonPath("$.results[3].code").value("area_rating.month_out_of_range"));
  }

  @Test
  void onTheFirstTheMonthBeforeLastIsStillAllowedForADayBehind() throws Exception {
    clock.setToday(LocalDate.of(2026, 12, 1));
    SyncRequests.pushApplied(anna, review(UUID.randomUUID(), "2026-10", "\"worked\":\"Бегала\""));

    clock.setToday(LocalDate.of(2026, 11, 30));
    SyncRequests.pushApplied(anna, review(UUID.randomUUID(), "2026-12", "\"worked\":\"Бегала\""));
  }

  @Test
  void aReviewOfAMonthNowPastCantBeChanged() throws Exception {
    UUID id = UUID.randomUUID();
    clock.setToday(LocalDate.of(2026, 11, 10));
    SyncRequests.pushApplied(anna, review(id, "2026-10", "\"worked\":\"Бегала\""));

    clock.setToday(LocalDate.of(2026, 12, 10));
    SyncRequests.push(
            anna,
            SyncRequests.upsert(REVIEW, id, "{\"worked\":\"Плавала\"}"),
            SyncRequests.delete(REVIEW, id))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("area_rating.month_out_of_range", "area_rating.month_out_of_range")));

    assertThat(SyncRequests.fields(anna, REVIEW, id)).containsEntry("worked", "Бегала");
  }

  @Test
  void aReviewsMonthNeverChanges() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"worked\":\"Бегала\""));

    SyncRequests.pushApplied(anna, review(id, "2026-11", "\"focus\":\"Сон\""));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("month", "2026-12")
        .containsEntry("focus", "Сон");
  }

  @Test
  void answeringAgainAfterADeleteRestoresTheReviewWithOnlyTheNewAnswers() throws Exception {
    // The id is the month's, so a deleted review must come back for the month to be answered.
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"worked\":\"Бегала\""));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));
    SyncRequests.pushApplied(anna, SyncRequests.delete(REVIEW, id));
    assertThat(SyncRequests.change(anna, before, REVIEW, id)).containsEntry("deleted", true);

    SyncRequests.pushApplied(anna, review(id, "2026-12", "\"focus\":\"Сон\""));

    assertThat(SyncRequests.fields(anna, REVIEW, id))
        .containsEntry("worked", null)
        .containsEntry("focus", "Сон");
  }

  @Test
  void restoringADeletedReviewOfAMonthAnsweredUnderAnotherIdIsIgnored() throws Exception {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    SyncRequests.pushApplied(anna, review(first, "2026-12", "\"worked\":\"Бегала\""));
    SyncRequests.pushApplied(anna, SyncRequests.delete(REVIEW, first));
    SyncRequests.pushApplied(anna, review(second, "2026-12", "\"worked\":\"Плавала\""));

    SyncRequests.push(anna, SyncRequests.upsert(REVIEW, first, "{\"focus\":\"Сон\"}"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.fields(anna, REVIEW, second)).containsEntry("worked", "Плавала");
  }

  /** Anna's review of {@code month} with these answers ({@code "worked":"…"}, comma-separated). */
  static String review(UUID id, String month, String answers) {
    return SyncRequests.upsert(REVIEW, id, "{\"month\":\"" + month + "\"," + answers + "}");
  }
}
