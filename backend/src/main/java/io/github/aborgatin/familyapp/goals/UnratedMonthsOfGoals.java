package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.notifications.UnratedMonths;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Answers {@code notifications} about the month Reminder (spec #151 "Reminders"): the Members with
 * the Goals switch on and no live Area rating for the month.
 */
@Component
class UnratedMonthsOfGoals implements UnratedMonths {

  private final GoalsProfileRepository profiles;
  private final AreaRatingRepository ratings;

  UnratedMonthsOfGoals(GoalsProfileRepository profiles, AreaRatingRepository ratings) {
    this.profiles = profiles;
    this.ratings = ratings;
  }

  @Override
  public List<UUID> membersToRemind(YearMonth month) {
    return profiles.findByEnabledTrueAndDeletedFalse().stream()
        .map(profile -> profile.owner().memberId())
        .filter(
            memberId ->
                !ratings.existsByMemberIdAndMonthAndDeletedFalse(memberId, month.toString()))
        .toList();
  }
}
