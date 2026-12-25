package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.LessonOperations.CHANGE;
import static io.github.aborgatin.familyapp.LessonOperations.PAYMENT;
import static io.github.aborgatin.familyapp.LessonOperations.addedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.cancelledLesson;
import static io.github.aborgatin.familyapp.LessonOperations.courseBreak;
import static io.github.aborgatin.familyapp.LessonOperations.courseWith;
import static io.github.aborgatin.familyapp.LessonOperations.movedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.payment;
import static io.github.aborgatin.familyapp.LessonOperations.schedule;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.mcp.McpClients.actions;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.callRaw;
import static io.github.aborgatin.familyapp.mcp.McpClients.claudeTokenOf;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpClients.summaries;
import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Lessons tools (spec #330, ticket #340) called through the MCP Java SDK's client as the
 * connected Member: {@code list_courses}, {@code get_course}, {@code record_payment}, {@code
 * change_lesson} and {@code add_lesson}. The writes go through the sync push and each records an
 * Assistant action; the reads record none. Every test starts on Friday, 25 December 2026, with a
 * Course of Fridays since the 4th.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpLessonsToolsTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  String annaId;
  String borisId;
  McpClients clients;
  McpSyncClient claude;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();

  @BeforeEach
  void mashaSwimsOnFridays() throws Exception {
    clients = new McpClients(mvc, port);
    clock.setToday(TODAY);
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    borisId = SyncRequests.memberId(boris);
    pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"));
    course(anna, "childId", masha, swimming, "Плавание", ",\"packageSum\":120,\"alreadyPaid\":3");
    claude = clients.assistantOf(anna);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void listCoursesGivesEachWithItsPersonItsCountAndItsNextLessons() throws Exception {
    UUID ceramics = UUID.randomUUID();
    course(anna, "memberId", annaId, ceramics, "Керамика", "");

    String answer = call(claude, "list_courses", Map.of());

    assertThat(JsonPath.<List<Object>>read(answer, "$.finishedCourses")).isEmpty();
    assertThat(JsonPath.<List<String>>read(answer, "$.courses[*].name"))
        .containsExactly("Керамика", "Плавание");
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.courses[0].person"))
        .isEqualTo(Map.of("kind", "me", "id", annaId, "name", "Анна"));
    assertThat(JsonPath.<Integer>read(answer, "$.courses[0].left")).isEqualTo(-3);
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.courses[0].package"))
        .isEqualTo(Map.of("lessons", 8));
    Map<String, Object> swims = JsonPath.read(answer, "$.courses[1]");
    assertThat(swims)
        .containsOnlyKeys(
            "id", "name", "person", "left", "paymentDue", "package", "nextLessons", "url")
        .containsEntry("id", swimming.toString())
        .containsEntry("person", Map.of("kind", "child", "id", masha.toString(), "name", "Маша"))
        .containsEntry("left", 0)
        .containsEntry("paymentDue", true)
        .containsEntry("package", Map.of("lessons", 8, "sum", 120.0, "currency", "EUR"));
    assertThat(JsonPath.<List<Map<String, Object>>>read(answer, "$.courses[1].nextLessons"))
        .containsExactly(
            Map.of("id", lessonOf("2026-12-25"), "day", "2026-12-25", "cancelled", false),
            Map.of("id", lessonOf("2027-01-01"), "day", "2027-01-01", "cancelled", false),
            Map.of("id", lessonOf("2027-01-08"), "day", "2027-01-08", "cancelled", false));
    assertThat(swims.get("url").toString()).endsWith("/lessons/" + swimming);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void aFinishedCourseIsToldApartFromTheCurrentOnes() throws Exception {
    UUID chess = UUID.randomUUID();
    course(anna, "childId", masha, chess, "Шахматы", "");
    pushApplied(anna, SyncRequests.upsert("course", chess, "{\"finishedDay\":\"2026-12-20\"}"));

    String answer = call(claude, "list_courses", Map.of());

    assertThat(JsonPath.<List<String>>read(answer, "$.courses[*].name"))
        .containsExactly("Плавание");
    assertThat(JsonPath.<List<String>>read(answer, "$.finishedCourses[*].name"))
        .containsExactly("Шахматы");
    assertThat(JsonPath.<String>read(answer, "$.finishedCourses[0].finished"))
        .isEqualTo("2026-12-20");
    assertThat(JsonPath.<String>read(getCourse(chess), "$.course.finished"))
        .isEqualTo("2026-12-20");
  }

  @Test
  void getCourseGivesItsHistoryNewestFirstALessonAboveAPaymentOfTheDay() throws Exception {
    UUID added = UUID.randomUUID();
    pushApplied(
        boris,
        payment(UUID.randomUUID(), swimming, 2, "2026-12-18"),
        cancelledLesson(swimming, "2026-12-11", true),
        movedLesson(swimming, "2026-12-04", "2026-12-07"),
        addedLesson(added, swimming, "2026-12-09"));

    String answer = getCourse(swimming);

    assertThat(JsonPath.<Integer>read(answer, "$.course.left")).isEqualTo(1);
    assertThat(JsonPath.<List<Map<String, Object>>>read(answer, "$.course.nextLessons")).hasSize(3);
    List<Map<String, Object>> history = JsonPath.read(answer, "$.history");
    assertThat(history).hasSize(5);
    assertThat(history.get(0))
        .isEqualTo(
            Map.of(
                "kind",
                "lesson",
                "id",
                lessonOf("2026-12-18"),
                "day",
                "2026-12-18",
                "cancelled",
                false));
    assertThat(history.get(1))
        .containsEntry("kind", "payment")
        .containsEntry("day", "2026-12-18")
        .containsEntry("lessons", 2)
        .containsEntry("recordedBy", Map.of("id", borisId, "name", "Борис"))
        .doesNotContainKeys("sum", "currency", "via");
    assertThat(history.get(2))
        .containsEntry("id", lessonOf("2026-12-11"))
        .containsEntry("cancelled", true)
        .containsEntry("stillCounts", true);
    assertThat(history.get(3)).containsEntry("id", added.toString()).containsEntry("added", true);
    assertThat(history.get(4))
        .containsEntry("id", lessonOf("2026-12-04"))
        .containsEntry("day", "2026-12-07")
        .containsEntry("movedFrom", "2026-12-04");
    assertThat(JsonPath.<Boolean>read(answer, "$.moreHistory")).isFalse();

    String shorter =
        call(claude, "get_course", Map.of("courseId", swimming.toString(), "historyLimit", 2));
    assertThat(JsonPath.<List<Object>>read(shorter, "$.history")).isEqualTo(history.subList(0, 2));
    assertThat(JsonPath.<Boolean>read(shorter, "$.moreHistory")).isTrue();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void theOtherMembersOwnCourseIsNeitherSeenNorChanged() throws Exception {
    UUID guitar = UUID.randomUUID();
    course(boris, "memberId", borisId, guitar, "Гитара", "");
    UUID finished = UUID.randomUUID();
    course(boris, "memberId", borisId, finished, "Гитара летом", "");
    pushApplied(boris, SyncRequests.upsert("course", finished, "{\"finishedDay\":\"2026-12-25\"}"));
    // Already there, so a call that writes nothing would answer them.
    pushApplied(
        boris,
        payment(UUID.randomUUID(), guitar, 8, "2026-12-25"),
        addedLesson(UUID.randomUUID(), guitar, "2026-12-30"));
    long version = SyncRequests.version(SyncRequests.pull(boris, 0));
    String lesson = NameBasedId.of(guitar, "2026-12-25").toString();

    assertThat(call(claude, "list_courses", Map.of())).doesNotContain("Гитара");
    for (UUID unseen : List.of(guitar, finished, UUID.randomUUID())) {
      String id = unseen.toString();
      for (String refused :
          List.of(
              error(claude, "get_course", Map.of("courseId", id)),
              error(claude, "record_payment", Map.of("courseId", id)),
              error(
                  claude,
                  "change_lesson",
                  Map.of("courseId", id, "lessonId", lesson, "action", "cancel")),
              error(
                  claude,
                  "change_lesson",
                  Map.of("courseId", id, "lessonId", lesson, "action", "restore")),
              error(claude, "add_lesson", Map.of("courseId", id, "day", "2026-12-30")))) {
        assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("lessons.not_found");
        assertThat(JsonPath.<String>read(refused, "$.message"))
            .isEqualTo("Такого занятия нет или оно вам не видно. Возьмите id из list_courses.");
      }
    }
    assertThat(SyncRequests.version(SyncRequests.pull(boris, 0))).isEqualTo(version);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void recordPaymentTakesTheUsualPackageTodayAsTheMemberThroughTheAssistant() throws Exception {
    String answer = call(claude, "record_payment", Map.of("courseId", swimming.toString()));

    UUID id = UUID.fromString(JsonPath.read(answer, "$.payment.id"));
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.payment"))
        .isEqualTo(
            Map.of(
                "kind",
                "payment",
                "id",
                id.toString(),
                "day",
                "2026-12-25",
                "lessons",
                8,
                "sum",
                120.0,
                "currency",
                "EUR",
                "recordedBy",
                Map.of("id", annaId, "name", "Анна"),
                "via",
                "Claude"));
    assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    assertThat(JsonPath.<Integer>read(answer, "$.course.left")).isEqualTo(8);
    assertThat(JsonPath.<Boolean>read(answer, "$.course.paymentDue")).isFalse();
    // What another device pulls, and the history reads «через Claude» from.
    assertThat(SyncRequests.fields(boris, PAYMENT, id))
        .containsEntry("courseId", swimming.toString())
        .containsEntry("lessons", 8)
        .containsEntry("sum", 120.0)
        .containsEntry("currency", "EUR")
        .containsEntry("paidDay", "2026-12-25")
        .containsEntry("recordedById", annaId)
        .containsEntry("via", "Claude");
    assertThat(summaries(anna)).containsExactly("Записал оплату «Плавание»: 8 уроков — Маша");
    assertThat(actions(anna, "url").get(0)).endsWith("/lessons/" + swimming);
  }

  @Test
  void recordPaymentTakesWhatTheMemberSaid() throws Exception {
    String answer =
        call(
            claude,
            "record_payment",
            paymentOf(Map.of("lessons", 1, "sum", 1500.5, "currency", "RUB", "day", "2026-12-20")));
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.payment"))
        .containsEntry("lessons", 1)
        .containsEntry("sum", 1500.5)
        .containsEntry("currency", "RUB")
        .containsEntry("day", "2026-12-20");

    // The usual sum is for the usual number of Lessons: of another number it isn't known.
    String fewer = call(claude, "record_payment", paymentOf(Map.of("lessons", 4)));
    assertThat(JsonPath.<Map<String, Object>>read(fewer, "$.payment")).doesNotContainKey("sum");

    String without =
        callRaw(
            port,
            claudeTokenOf(mvc, anna),
            "record_payment",
            "{\"courseId\":\"%s\",\"sum\":null}".formatted(swimming));
    assertThat(JsonPath.<Map<String, Object>>read(without, "$.payment"))
        .containsEntry("lessons", 8)
        .doesNotContainKey("sum");
    assertThat(summaries(anna)).contains("Записал оплату «Плавание»: 1 урок — Маша");
  }

  @Test
  void recordPaymentForAPastDayInACourseInDebtWithoutAUsualSum() throws Exception {
    UUID ceramics = UUID.randomUUID();
    course(anna, "memberId", annaId, ceramics, "Керамика", "");

    String part =
        call(
            claude,
            "record_payment",
            Map.of("courseId", ceramics.toString(), "lessons", 1, "day", "2026-12-20"));

    // Three Lessons are owed. Paid before today's Lesson, and still in debt: due today all the
    // same.
    assertThat(JsonPath.<Map<String, Object>>read(part, "$.payment"))
        .containsEntry("day", "2026-12-20")
        .containsEntry("lessons", 1)
        .doesNotContainKeys("sum", "currency");
    assertThat(JsonPath.<Integer>read(part, "$.course.left")).isEqualTo(-2);
    assertThat(JsonPath.<Boolean>read(part, "$.course.paymentDue")).isTrue();

    String usual =
        call(
            claude, "record_payment", Map.of("courseId", ceramics.toString(), "day", "2026-12-21"));

    assertThat(JsonPath.<Map<String, Object>>read(usual, "$.payment"))
        .containsEntry("lessons", 8)
        .doesNotContainKeys("sum", "currency");
    assertThat(JsonPath.<Integer>read(usual, "$.course.left")).isEqualTo(6);
    assertThat(JsonPath.<Boolean>read(usual, "$.course.paymentDue")).isFalse();
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Записал оплату «Керамика»: 1 урок", "Записал оплату «Керамика»: 8 уроков");
  }

  @Test
  void aPaymentRecordedAgainAfterALostAnswerIsOne() throws Exception {
    String first = call(claude, "record_payment", paymentOf(Map.of()));

    String again = call(claude, "record_payment", paymentOf(Map.of("sum", 120, "lessons", 8)));

    assertThat(JsonPath.<Boolean>read(again, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(again, "$.payment.id"))
        .isEqualTo(JsonPath.<String>read(first, "$.payment.id"));
    assertThat(SyncRequests.changes(boris, PAYMENT)).hasSize(1);
    assertThat(summaries(anna)).hasSize(1);

    for (Map<String, Object> other :
        List.<Map<String, Object>>of(
            Map.of("sum", 121),
            Map.of("sum", 120, "currency", "RUB"),
            Map.of("day", "2026-12-24"),
            Map.of("lessons", 7, "sum", 120))) {
      assertThat(
              JsonPath.<Boolean>read(
                  call(claude, "record_payment", paymentOf(other)), "$.existing"))
          .as(other.toString())
          .isFalse();
    }
    assertThat(SyncRequests.changes(boris, PAYMENT)).hasSize(5);
  }

  @Test
  void recordPaymentKeepsTheAppsLimits() throws Exception {
    assertInvalid("record_payment", paymentOf(Map.of("lessons", 0)), "lessons");
    assertInvalid("record_payment", paymentOf(Map.of("lessons", 101)), "lessons");
    assertInvalid("record_payment", paymentOf(Map.of("sum", 0)), "sum");
    assertInvalid("record_payment", paymentOf(Map.of("sum", 10.123)), "sum");
    assertInvalid("record_payment", paymentOf(Map.of("sum", 1_000_001)), "sum");
    assertInvalid("record_payment", paymentOf(Map.of("sum", 10, "currency", "USD")), "currency");
    // The usual sum is in the usual currency.
    assertInvalid("record_payment", paymentOf(Map.of("currency", "RUB")), "sum");
    assertInvalid("record_payment", paymentOf(Map.of("day", "2026-12-26")), "day");
    assertInvalid("record_payment", paymentOf(Map.of("day", "2025-12-24")), "day");
    assertThat(SyncRequests.changes(boris, PAYMENT)).isEmpty();
    assertThat(summaries(anna)).isEmpty();

    call(claude, "record_payment", paymentOf(Map.of("day", "2025-12-25")));
  }

  @Test
  void aLessonIsCancelledAndPutBack() throws Exception {
    String cancelled = change("2027-01-01", Map.of("action", "cancel"));

    assertThat(JsonPath.<Map<String, Object>>read(cancelled, "$.course.nextLessons[1]"))
        .isEqualTo(
            Map.of(
                "id",
                lessonOf("2027-01-01"),
                "day",
                "2027-01-01",
                "cancelled",
                true,
                "stillCounts",
                false));
    // The same row a device writes, so two of them make one.
    assertThat(SyncRequests.fields(boris, CHANGE, UUID.fromString(lessonOf("2027-01-01"))))
        .containsEntry("courseId", swimming.toString())
        .containsEntry("scheduledDay", "2027-01-01")
        .containsEntry("day", "2027-01-01")
        .containsEntry("cancelled", true);

    String back = change("2027-01-01", Map.of("action", "restore"));

    assertThat(JsonPath.<Map<String, Object>>read(back, "$.course.nextLessons[1]"))
        .isEqualTo(Map.of("id", lessonOf("2027-01-01"), "day", "2027-01-01", "cancelled", false));
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Вернул урок «Плавание» 1 января — Маша", "Отменил урок «Плавание» 1 января — Маша");
    assertThat(actions(anna, "url").get(0)).endsWith("/lessons/" + swimming);
  }

  @Test
  void aCancelledPastLessonGivesThePaidOneBackUnlessItStillCounts() throws Exception {
    String charged = change("2026-12-18", Map.of("action", "cancel", "stillCounts", true));
    assertThat(JsonPath.<Integer>read(charged, "$.course.left")).isZero();

    String kept = change("2026-12-18", Map.of("action", "cancel"));

    assertThat(JsonPath.<Integer>read(kept, "$.course.left")).isEqualTo(1);
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Отменил урок «Плавание» 18 декабря — Маша",
            "Отменил урок «Плавание» 18 декабря, списав его — Маша");
  }

  @Test
  void aLessonIsMovedKeepsItsIdAndIsPutBackOnItsDay() throws Exception {
    String moved = change("2026-12-25", Map.of("action", "move", "day", "2026-12-29"));

    assertThat(JsonPath.<Map<String, Object>>read(moved, "$.course.nextLessons[0]"))
        .isEqualTo(
            Map.of(
                "id",
                lessonOf("2026-12-25"),
                "day",
                "2026-12-29",
                "movedFrom",
                "2026-12-25",
                "cancelled",
                false));

    change("2026-12-25", Map.of("action", "cancel"));
    assertThat(SyncRequests.fields(boris, CHANGE, UUID.fromString(lessonOf("2026-12-25"))))
        .containsEntry("day", "2026-12-29")
        .containsEntry("cancelled", true);

    String back = change("2026-12-25", Map.of("action", "restore"));

    assertThat(JsonPath.<Map<String, Object>>read(back, "$.course.nextLessons[0]"))
        .isEqualTo(Map.of("id", lessonOf("2026-12-25"), "day", "2026-12-25", "cancelled", false));
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Вернул урок «Плавание» 25 декабря — Маша",
            "Отменил урок «Плавание» 29 декабря — Маша",
            "Перенёс урок «Плавание» с 25 декабря на 29 декабря — Маша");
  }

  /** What takes the Lesson of 8 January away from its day in the schedule. */
  static Stream<Arguments> aMovedLessonWhoseDayHasNoneAnyMoreIsPutBackWhereItWasMoved() {
    return Stream.of(
        Arguments.of(
            "a Break",
            (Function<UUID, String>)
                course -> courseBreak(UUID.randomUUID(), course, "2027-01-07", "2027-01-09")),
        Arguments.of(
            "a new schedule",
            (Function<UUID, String>)
                course -> schedule(NameBasedId.of(course, "2027-01-05"), course, "2027-01-05", 1)),
        Arguments.of(
            "finishing",
            (Function<UUID, String>)
                course ->
                    SyncRequests.upsert("course", course, "{\"finishedDay\":\"2026-12-25\"}")));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource
  void aMovedLessonWhoseDayHasNoneAnyMoreIsPutBackWhereItWasMoved(
      String name, Function<UUID, String> takesItsDayAway) throws Exception {
    change("2027-01-08", Map.of("action", "move", "day", "2026-12-23"));
    change("2027-01-08", Map.of("action", "cancel"));
    pushApplied(anna, takesItsDayAway.apply(swimming));

    String back = change("2027-01-08", Map.of("action", "restore"));

    // The 4th, the 11th, the 18th and this one of the three paid for.
    assertThat(JsonPath.<Integer>read(back, "$.course.left")).isEqualTo(-1);
    assertThat(JsonPath.<Map<String, Object>>read(getCourse(swimming), "$.history[0]"))
        .isEqualTo(
            Map.of(
                "kind",
                "lesson",
                "id",
                lessonOf("2027-01-08"),
                "day",
                "2026-12-23",
                "movedFrom",
                "2027-01-08",
                "cancelled",
                false));
    assertThat(summaries(anna)).contains("Вернул урок «Плавание» 23 декабря — Маша");

    long version = SyncRequests.version(SyncRequests.pull(boris, 0));
    change("2027-01-08", Map.of("action", "restore"));
    assertThat(SyncRequests.version(SyncRequests.pull(boris, 0))).isEqualTo(version);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("aMovedLessonWhoseDayHasNoneAnyMoreIsPutBackWhereItWasMoved")
  void aMovedLessonWhoseDayHasNoneAnyMoreMovedAgainToADayThatKeepsItIsStillThatLesson(
      String name, Function<UUID, String> takesItsDayAway) throws Exception {
    change("2027-01-08", Map.of("action", "move", "day", "2026-12-23"));
    pushApplied(anna, takesItsDayAway.apply(swimming));

    String moved = change("2027-01-08", Map.of("action", "move", "day", "2026-12-22"));

    // The 4th, the 11th, the 18th and this one of the three paid for.
    assertThat(JsonPath.<Integer>read(moved, "$.course.left")).isEqualTo(-1);
    assertThat(JsonPath.<Map<String, Object>>read(getCourse(swimming), "$.history[0]"))
        .containsEntry("id", lessonOf("2027-01-08"))
        .containsEntry("day", "2026-12-22")
        .containsEntry("movedFrom", "2027-01-08");
    assertThat(SyncRequests.changes(boris, CHANGE)).hasSize(1);
  }

  @Test
  void aLessonMovedAgainOutOfABreakIsOneLessonOnceTheBreakIsRemoved() throws Exception {
    UUID holidays = UUID.randomUUID();
    change("2026-12-25", Map.of("action", "move", "day", "2026-12-23"));
    pushApplied(anna, courseBreak(holidays, swimming, "2026-12-24", "2026-12-26"));
    change("2026-12-25", Map.of("action", "move", "day", "2026-12-22"));

    pushApplied(anna, SyncRequests.delete("course_break", holidays));

    String course = getCourse(swimming);
    // The 4th, the 11th, the 18th and the 22nd of the three paid for; none on the 25th.
    assertThat(JsonPath.<Integer>read(course, "$.course.left")).isEqualTo(-1);
    assertThat(JsonPath.<List<String>>read(course, "$.course.nextLessons[*].day"))
        .containsExactly("2027-01-01", "2027-01-08", "2027-01-15");
  }

  @ParameterizedTest
  @CsvSource({"BREAK, 2027-01-08", "BREAK, 2027-01-07", "SCHEDULE, 2027-01-08"})
  void aMovedLessonWhoseDayHasNoneAnyMoreIsAnAddedOneOnceMovedAgain(String takenBy, String day)
      throws Exception {
    change("2027-01-08", Map.of("action", "move", "day", "2026-12-23"));
    pushApplied(
        anna,
        takenBy.equals("BREAK")
            ? courseBreak(UUID.randomUUID(), swimming, "2027-01-07", "2027-01-09")
            : schedule(NameBasedId.of(swimming, "2027-01-05"), swimming, "2027-01-05"));

    String moved = change("2027-01-08", Map.of("action", "move", "day", day));

    // It has left the 23rd, the 4th, 11th and 18th of the three paid for stay.
    assertThat(JsonPath.<Integer>read(moved, "$.course.left")).isZero();
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                moved, "$.course.nextLessons[?(@.day == '%s')]".formatted(day)))
        .singleElement()
        .satisfies(
            lesson ->
                assertThat(lesson)
                    .containsEntry("added", true)
                    .containsEntry("cancelled", false)
                    .doesNotContainKey("movedFrom"));
    assertThat(summaries(anna)).hasSize(2);

    // A call repeated after a lost answer adds no second one.
    long version = SyncRequests.version(SyncRequests.pull(boris, 0));
    String again =
        error(claude, "change_lesson", lesson("2027-01-08", Map.of("action", "move", "day", day)));
    assertThat(JsonPath.<String>read(again, "$.code")).isEqualTo("lessons.lesson_not_found");
    assertThat(SyncRequests.version(SyncRequests.pull(boris, 0))).isEqualTo(version);
  }

  @Test
  void aMovedLessonIsNotMovedBackAfterTheLastDayOfAFinishedCourse() throws Exception {
    change("2027-01-08", Map.of("action", "move", "day", "2026-12-23"));
    pushApplied(anna, SyncRequests.upsert("course", swimming, "{\"finishedDay\":\"2026-12-25\"}"));

    assertInvalid(
        "change_lesson",
        lesson("2027-01-08", Map.of("action", "move", "day", "2027-01-08")),
        "day");
  }

  @Test
  void aLessonThatIsAlreadySoWritesAndLogsNothing() throws Exception {
    change("2026-12-25", Map.of("action", "restore"));
    change("2026-12-25", Map.of("action", "move", "day", "2026-12-25"));
    assertThat(SyncRequests.changes(boris, CHANGE)).isEmpty();
    change("2026-12-25", Map.of("action", "move", "day", "2026-12-29"));
    long version = SyncRequests.version(SyncRequests.pull(boris, 0));

    change("2026-12-25", Map.of("action", "move", "day", "2026-12-29"));

    assertThat(SyncRequests.version(SyncRequests.pull(boris, 0))).isEqualTo(version);
    assertThat(summaries(anna)).hasSize(1);
  }

  @Test
  void changeLessonKeepsTheAppsLimits() throws Exception {
    assertInvalid("change_lesson", lesson("2026-12-25", Map.of("action", "move")), "day");
    assertInvalid("change_lesson", lesson("2026-12-25", Map.of("action", "delete")), "action");
    assertInvalid(
        "change_lesson",
        lesson("2026-12-25", Map.of("action", "cancel", "day", "2026-12-29")),
        "day");
    assertInvalid(
        "change_lesson",
        lesson("2026-12-25", Map.of("action", "restore", "stillCounts", true)),
        "stillCounts");
    for (String day : List.of("2026-12-03", "2027-12-26")) {
      assertInvalid(
          "change_lesson", lesson("2026-12-25", Map.of("action", "move", "day", day)), "day");
    }
    String unknown =
        error(claude, "change_lesson", lesson("2026-12-24", Map.of("action", "cancel")));
    assertThat(JsonPath.<String>read(unknown, "$.code")).isEqualTo("lessons.lesson_not_found");
    assertThat(JsonPath.<String>read(unknown, "$.message")).contains("get_course");
    assertThat(SyncRequests.changes(boris, CHANGE)).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void aLessonIsAddedOnceAndCanBeMovedAndCancelled() throws Exception {
    String answer = add("2026-12-30");

    String id = JsonPath.read(answer, "$.lesson.id");
    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.lesson"))
        .isEqualTo(Map.of("id", id, "day", "2026-12-30", "added", true, "cancelled", false));
    assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    assertThat(SyncRequests.fields(boris, CHANGE, UUID.fromString(id)))
        .containsEntry("courseId", swimming.toString())
        .containsEntry("scheduledDay", null)
        .containsEntry("day", "2026-12-30");

    String again = add("2026-12-30");
    assertThat(JsonPath.<Boolean>read(again, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(again, "$.lesson.id")).isEqualTo(id);
    assertThat(SyncRequests.changes(boris, CHANGE)).hasSize(1);

    Map<String, Object> lesson = Map.of("courseId", swimming.toString(), "lessonId", id);
    call(claude, "change_lesson", with(lesson, Map.of("action", "move", "day", "2026-12-31")));
    call(claude, "change_lesson", with(lesson, Map.of("action", "cancel")));
    assertThat(SyncRequests.fields(boris, CHANGE, UUID.fromString(id)))
        .containsEntry("day", "2026-12-31")
        .containsEntry("cancelled", true);
    call(claude, "change_lesson", with(lesson, Map.of("action", "restore")));
    assertThat(SyncRequests.fields(boris, CHANGE, UUID.fromString(id)))
        .containsEntry("day", "2026-12-31")
        .containsEntry("cancelled", false);
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Вернул урок «Плавание» 31 декабря — Маша",
            "Отменил урок «Плавание» 31 декабря — Маша",
            "Перенёс урок «Плавание» с 30 декабря на 31 декабря — Маша",
            "Добавил урок «Плавание» 30 декабря — Маша");
  }

  @Test
  void addLessonKeepsTheAppsLimits() throws Exception {
    Map<String, Object> course = Map.of("courseId", swimming.toString());
    assertInvalid("add_lesson", course, "day");
    assertInvalid("add_lesson", with(course, Map.of("day", "2026-12-03")), "day");
    assertInvalid("add_lesson", with(course, Map.of("day", "2027-12-26")), "day");

    assertThat(SyncRequests.changes(boris, CHANGE)).isEmpty();
  }

  @Test
  void addLessonRefusesAFinishedCourse() throws Exception {
    add("2026-12-19");
    pushApplied(anna, SyncRequests.upsert("course", swimming, "{\"finishedDay\":\"2026-12-20\"}"));

    for (String day : List.of("2026-12-19", "2026-12-20", "2026-12-21")) {
      String refused =
          error(claude, "add_lesson", Map.of("courseId", swimming.toString(), "day", day));

      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("lessons.course_finished");
      assertThat(JsonPath.<Map<String, Object>>read(refused, "$.params"))
          .isEqualTo(Map.of("courseId", swimming.toString()));
      assertThat(JsonPath.<String>read(refused, "$.message"))
          .isEqualTo(
              "Занятие завершено: урок в него не добавить. Возобновить занятие можно в"
                  + " приложении.");
    }
    assertThat(SyncRequests.changes(boris, CHANGE)).hasSize(1);
    assertThat(summaries(anna)).hasSize(1);
  }

  private String getCourse(UUID id) {
    return call(claude, "get_course", Map.of("courseId", id.toString()));
  }

  private String add(String day) {
    return call(claude, "add_lesson", Map.of("courseId", swimming.toString(), "day", day));
  }

  /** {@code change_lesson} of the Lesson the schedule has on {@code scheduledDay}. */
  private String change(String scheduledDay, Map<String, Object> more) {
    return call(claude, "change_lesson", lesson(scheduledDay, more));
  }

  private Map<String, Object> lesson(String scheduledDay, Map<String, Object> more) {
    return with(Map.of("courseId", swimming.toString(), "lessonId", lessonOf(scheduledDay)), more);
  }

  private Map<String, Object> paymentOf(Map<String, Object> more) {
    return with(Map.of("courseId", swimming.toString()), more);
  }

  private static Map<String, Object> with(Map<String, Object> some, Map<String, Object> more) {
    Map<String, Object> all = new HashMap<>(some);
    all.putAll(more);
    return all;
  }

  private void assertInvalid(String tool, Map<String, Object> arguments, String field) {
    String refused = error(claude, tool, arguments);
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<List<String>>read(refused, "$.params.errors[*].field"))
        .as(arguments.toString())
        .containsExactly(field);
  }

  /** The id of the swimming Lesson scheduled on {@code day}, wherever it was moved. */
  private String lessonOf(String day) {
    return NameBasedId.of(swimming, day).toString();
  }

  /** On 4 December the Member creates a Course on Fridays from that day; then it is today again. */
  private void course(
      Browser member, String personField, Object person, UUID id, String name, String more)
      throws Exception {
    String day = "2026-12-04";
    clock.setToday(LocalDate.parse(day));
    pushApplied(
        member,
        courseWith(personField, person, id, name, day, more),
        schedule(NameBasedId.of(id, day), id, day, 5));
    clock.setToday(TODAY);
  }
}
