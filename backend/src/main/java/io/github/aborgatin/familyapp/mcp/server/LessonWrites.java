package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.lessons.CourseOverview;
import io.github.aborgatin.familyapp.lessons.Currency;
import io.github.aborgatin.familyapp.lessons.Lesson;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Lessons write tools (spec #330, ticket #340): {@code record_payment}, {@code change_lesson}
 * and {@code add_lesson}. As the tools on Lists ({@link ListWrites}), each call is one {@code
 * sync.Writes} push as the Member, through the calling Assistant, so the app's own rules hold, and,
 * when it wrote something, one row of the Assistant actions log, in one transaction under the
 * {@code SyncLock}. The push gives days a leeway for a device in another time zone; an Assistant
 * has none, so the app's own day limits are checked here ({@link CourseOverview}).
 */
@Component
class LessonWrites {

  /** What {@code change_lesson} does with a Lesson. */
  private enum Action {
    CANCEL,
    MOVE,
    RESTORE
  }

  private final AssistantWrites writes;
  private final LessonReads reads;
  private final AppUrls urls;
  private final Clock clock;

  LessonWrites(AssistantWrites writes, LessonReads reads, AppUrls urls, Clock clock) {
    this.writes = writes;
    this.reads = reads;
    this.urls = urls;
    this.clock = clock;
  }

  /**
   * {@code record_payment(courseId, lessons?, sum?, currency?, day?=today)}: what is left out is
   * the Package's; its sum only for its own number of Lessons and in its own currency. A Payment of
   * that day, number and sum already there, whoever recorded it, is returned with {@code existing:
   * true} and nothing is written: a repeated call after a lost answer records it once.
   */
  @Transactional
  Map<String, Object> recordPayment(ToolArguments arguments) {
    UUID courseId = arguments.requiredUuid("courseId");
    Optional<Integer> given = arguments.number("lessons", 1, CourseOverview.MOST_LESSONS);
    boolean saysSum = arguments.has("sum");
    BigDecimal givenSum = arguments.decimal("sum").map(BigDecimal::valueOf).orElse(null);
    Currency givenCurrency = arguments.choice("currency", Currency.values()).orElse(null);
    if (givenCurrency != null && !saysSum) {
      throw ToolArguments.failed("sum", FieldErrors.REQUIRED, Map.of());
    }
    LocalDate today = InstallationTime.today(clock);
    LocalDate day = arguments.day("day").orElse(today);
    if (!CourseOverview.takesPaymentOn(day, today)) {
      throw invalid("day");
    }
    UUID memberId = writes.lockedMember();
    CourseOverview course = reads.visible(courseId, memberId);
    int lessons = given.orElse(course.packageLessons());
    BigDecimal usualSum = lessons == course.packageLessons() ? course.packageSum() : null;
    BigDecimal sum = saysSum ? givenSum : usualSum;
    Currency currency = givenCurrency == null ? course.packageCurrency() : givenCurrency;

    Optional<CourseOverview.Payment> same =
        course.payments().stream()
            .filter(payment -> payment.paidDay().equals(day) && payment.lessons() == lessons)
            .filter(payment -> isSameSum(payment, sum, currency))
            .findFirst();
    if (same.isPresent()) {
      return paymentAnswer(course, same.get(), true);
    }
    UUID id = UUID.randomUUID();
    Map<String, Object> fields = new HashMap<>();
    fields.put("courseId", courseId.toString());
    fields.put("lessons", lessons);
    fields.put("sum", sum);
    fields.put("currency", currency.name());
    fields.put("paidDay", day.toString());
    writes.push(memberId, List.of(Write.upsert("course_payment", id, fields)));
    log(
        memberId,
        "record_payment",
        Summaries.paymentRecorded(course.name(), lessons, reads.childName(course)),
        courseId);
    CourseOverview paid = reads.visible(courseId, memberId);
    CourseOverview.Payment recorded =
        paid.payments().stream()
            .filter(payment -> payment.id().equals(id))
            .findFirst()
            .orElseThrow();
    return paymentAnswer(paid, recorded, false);
  }

  private static boolean isSameSum(
      CourseOverview.Payment payment, @Nullable BigDecimal sum, Currency currency) {
    if (payment.sum() == null || sum == null) {
      return payment.sum() == null && sum == null;
    }
    return payment.sum().compareTo(sum) == 0 && payment.currency() == currency;
  }

  /**
   * {@code change_lesson(courseId, lessonId, action, day?, stillCounts?)}: as the app's sheet of a
   * Lesson. {@code cancel} leaves it on the day it is on, {@code move} takes it to {@code day},
   * {@code restore} puts it back on its scheduled day (an added one stays on its own, and so does
   * one moved from a day that has no Lesson any more: a Break, a new schedule). Restoring is an
   * upsert that says what the schedule says, which the rule reads as no change: nothing is deleted
   * through an Assistant (ADR-0012). A Lesson whose scheduled day has none any more, moved again to
   * a day the rule would drop the move on, is put back there, where it is none, and added on {@code
   * day}. It has a new id then, so a repeated call finds no Lesson and adds no second one. What the
   * Lesson already is writes and logs nothing, so a retry is safe.
   */
  @Transactional
  Map<String, Object> changeLesson(ToolArguments arguments) {
    UUID courseId = arguments.requiredUuid("courseId");
    UUID lessonId = arguments.requiredUuid("lessonId");
    Action action = arguments.requiredChoice("action", Action.values());
    LocalDate newDay = action == Action.MOVE ? arguments.requiredDate("day") : null;
    if (action != Action.MOVE && arguments.day("day").isPresent()) {
      throw invalid("day");
    }
    boolean stillCounts = arguments.flag("stillCounts", false);
    if (action != Action.CANCEL && stillCounts) {
      throw invalid("stillCounts");
    }
    UUID memberId = writes.lockedMember();
    CourseOverview course = reads.visible(courseId, memberId);
    Lesson lesson = lesson(course, lessonId);
    LocalDate scheduledDay = lesson.scheduledDay();
    boolean hasOwnDay = lesson.movedFrom() == null || course.hasScheduledLesson(lesson.movedFrom());
    LocalDate day =
        switch (action) {
          case CANCEL -> lesson.day();
          case MOVE -> newDay;
          case RESTORE -> hasOwnDay && scheduledDay != null ? scheduledDay : lesson.day();
        };
    boolean isKnownDay = day.equals(lesson.day()) || (hasOwnDay && day.equals(scheduledDay));
    if (!isKnownDay && !course.takesLessonOn(day, InstallationTime.today(clock))) {
      throw invalid("day");
    }
    boolean cancelled = action == Action.CANCEL;
    if (day.equals(lesson.day())
        && cancelled == lesson.cancelled()
        && stillCounts == lesson.stillCounts()) {
      return Map.of("course", reads.course(course));
    }
    boolean isAddedAnew = scheduledDay != null && !course.keepsMove(scheduledDay, day);
    writes.push(
        memberId,
        isAddedAnew
            ? List.of(
                change(lessonId, courseId, scheduledDay, scheduledDay, false, false),
                change(UUID.randomUUID(), courseId, null, day, false, false))
            : List.of(change(lessonId, courseId, scheduledDay, day, cancelled, stillCounts)));
    String childName = reads.childName(course);
    log(
        memberId,
        "change_lesson",
        switch (action) {
          case CANCEL -> Summaries.lessonCancelled(course.name(), day, stillCounts, childName);
          case MOVE ->
              day.equals(lesson.day())
                  ? Summaries.lessonRestored(course.name(), day, childName)
                  : Summaries.lessonMoved(course.name(), lesson.day(), day, childName);
          case RESTORE -> Summaries.lessonRestored(course.name(), day, childName);
        },
        courseId);
    return Map.of("course", reads.course(reads.visible(courseId, memberId)));
  }

  private static Lesson lesson(CourseOverview course, UUID lessonId) {
    return lessons(course)
        .filter(lesson -> lesson.changeId(course.id()).equals(lessonId))
        .findFirst()
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    ToolErrors.LESSON_NOT_FOUND,
                    Map.of("lessonId", lessonId.toString())));
  }

  /**
   * {@code add_lesson(courseId, day)}: one added on that day already, and not cancelled, is
   * returned with {@code existing: true} and nothing is written. The schedule's own Lesson of the
   * day is another one. A finished Course takes none, as the app has no «Добавить урок» there.
   */
  @Transactional
  Map<String, Object> addLesson(ToolArguments arguments) {
    UUID courseId = arguments.requiredUuid("courseId");
    LocalDate day = arguments.requiredDate("day");
    UUID memberId = writes.lockedMember();
    CourseOverview course = reads.visible(courseId, memberId);
    if (course.finishedDay() != null) {
      throw new ApiException(
          HttpStatus.CONFLICT, ToolErrors.COURSE_FINISHED, Map.of("courseId", courseId.toString()));
    }
    if (!course.takesLessonOn(day, InstallationTime.today(clock))) {
      throw invalid("day");
    }
    Optional<Lesson> same =
        lessons(course)
            .filter(lesson -> lesson.addedId() != null && !lesson.cancelled())
            .filter(lesson -> lesson.day().equals(day))
            .findFirst();
    if (same.isPresent()) {
      return lessonAnswer(course, same.get(), true);
    }
    UUID id = UUID.randomUUID();
    writes.push(memberId, List.of(change(id, courseId, null, day, false, false)));
    log(
        memberId,
        "add_lesson",
        Summaries.lessonAdded(course.name(), day, reads.childName(course)),
        courseId);
    CourseOverview changed = reads.visible(courseId, memberId);
    return lessonAnswer(changed, lesson(changed, id), false);
  }

  /** The next Lessons and the past ones: those the app shows, and so lets a Member change. */
  private static Stream<Lesson> lessons(CourseOverview course) {
    return Stream.concat(course.standing().next().stream(), course.standing().past().stream());
  }

  private static Write change(
      UUID id,
      UUID courseId,
      @Nullable LocalDate scheduledDay,
      LocalDate day,
      boolean cancelled,
      boolean stillCounts) {
    Map<String, Object> fields = new HashMap<>();
    fields.put("courseId", courseId.toString());
    fields.put("scheduledDay", Objects.toString(scheduledDay, null));
    fields.put("day", day.toString());
    fields.put("cancelled", cancelled);
    fields.put("stillCounts", stillCounts);
    return Write.upsert("lesson_change", id, fields);
  }

  private void log(UUID memberId, String tool, String summary, UUID courseId) {
    writes.log(memberId, tool, summary, Target.course(courseId), urls.course(courseId));
  }

  private Map<String, Object> paymentAnswer(
      CourseOverview course, CourseOverview.Payment payment, boolean existing) {
    return answer("payment", reads.payment(payment), course, existing);
  }

  private Map<String, Object> lessonAnswer(CourseOverview course, Lesson lesson, boolean existing) {
    return answer("lesson", LessonReads.lesson(course.id(), lesson), course, existing);
  }

  private Map<String, Object> answer(
      String name, Map<String, Object> written, CourseOverview course, boolean existing) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(name, written);
    answer.put("existing", existing);
    answer.put("course", reads.course(course));
    return answer;
  }

  private static ApiException invalid(String argument) {
    return ToolArguments.failed(argument, FieldErrors.VALUE_INVALID, Map.of());
  }
}
