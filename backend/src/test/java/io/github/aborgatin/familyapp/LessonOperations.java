package io.github.aborgatin.familyapp;

import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

/** The Lessons operations (spec #330) the tests push, statically imported. */
public final class LessonOperations {

  public static final String COURSE = "course";
  public static final String SCHEDULE = "course_schedule";
  public static final String PAYMENT = "course_payment";
  public static final String CHANGE = "lesson_change";
  public static final String BREAK = "course_break";

  private LessonOperations() {}

  /** A Course of {@code personField} ({@code memberId} or {@code childId}) with the defaults. */
  public static String courseOf(
      String personField, Object person, UUID id, String name, String firstDay) {
    return courseWith(personField, person, id, name, firstDay, "");
  }

  /** {@link #courseOf} with more fields: {@code more} starts with a comma ({@code ,"icon":…}). */
  public static String courseWith(
      String personField, Object person, UUID id, String name, String firstDay, String more) {
    return SyncRequests.upsert(
        COURSE,
        id,
        ("{\"%s\":\"%s\",\"name\":\"%s\",\"icon\":\"study\",\"iconColor\":\"blue\","
                + "\"packageLessons\":8,\"firstDay\":\"%s\"%s}")
            .formatted(personField, person, name, firstDay, more));
  }

  /** The schedule version of the Course from this day, under {@code id}. */
  public static String schedule(UUID id, UUID course, String appliesFrom, int... weekdays) {
    return SyncRequests.upsert(
        SCHEDULE,
        id,
        "{\"courseId\":\"%s\",\"appliesFrom\":\"%s\",\"weekdays\":[%s]}"
            .formatted(
                course,
                appliesFrom,
                Arrays.stream(weekdays)
                    .mapToObj(String::valueOf)
                    .collect(Collectors.joining(","))));
  }

  /** {@link #schedule} as a device that made the change on the day {@code changedOn} pushes it. */
  public static String scheduleChangedOn(
      String changedOn, UUID id, UUID course, String appliesFrom, int weekday) {
    return SyncRequests.upsert(
        SCHEDULE,
        id,
        "{\"courseId\":\"%s\",\"appliesFrom\":\"%s\",\"weekdays\":[%d],\"changedOn\":\"%s\"}"
            .formatted(course, appliesFrom, weekday, changedOn));
  }

  /** The deletion of a schedule version, made on the day {@code changedOn}. */
  public static String deleteScheduleOn(String changedOn, UUID id) {
    return "{\"table\":\"%s\",\"id\":\"%s\",\"op\":\"delete\",\"fields\":{\"changedOn\":\"%s\"}}"
        .formatted(SCHEDULE, id, changedOn);
  }

  /** A Payment of the Course for {@code lessons} Lessons, without a sum. */
  public static String payment(UUID id, UUID course, int lessons, String paidDay) {
    return paymentWith(id, course, lessons, paidDay, "");
  }

  /** {@link #payment} with more fields: {@code more} starts with a comma ({@code ,"sum":…}). */
  public static String paymentWith(UUID id, UUID course, int lessons, String paidDay, String more) {
    return SyncRequests.upsert(
        PAYMENT,
        id,
        "{\"courseId\":\"%s\",\"lessons\":%d,\"paidDay\":\"%s\"%s}"
            .formatted(course, lessons, paidDay, more));
  }

  /**
   * The Lesson of {@code scheduledDay} moved to {@code day}, under the id every device gives it.
   */
  public static String movedLesson(UUID course, String scheduledDay, String day) {
    return changedLesson(course, scheduledDay, day, "");
  }

  /** The Lesson of {@code day} cancelled, under the id every device gives it. */
  public static String cancelledLesson(UUID course, String day, boolean stillCounts) {
    return changedLesson(
        course, day, day, ",\"cancelled\":true,\"stillCounts\":%s".formatted(stillCounts));
  }

  /**
   * A change to the Lesson of {@code scheduledDay}, now on {@code day}, under the id every device
   * gives it; {@code more} starts with a comma ({@code ,"cancelled":…}).
   */
  public static String changedLesson(UUID course, String scheduledDay, String day, String more) {
    return SyncRequests.upsert(
        CHANGE,
        NameBasedId.of(course, scheduledDay),
        "{\"courseId\":\"%s\",\"scheduledDay\":\"%s\",\"day\":\"%s\"%s}"
            .formatted(course, scheduledDay, day, more));
  }

  /** A Lesson added to the Course outside its schedule. */
  public static String addedLesson(UUID id, UUID course, String day) {
    return SyncRequests.upsert(
        CHANGE,
        id,
        "{\"courseId\":\"%s\",\"scheduledDay\":null,\"day\":\"%s\"}".formatted(course, day));
  }

  /** A Break of the Course; {@code lastDay} {@code null}: its end isn't known. */
  public static String courseBreak(UUID id, UUID course, String firstDay, String lastDay) {
    return SyncRequests.upsert(
        BREAK,
        id,
        "{\"courseId\":\"%s\",\"firstDay\":\"%s\",\"lastDay\":%s}"
            .formatted(course, firstDay, lastDay == null ? "null" : "\"" + lastDay + "\""));
  }
}
