package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.lessons.CourseOverview;
import io.github.aborgatin.familyapp.lessons.Courses;
import io.github.aborgatin.familyapp.lessons.Currency;
import io.github.aborgatin.familyapp.lessons.Lesson;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Lessons read tools (spec #330, ticket #340): {@code list_courses} and {@code get_course}, on
 * {@code lessons.Courses}, so an Assistant sees the Children's Courses and its Member's own. An
 * answer leaves out what a Course, a Lesson or a Payment doesn't have.
 */
@Component
class LessonReads {

  private final Members members;
  private final MemberNames memberNames;
  private final Children children;
  private final Courses courses;
  private final AppUrls urls;

  LessonReads(
      Members members, MemberNames memberNames, Children children, Courses courses, AppUrls urls) {
    this.members = members;
    this.memberNames = memberNames;
    this.children = children;
    this.courses = courses;
    this.urls = urls;
  }

  /** {@code list_courses()}: by name, the finished ones apart. */
  Map<String, Object> listCourses() {
    List<CourseOverview> seen = courses.seenBy(members.current().id());
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "courses",
        seen.stream().filter(course -> course.finishedDay() == null).map(this::course).toList());
    answer.put(
        "finishedCourses",
        seen.stream().filter(course -> course.finishedDay() != null).map(this::course).toList());
    return answer;
  }

  /** {@code get_course(courseId, historyLimit?=30)}: the Course and its newest history. */
  Map<String, Object> getCourse(ToolArguments arguments) {
    UUID courseId = arguments.requiredUuid("courseId");
    int limit = arguments.number("historyLimit", 30, 1, 500);
    CourseOverview course = visible(courseId, members.current().id());
    List<Entry> history = history(course);
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("course", course(course));
    answer.put("history", history.stream().limit(limit).map(Entry::answer).toList());
    answer.put("moreHistory", history.size() > limit);
    return answer;
  }

  /** The Course, when this Member sees it; {@code lessons.not_found} otherwise. */
  CourseOverview visible(UUID courseId, UUID memberId) {
    return courses.seenBy(memberId).stream()
        .filter(course -> course.id().equals(courseId))
        .findFirst()
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    ToolErrors.COURSE_NOT_FOUND,
                    Map.of("courseId", courseId.toString())));
  }

  Map<String, Object> course(CourseOverview course) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", course.id().toString());
    answer.put("name", course.name());
    answer.put("person", person(course));
    if (course.finishedDay() != null) {
      answer.put("finished", course.finishedDay().toString());
    }
    answer.put("left", course.standing().left());
    answer.put("paymentDue", course.standing().due());
    answer.put(
        "package",
        paidLessons(course.packageLessons(), course.packageSum(), course.packageCurrency()));
    answer.put(
        "nextLessons",
        course.standing().next().stream().map(lesson -> lesson(course.id(), lesson)).toList());
    answer.put("url", urls.course(course.id()));
    return answer;
  }

  static Map<String, Object> lesson(UUID courseId, Lesson lesson) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", lesson.changeId(courseId).toString());
    answer.put("day", lesson.day().toString());
    if (lesson.movedFrom() != null) {
      answer.put("movedFrom", lesson.movedFrom().toString());
    }
    if (lesson.addedId() != null) {
      answer.put("added", true);
    }
    answer.put("cancelled", lesson.cancelled());
    if (lesson.cancelled()) {
      answer.put("stillCounts", lesson.stillCounts());
    }
    return answer;
  }

  /** A Payment, its Member's name from {@code names}. */
  private static Map<String, Object> payment(
      CourseOverview.Payment payment, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("kind", "payment");
    answer.put("id", payment.id().toString());
    answer.put("day", payment.paidDay().toString());
    answer.putAll(paidLessons(payment.lessons(), payment.sum(), payment.currency()));
    answer.put("recordedBy", MemberNames.member(payment.recordedById(), names));
    if (payment.via() != null) {
      answer.put("via", payment.via());
    }
    return answer;
  }

  Map<String, Object> payment(CourseOverview.Payment payment) {
    return payment(payment, memberNames.all());
  }

  /** The name of the Child whose Course it is; {@code null} for the Member's own. */
  @Nullable
  String childName(CourseOverview course) {
    UUID childId = course.person().childId();
    return childId == null ? null : children.name(childId).orElse("");
  }

  private Map<String, Object> person(CourseOverview course) {
    String childName = childName(course);
    Map<String, Object> answer = new LinkedHashMap<>();
    if (childName == null) {
      answer.put("kind", "me");
      answer.putAll(MemberNames.member(course.person().memberId(), memberNames.all()));
    } else {
      answer.put("kind", "child");
      answer.put("id", course.person().childId().toString());
      answer.put("name", childName);
    }
    return answer;
  }

  /** The currency only with a sum: without one it says nothing. */
  private static Map<String, Object> paidLessons(
      int lessons, @Nullable BigDecimal sum, Currency currency) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("lessons", lessons);
    if (sum != null) {
      answer.put("sum", sum);
      answer.put("currency", currency.name());
    }
    return answer;
  }

  private record Entry(LocalDate day, Map<String, Object> answer) {}

  /** Newest first; on one day a Lesson stands above a Payment, as in the app. */
  private List<Entry> history(CourseOverview course) {
    Map<UUID, String> names = memberNames.all();
    Stream<Entry> lessons =
        course.standing().past().stream()
            .map(
                lesson -> {
                  Map<String, Object> answer = new LinkedHashMap<>();
                  answer.put("kind", "lesson");
                  answer.putAll(lesson(course.id(), lesson));
                  return new Entry(lesson.day(), answer);
                });
    Stream<Entry> payments =
        course.payments().stream()
            .map(payment -> new Entry(payment.paidDay(), payment(payment, names)));
    // The sort is stable, so the Lessons of a day stay before its Payments.
    return Stream.concat(lessons, payments)
        .sorted(Comparator.comparing(Entry::day).reversed())
        .toList();
  }
}
