package io.github.aborgatin.familyapp.notifications.reminder;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.lessons.CourseOverview;
import io.github.aborgatin.familyapp.lessons.Courses;
import io.github.aborgatin.familyapp.lessons.Currency;
import io.github.aborgatin.familyapp.lists.DueItem;
import io.github.aborgatin.familyapp.lists.ListSummary;
import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.notifications.PushMessage;
import io.github.aborgatin.familyapp.notifications.UnratedMonths;
import io.github.aborgatin.familyapp.notifications.push.NotificationsProperties;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Reminders due in a scheduler step's window (spec #104 "Reminders by a scheduler step"): the
 * open todo items whose due moment is after the previous step and at or before now. There are no
 * per-Item jobs, so each Due date falls into exactly one window: a moved one fires again at its new
 * moment, and one set to a moment already past never fires. The month Reminder (spec #151) works
 * the same way, its moment the 1st of each month at the morning time: so it is sent once a month.
 * So does the Reminder of a Course due a Payment (spec #330): its moment is the morning time of
 * each day with a Lesson to pay at.
 */
@Service
public class Reminders {

  /** How far back a step reaches after downtime: older Reminders are dropped. */
  static final Duration CATCH_UP = Duration.ofHours(24);

  private static final DateTimeFormatter HOURS_MINUTES = DateTimeFormatter.ofPattern("HH:mm");

  /** The push payload of a Reminder, as the service worker reads it ({@code pushPayload.ts}). */
  record ReminderPayload(
      String itemName, String listName, String dueDate, @Nullable String dueTime, String url) {

    @JsonProperty
    String type() {
      return "reminder";
    }
  }

  /**
   * The push payload of the month Reminder, as the service worker reads it ({@code
   * pushPayload.ts}): the month to rate, {@code YYYY-MM}; the worker writes the text.
   */
  record MonthReminderPayload(String month, String url) {

    @JsonProperty
    String type() {
      return "monthReminder";
    }
  }

  /**
   * The push payload of the Reminder of a Course due a Payment, as the service worker reads it
   * ({@code pushPayload.ts}).
   *
   * @param childName whose Course it is, {@code null} for the recipient's own
   * @param day the Lesson's day
   * @param left paid Lessons left on that morning; below zero is a debt
   */
  record CourseReminderPayload(
      String courseName,
      @Nullable String childName,
      String day,
      int left,
      int packageLessons,
      @Nullable BigDecimal packageSum,
      Currency packageCurrency,
      String url) {

    @JsonProperty
    String type() {
      return "courseReminder";
    }
  }

  private final Lists lists;
  private final UnratedMonths unratedMonths;
  private final Courses courses;
  private final Members members;
  private final Children children;
  private final NotificationsProperties properties;
  private final PushPayloads payloads;

  Reminders(
      Lists lists,
      UnratedMonths unratedMonths,
      Courses courses,
      Members members,
      Children children,
      NotificationsProperties properties,
      PushPayloads payloads) {
    this.lists = lists;
    this.unratedMonths = unratedMonths;
    this.courses = courses;
    this.members = members;
    this.children = children;
    this.properties = properties;
    this.payloads = payloads;
  }

  /**
   * The Reminders whose moment came after the previous step (at most {@link #CATCH_UP} before
   * {@code now}) and at or before {@code now}, one per recipient and item, in the caller's
   * transaction.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<PushMessage> due(Instant previousStep, Instant now) {
    Instant oldest = now.minus(CATCH_UP);
    Instant after = previousStep.isBefore(oldest) ? oldest : previousStep;
    Map<UUID, Optional<ListSummary>> listsById = new HashMap<>();
    List<PushMessage> reminders = new ArrayList<>();
    for (DueItem item : lists.dueBetween(after, now, properties.reminderMorningTime())) {
      Optional<ListSummary> list = listsById.computeIfAbsent(item.listId(), lists::find);
      if (list.isEmpty()) {
        continue;
      }
      String payload = payloads.write(payload(item, list.get()));
      for (UUID recipient : recipients(item, list.get())) {
        reminders.add(PushMessage.reminder(recipient, payload));
      }
    }
    reminders.addAll(monthReminders(after, now));
    reminders.addAll(courseReminders(after, now));
    return reminders;
  }

  /**
   * The month Reminders, when their moment, the 1st of {@code now}'s month at the morning time in
   * the installation's time zone, is after {@code after} and at or before {@code now}: one per
   * Member to remind to rate the month just ended. The window spans at most {@link #CATCH_UP}, so
   * an earlier month's 1st is never in it.
   */
  private List<PushMessage> monthReminders(Instant after, Instant now) {
    YearMonth month = YearMonth.from(InstallationTime.at(now));
    if (!isMorningWithin(month.atDay(1), after, now)) {
      return List.of();
    }
    YearMonth ended = month.minusMonths(1);
    String payload =
        payloads.write(
            new MonthReminderPayload(ended.toString(), PushPayloads.monthlyReviewUrl(ended)));
    return unratedMonths.membersToRemind(ended).stream()
        .map(recipient -> PushMessage.reminder(recipient, payload))
        .toList();
  }

  /**
   * The Reminders of the Courses to pay for at a Lesson of a day whose morning time is after {@code
   * after} and at or before {@code now}: that of {@code now}'s day or, caught up after downtime,
   * the day before's. The window spans at most {@link #CATCH_UP}, but where the clocks went forward
   * it can hold both mornings: a Course to pay for on both is reminded of once, for the later day.
   * The Courses are worked out only for such a morning, not in every step.
   */
  private List<PushMessage> courseReminders(Instant after, Instant now) {
    LocalDate today = InstallationTime.at(now).toLocalDate();
    List<PushMessage> reminders = new ArrayList<>();
    Set<UUID> reminded = new HashSet<>();
    for (LocalDate day : List.of(today, today.minusDays(1))) {
      if (!isMorningWithin(day, after, now)) {
        continue;
      }
      for (CourseOverview course : courses.toPayOn(day)) {
        UUID childId = course.person().childId();
        String childName = childId == null ? null : children.name(childId).orElse(null);
        if (childId != null && childName == null) {
          continue; // the Child was deleted since the Courses were read, and the Course with them
        }
        if (reminded.add(course.id())) {
          String payload = payloads.write(payload(course, childName, day));
          recipients(course).forEach(id -> reminders.add(PushMessage.reminder(id, payload)));
        }
      }
    }
    return reminders;
  }

  /**
   * Whether the morning time of {@code day} is after {@code after} and at or before {@code now}.
   */
  private boolean isMorningWithin(LocalDate day, Instant after, Instant now) {
    Instant moment =
        day.atTime(properties.reminderMorningTime()).atZone(InstallationTime.zone()).toInstant();
    return moment.isAfter(after) && !moment.isAfter(now);
  }

  /** The Member whose own Course it is, otherwise every Member. */
  private List<UUID> recipients(CourseOverview course) {
    UUID own = course.person().memberId();
    return own != null ? List.of(own) : members.all().stream().map(MemberSummary::id).toList();
  }

  private static CourseReminderPayload payload(
      CourseOverview course, @Nullable String childName, LocalDate day) {
    return new CourseReminderPayload(
        course.name(),
        childName,
        day.toString(),
        course.standing().left(),
        course.packageLessons(),
        course.packageSum(),
        course.packageCurrency(),
        PushPayloads.courseUrl(course.id()));
  }

  /** The Assignee alone, otherwise everyone who sees the List. */
  private static List<UUID> recipients(DueItem item, ListSummary list) {
    return item.assigneeId() != null ? List.of(item.assigneeId()) : list.seenBy();
  }

  private static ReminderPayload payload(DueItem item, ListSummary list) {
    return new ReminderPayload(
        item.name(),
        list.name(),
        item.dueDate().toString(),
        item.dueTime() == null ? null : item.dueTime().format(HOURS_MINUTES),
        PushPayloads.itemUrl(list.id(), item.itemId()));
  }
}
