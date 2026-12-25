package io.github.aborgatin.familyapp.lessons;

import static io.github.aborgatin.familyapp.LessonOperations.COURSE;
import static io.github.aborgatin.familyapp.LessonOperations.PAYMENT;
import static io.github.aborgatin.familyapp.LessonOperations.courseOf;
import static io.github.aborgatin.familyapp.LessonOperations.courseWith;
import static io.github.aborgatin.familyapp.LessonOperations.payment;
import static io.github.aborgatin.familyapp.LessonOperations.paymentWith;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Payments of Courses through the sync push and pull (spec #330, ticket #334): the {@code
 * course_payment} table. Two {@code Browser}s play Anna's phone and Boris's phone; every test
 * starts on Friday, 25 December 2026, with Маша's Course «Плавание».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class PaymentsSyncTest {

  static final String TODAY = "2026-12-25";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired Writes writes;

  Browser anna;
  Browser boris;
  String annaId;
  String borisId;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();
  final UUID paid = UUID.randomUUID();

  @BeforeEach
  void mashaSwims() throws Exception {
    clock.setToday(LocalDate.parse(TODAY));
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    borisId = SyncRequests.memberId(boris);
    pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        courseOf("childId", masha, swimming, "Плавание", TODAY));
  }

  @Test
  void aPaymentReachesBothMembersWithWhoRecordedIt() throws Exception {
    pushApplied(
        boris,
        paymentWith(paid, swimming, 8, "2026-12-20", ",\"sum\":12500.5,\"currency\":\"RUB\""));

    for (Browser member : new Browser[] {anna, boris}) {
      assertThat(SyncRequests.fields(member, PAYMENT, paid))
          .containsOnly(
              entry("courseId", swimming.toString()),
              entry("lessons", 8),
              entry("sum", 12500.5),
              entry("currency", "RUB"),
              entry("paidDay", "2026-12-20"),
              entry("recordedById", borisId),
              entry("via", null));
    }
  }

  @Test
  void theServerSaysWhoRecordedItWhateverIsPushedAndACorrectionKeepsThem() throws Exception {
    pushApplied(
        boris,
        paymentWith(
            paid,
            swimming,
            8,
            TODAY,
            ",\"recordedById\":\"%s\",\"via\":\"Claude\"".formatted(annaId)));
    pushApplied(anna, SyncRequests.upsert(PAYMENT, paid, "{\"lessons\":4}"));

    assertThat(SyncRequests.fields(anna, PAYMENT, paid))
        .containsEntry("lessons", 4)
        .containsEntry("recordedById", borisId)
        .containsEntry("via", null);
  }

  @Test
  void aPaymentThroughAnAssistantNamesIt() throws Exception {
    writes.push(
        UUID.fromString(annaId),
        "Claude",
        List.of(
            Write.upsert(
                PAYMENT,
                paid,
                Map.of("courseId", swimming.toString(), "lessons", 8, "paidDay", TODAY))));

    assertThat(SyncRequests.fields(boris, PAYMENT, paid))
        .containsEntry("recordedById", annaId)
        .containsEntry("via", "Claude");
  }

  @Test
  void aPaymentWithoutASumTakesTheCurrencyOfThePackage() throws Exception {
    UUID chess = UUID.randomUUID();
    pushApplied(
        anna,
        courseWith("childId", masha, chess, "Шахматы", TODAY, ",\"packageCurrency\":\"RUB\""),
        payment(paid, chess, 1, TODAY));

    assertThat(SyncRequests.fields(anna, PAYMENT, paid))
        .containsEntry("sum", null)
        .containsEntry("currency", "RUB");
  }

  @Test
  void aPaymentKeepsItsSumAndCurrencyWhenThePackageChanges() throws Exception {
    pushApplied(
        anna,
        paymentWith(paid, swimming, 8, TODAY, ",\"sum\":120,\"currency\":\"EUR\""),
        SyncRequests.upsert(
            COURSE,
            swimming,
            "{\"packageLessons\":10,\"packageSum\":15000,\"packageCurrency\":\"RUB\"}"));

    assertThat(SyncRequests.fields(anna, PAYMENT, paid))
        .containsEntry("lessons", 8)
        .containsEntry("sum", 120.0)
        .containsEntry("currency", "EUR");
  }

  @Test
  void aCorrectionSetsOnlyTheFieldsItCarries() throws Exception {
    pushApplied(anna, paymentWith(paid, swimming, 8, TODAY, ",\"sum\":120,\"currency\":\"EUR\""));

    pushApplied(boris, SyncRequests.upsert(PAYMENT, paid, "{\"paidDay\":\"2026-12-24\"}"));
    pushApplied(anna, SyncRequests.upsert(PAYMENT, paid, "{\"sum\":null}"));

    assertThat(SyncRequests.fields(boris, PAYMENT, paid))
        .containsEntry("lessons", 8)
        .containsEntry("sum", null)
        .containsEntry("currency", "EUR")
        .containsEntry("paidDay", "2026-12-24");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "lessons  | 0",
        "lessons  | 101",
        "lessons  | 1.5",
        "lessons  | null",
        "sum      | 0",
        "sum      | -1",
        "sum      | 1000000.01",
        "sum      | 10.005",
        "currency | \"USD\"",
        "currency | null",
        // A day more either way is another device's calendar.
        "paidDay  | \"2026-12-27\"",
        "paidDay  | \"2025-12-23\"",
        "paidDay  | \"вчера\"",
        "paidDay  | null",
      })
  void aValuePastItsLimitIsRejectedNewOrCorrected(String field, String value) throws Exception {
    UUID known = UUID.randomUUID();
    pushApplied(anna, payment(known, swimming, 8, TODAY));

    SyncRequests.push(
            anna,
            paymentWith(paid, swimming, 8, TODAY, ",\"%s\":%s".formatted(field, value)),
            SyncRequests.upsert(PAYMENT, known, "{\"%s\":%s}".formatted(field, value)))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("validation.failed"))))
        .andExpect(jsonPath("$.results[*].params.errors[*].field", contains(field, field)));

    assertThat(SyncRequests.changes(anna, PAYMENT)).hasSize(1);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "lessons | 1",
        "lessons | 100",
        "sum     | 0.01",
        "sum     | 1000000",
        "paidDay | \"2026-12-26\"",
        "paidDay | \"2025-12-24\"",
      })
  void aValueAtItsLimitIsKept(String field, String value) throws Exception {
    pushApplied(anna, paymentWith(paid, swimming, 8, TODAY, ",\"%s\":%s".formatted(field, value)));

    assertThat(SyncRequests.changes(anna, PAYMENT)).hasSize(1);
  }

  @Test
  void aNewPaymentNeedsItsLessonsAndItsDay() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(PAYMENT, paid, "{\"courseId\":\"%s\"}".formatted(swimming)),
            payment(paid, UUID.randomUUID(), 8, TODAY))
        .andExpect(
            jsonPath("$.results[*].code", contains("validation.failed", "lessons.not_found")))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("lessons", "paidDay")))
        .andExpect(jsonPath("$.results[0].params.errors[*].code", everyItem(is("required"))));
  }

  @Test
  void anOldPaymentPushedAgainOrCorrectedKeepsItsDay() throws Exception {
    String recorded = payment(paid, swimming, 8, TODAY);
    pushApplied(anna, recorded);
    clock.setToday(LocalDate.parse("2028-02-01"));

    // The same push after a lost answer, then a correction of the number.
    pushApplied(anna, recorded, SyncRequests.upsert(PAYMENT, paid, "{\"lessons\":7}"));

    assertThat(SyncRequests.changes(anna, PAYMENT)).hasSize(1);
    assertThat(SyncRequests.fields(anna, PAYMENT, paid))
        .containsEntry("lessons", 7)
        .containsEntry("paidDay", TODAY);
  }

  @Test
  void paymentsOfTwoDevicesForTheSameDayAreBothKept() throws Exception {
    pushApplied(anna, payment(paid, swimming, 8, TODAY));
    pushApplied(boris, payment(UUID.randomUUID(), swimming, 8, TODAY));

    assertThat(SyncRequests.changes(anna, PAYMENT)).hasSize(2);
  }

  @Test
  void aDeletedPaymentStaysDeleted() throws Exception {
    pushApplied(anna, payment(paid, swimming, 8, TODAY));
    pushApplied(boris, SyncRequests.delete(PAYMENT, paid));

    SyncRequests.push(anna, SyncRequests.upsert(PAYMENT, paid, "{\"lessons\":4}"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.fields(anna, PAYMENT, paid)).isNull();
  }

  @Test
  void thePaymentsOfAMembersOwnCourseAreTheirsAlone() throws Exception {
    UUID ceramics = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("memberId", annaId, ceramics, "Керамика", TODAY),
        payment(paid, ceramics, 4, TODAY));

    SyncRequests.push(
            boris,
            SyncRequests.upsert(PAYMENT, paid, "{\"lessons\":1}"),
            SyncRequests.delete(PAYMENT, paid),
            payment(UUID.randomUUID(), ceramics, 1, TODAY))
        .andExpect(jsonPath("$.results.length()").value(3))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("lessons.not_found"))));

    assertThat(SyncRequests.change(boris, 0, PAYMENT, paid)).isNull();
    assertThat(SyncRequests.fields(anna, PAYMENT, paid)).containsEntry("lessons", 4);
  }

  @Test
  void deletingTheCourseOrItsChildDeletesItsPayments() throws Exception {
    UUID chess = UUID.randomUUID();
    UUID forChess = UUID.randomUUID();
    pushApplied(
        anna,
        payment(paid, swimming, 8, TODAY),
        courseOf("childId", masha, chess, "Шахматы", TODAY),
        payment(forChess, chess, 8, TODAY));

    pushApplied(anna, SyncRequests.delete(COURSE, swimming));

    assertThat(SyncRequests.fields(boris, PAYMENT, paid)).isNull();
    assertThat(SyncRequests.fields(boris, PAYMENT, forChess)).isNotNull();
    SyncRequests.push(boris, payment(UUID.randomUUID(), swimming, 8, TODAY))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    pushApplied(anna, SyncRequests.delete("child", masha));
    assertThat(SyncRequests.fields(boris, PAYMENT, forChess)).isNull();
  }
}
