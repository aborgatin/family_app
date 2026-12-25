package io.github.aborgatin.familyapp.lessons;

import static io.github.aborgatin.familyapp.LessonOperations.addedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.cancelledLesson;
import static io.github.aborgatin.familyapp.LessonOperations.courseBreak;
import static io.github.aborgatin.familyapp.LessonOperations.courseWith;
import static io.github.aborgatin.familyapp.LessonOperations.payment;
import static io.github.aborgatin.familyapp.LessonOperations.paymentWith;
import static io.github.aborgatin.familyapp.LessonOperations.schedule;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.family.Person;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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
 * The Courses as other modules read them ({@link Courses}, ticket #339), written through the sync
 * push. The rule itself is {@link LessonsRuleCasesTest}'s; here is what of the stored rows reaches
 * it, and who sees which Course. Every test starts on Friday, 25 December 2026.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class CoursesTest {

  static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired Courses courses;

  Browser anna;
  UUID annaId;
  UUID borisId;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();
  final UUID ceramics = UUID.randomUUID();

  @BeforeEach
  void mashaIsAChildOfTheFamily() throws Exception {
    clock.setToday(TODAY);
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    annaId = UUID.fromString(SyncRequests.memberId(anna));
    borisId = UUID.fromString(SyncRequests.memberId(SyncRequests.loginBoris(mvc, jdbc)));
    pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"));
  }

  @Test
  void aCourseComesWithItsCountItsLessonsAndItsPayments() throws Exception {
    UUID added = UUID.randomUUID();
    UUID paid = UUID.randomUUID();
    UUID paidEarlier = UUID.randomUUID();
    UUID deleted = UUID.randomUUID();
    // Fridays from 4 December: the 4th cancelled, one added on the 9th, the 11th in a Break.
    course("childId", masha, swimming, "Плавание", ",\"packageSum\":120,\"alreadyPaid\":-1");
    pushApplied(
        anna,
        cancelledLesson(swimming, "2026-12-04", true),
        addedLesson(added, swimming, "2026-12-09"),
        courseBreak(UUID.randomUUID(), swimming, "2026-12-10", "2026-12-12"),
        payment(paidEarlier, swimming, 1, "2026-12-07"),
        paymentWith(paid, swimming, 2, "2026-12-09", ",\"sum\":30.5,\"currency\":\"RUB\""),
        payment(deleted, swimming, 8, "2026-12-25"),
        SyncRequests.delete("course_payment", deleted));

    CourseOverview course = courses.seenBy(borisId).get(0);

    assertThat(course.id()).isEqualTo(swimming);
    assertThat(course.person()).isEqualTo(new Person(null, masha));
    assertThat(course.name()).isEqualTo("Плавание");
    assertThat(course.packageLessons()).isEqualTo(8);
    assertThat(course.packageSum()).isEqualByComparingTo("120");
    assertThat(course.packageCurrency()).isEqualTo(Currency.EUR);
    assertThat(course.finishedDay()).isNull();
    assertThat(course.standing())
        .isEqualTo(
            new CourseStanding(
                -1, // −1 + 1 + 2 − the 4th, the 9th and the 18th
                true,
                List.of(lesson("2026-12-25"), lesson("2027-01-01"), lesson("2027-01-08")),
                List.of(
                    lesson("2026-12-18"),
                    new Lesson(LocalDate.of(2026, 12, 9), null, added, false, false),
                    new Lesson(LocalDate.of(2026, 12, 4), null, null, true, true))));
    assertThat(course.payments())
        .containsExactly(
            new CourseOverview.Payment(
                paid,
                LocalDate.of(2026, 12, 9),
                2,
                new BigDecimal("30.50"),
                Currency.RUB,
                annaId,
                null),
            new CourseOverview.Payment(
                paidEarlier, LocalDate.of(2026, 12, 7), 1, null, Currency.EUR, annaId, null));
  }

  @Test
  void aMemberSeesTheChildrensCoursesAndTheirOwnByName() throws Exception {
    course("childId", masha, swimming, "Плавание", "");
    course("memberId", annaId, ceramics, "Керамика", "");
    course("childId", masha, UUID.randomUUID(), "Ёлочные игрушки", "");
    course("childId", masha, UUID.randomUUID(), "Дзюдо", "");

    assertThat(courses.seenBy(annaId))
        .extracting(CourseOverview::name)
        .containsExactly("Дзюдо", "Ёлочные игрушки", "Керамика", "Плавание");
    assertThat(courses.seenBy(borisId))
        .extracting(CourseOverview::name)
        .containsExactly("Дзюдо", "Ёлочные игрушки", "Плавание");
  }

  @Test
  void aFinishedCourseIsSeenWithItsLastDayAndADeletedOneIsNot() throws Exception {
    course("childId", masha, swimming, "Плавание", "");
    course("memberId", annaId, ceramics, "Керамика", "");
    pushApplied(
        anna,
        SyncRequests.upsert("course", swimming, "{\"finishedDay\":\"2026-12-20\"}"),
        SyncRequests.delete("course", ceramics));

    List<CourseOverview> seen = courses.seenBy(annaId);

    assertThat(seen).extracting(CourseOverview::id).containsExactly(swimming);
    assertThat(seen.get(0).finishedDay()).isEqualTo("2026-12-20");
    assertThat(seen.get(0).standing().next()).isEmpty();
  }

  @Test
  void aResumedCourseIsDueAgainOnlyFromItsNextLesson() throws Exception {
    course("childId", masha, swimming, "Плавание", "");
    clock.setToday(LocalDate.of(2026, 12, 24));
    assertThat(courses.seenBy(annaId).get(0).standing().due()).isTrue();

    pushApplied(anna, SyncRequests.upsert("course", swimming, "{\"resumedDay\":\"2026-12-24\"}"));

    assertThat(courses.seenBy(annaId).get(0).standing().due()).isFalse();
    clock.setToday(TODAY);
    assertThat(courses.seenBy(annaId).get(0).standing().due()).isTrue();
  }

  /** On 4 December Anna creates a Course on Fridays from that day; then it is today again. */
  private void course(String personField, Object person, UUID id, String name, String more)
      throws Exception {
    String day = "2026-12-04";
    clock.setToday(LocalDate.parse(day));
    pushApplied(
        anna,
        courseWith(personField, person, id, name, day, more),
        schedule(NameBasedId.of(id, day), id, day, 5));
    clock.setToday(TODAY);
  }

  private static Lesson lesson(String day) {
    return new Lesson(LocalDate.parse(day), null, null, false, false);
  }
}
