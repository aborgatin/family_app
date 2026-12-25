package io.github.aborgatin.familyapp;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

/** The Lessons operations (spec #330) the tests push, statically imported. */
public final class LessonOperations {

  public static final String COURSE = "course";
  public static final String SCHEDULE = "course_schedule";
  public static final String PAYMENT = "course_payment";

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
}
