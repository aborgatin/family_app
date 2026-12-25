package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.time.InstallationTime;
import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Courses for the other modules, each with how it stands on a day: computed when asked, by the rule
 * the web app has too (ADR-0017). They are written by the push alone.
 */
@Service
public class Courses {

  private final CourseRepository courses;
  private final CourseScheduleRepository schedules;
  private final CourseBreakRepository breaks;
  private final CoursePaymentRepository payments;
  private final LessonChangeRepository changes;
  private final Clock clock;

  Courses(
      CourseRepository courses,
      CourseScheduleRepository schedules,
      CourseBreakRepository breaks,
      CoursePaymentRepository payments,
      LessonChangeRepository changes,
      Clock clock) {
    this.courses = courses;
    this.schedules = schedules;
    this.breaks = breaks;
    this.payments = payments;
    this.changes = changes;
    this.clock = clock;
  }

  /**
   * The Courses this Member sees, a Child's and their own, finished ones included, by name (the
   * Russian way), as they stand today (the installation's day).
   */
  @Transactional(readOnly = true)
  public List<CourseOverview> seenBy(UUID memberId) {
    List<Course> seen =
        courses.findByDeletedFalse().stream()
            .filter(course -> course.person().visibleTo(memberId))
            .toList();
    return overviews(seen, InstallationTime.today(clock));
  }

  /**
   * Every Member's Courses to pay for at a Lesson of {@code day}, by name, as they stand on it: due
   * a Payment, with a Lesson that day that isn't cancelled. One that is due since an earlier Lesson
   * only is not among them. Walks every Course's days: not for every scheduler step.
   */
  @Transactional(readOnly = true)
  public List<CourseOverview> toPayOn(LocalDate day) {
    return overviews(courses.findByDeletedFalse(), day).stream()
        .filter(course -> course.standing().due() && course.standing().hasLessonOn(day))
        .toList();
  }

  /**
   * Whether this Course has a Lesson on {@code day} by its schedule, outside its Breaks. A Lesson
   * moved from a day that has none any more exists only by its change: put back on that day it
   * would be gone.
   */
  @Transactional(readOnly = true)
  public boolean hasScheduledLesson(UUID courseId, LocalDate day) {
    List<UUID> id = List.of(courseId);
    return courses
        .findById(courseId)
        .map(
            course ->
                records(
                    course,
                    schedules.findByCourseIdInAndDeletedFalse(id),
                    breaks.findByCourseIdInAndDeletedFalse(id),
                    payments.findByCourseIdInAndDeletedFalse(id),
                    changes.findByCourseIdInAndDeletedFalse(id)))
        .filter(records -> LessonsRule.hasScheduledLesson(records, day))
        .isPresent();
  }

  private List<CourseOverview> overviews(List<Course> of, LocalDate day) {
    List<UUID> ids = of.stream().map(Course::id).toList();
    Map<UUID, List<CourseSchedule>> schedulesOf = byCourse(schedules, ids);
    Map<UUID, List<CourseBreak>> breaksOf = byCourse(breaks, ids);
    Map<UUID, List<CoursePayment>> paymentsOf = byCourse(payments, ids);
    Map<UUID, List<LessonChange>> changesOf = byCourse(changes, ids);
    return of.stream()
        .map(
            course -> {
              List<CoursePayment> paid = paymentsOf.getOrDefault(course.id(), List.of());
              CourseRecords records =
                  records(
                      course,
                      schedulesOf.getOrDefault(course.id(), List.of()),
                      breaksOf.getOrDefault(course.id(), List.of()),
                      paid,
                      changesOf.getOrDefault(course.id(), List.of()));
              return overview(course, LessonsRule.standing(records, day), paid);
            })
        .sorted(
            Comparator.comparing(
                    CourseOverview::name, Collator.getInstance(Locale.forLanguageTag("ru")))
                .thenComparing(CourseOverview::id))
        .toList();
  }

  private static <R extends CourseRow> Map<UUID, List<R>> byCourse(
      CourseRowRepository<R> rows, List<UUID> courseIds) {
    return rows.findByCourseIdInAndDeletedFalse(courseIds).stream()
        .collect(Collectors.groupingBy(CourseRow::courseId));
  }

  private static CourseRecords records(
      Course course,
      List<CourseSchedule> schedules,
      List<CourseBreak> breaks,
      List<CoursePayment> payments,
      List<LessonChange> changes) {
    return new CourseRecords(
        course.firstDay(),
        course.finishedDay(),
        course.resumedDay(),
        course.details().alreadyPaid(),
        course.details().dueAt(),
        schedules.stream()
            .map(
                version ->
                    new CourseRecords.ScheduleVersion(version.appliesFrom(), version.weekdays()))
            .toList(),
        breaks.stream().map(CourseBreak::days).toList(),
        payments.stream()
            .map(CoursePayment::details)
            .map(paid -> new CourseRecords.PaidLessons(paid.lessons(), paid.paidDay()))
            .toList(),
        changes.stream()
            .map(
                change ->
                    new CourseRecords.Change(
                        change.id(),
                        change.scheduledDay(),
                        change.details().day(),
                        change.details().cancelled(),
                        change.details().stillCounts()))
            .toList());
  }

  private static CourseOverview overview(
      Course course, CourseStanding standing, List<CoursePayment> payments) {
    Course.Details details = course.details();
    return new CourseOverview(
        course.id(),
        course.person(),
        details.name(),
        details.packageLessons(),
        details.packageSum(),
        details.packageCurrency().name(),
        course.firstDay(),
        course.finishedDay(),
        standing,
        payments.stream()
            .map(Courses::payment)
            .sorted(
                Comparator.comparing(CourseOverview.Payment::paidDay)
                    .reversed()
                    .thenComparing(CourseOverview.Payment::id))
            .toList());
  }

  private static CourseOverview.Payment payment(CoursePayment payment) {
    CoursePayment.Details details = payment.details();
    return new CourseOverview.Payment(
        payment.id(),
        details.paidDay(),
        details.lessons(),
        details.sum(),
        details.currency().name(),
        payment.recordedById(),
        payment.via());
  }
}
