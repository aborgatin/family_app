package io.github.aborgatin.familyapp.notifications;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * What the month Reminder asks about Area ratings (spec #151 "Reminders"): owned here and
 * implemented by the {@code goals} module, so that {@code notifications} does not depend on {@code
 * goals}.
 */
public interface UnratedMonths {

  /**
   * The Members to remind to rate {@code month}: their Goals switch is on and they have no Area
   * rating for it. Their Notifications switch is left to {@link Pushes}.
   */
  List<UUID> membersToRemind(YearMonth month);
}
