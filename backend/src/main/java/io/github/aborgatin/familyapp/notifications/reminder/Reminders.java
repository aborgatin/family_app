package io.github.aborgatin.familyapp.notifications.reminder;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.aborgatin.familyapp.lists.DueItem;
import io.github.aborgatin.familyapp.lists.ListSummary;
import io.github.aborgatin.familyapp.lists.Lists;
import io.github.aborgatin.familyapp.notifications.PushMessage;
import io.github.aborgatin.familyapp.notifications.UnratedMonths;
import io.github.aborgatin.familyapp.notifications.push.NotificationsProperties;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

  private final Lists lists;
  private final UnratedMonths unratedMonths;
  private final NotificationsProperties properties;
  private final PushPayloads payloads;

  Reminders(
      Lists lists,
      UnratedMonths unratedMonths,
      NotificationsProperties properties,
      PushPayloads payloads) {
    this.lists = lists;
    this.unratedMonths = unratedMonths;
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
    return reminders;
  }

  /**
   * The month Reminders whose moment, the 1st at the morning time in the installation's time zone,
   * is after {@code after} and at or before {@code now}: one per Member to remind to rate the month
   * just ended.
   */
  private List<PushMessage> monthReminders(Instant after, Instant now) {
    ZoneId zone = ZoneId.systemDefault();
    List<PushMessage> messages = new ArrayList<>();
    YearMonth month = YearMonth.from(after.atZone(zone));
    for (Instant moment = firstMorning(month, zone);
        !moment.isAfter(now);
        month = month.plusMonths(1), moment = firstMorning(month, zone)) {
      if (moment.isAfter(after)) {
        YearMonth ended = month.minusMonths(1);
        String payload =
            payloads.write(
                new MonthReminderPayload(ended.toString(), PushPayloads.reviewUrl(ended)));
        for (UUID recipient : unratedMonths.membersToRemind(ended)) {
          messages.add(PushMessage.reminder(recipient, payload));
        }
      }
    }
    return messages;
  }

  private Instant firstMorning(YearMonth month, ZoneId zone) {
    return month.atDay(1).atTime(properties.reminderMorningTime()).atZone(zone).toInstant();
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
