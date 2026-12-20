package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.lists.GoalListGoals;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Answers {@code lists} about the Goal of a Goal list (spec #151), by this module's visibility
 * rule: another Member's Goal is unknown ({@link Owner}).
 */
@Component
class GoalsOfGoalLists implements GoalListGoals {

  private final GoalRepository goals;

  GoalsOfGoalLists(GoalRepository goals) {
    this.goals = goals;
  }

  @Override
  public Presence presence(UUID goalId, UUID memberId) {
    return goals
        .findById(goalId)
        .filter(goal -> goal.owner().visibleTo(memberId))
        .map(goal -> goal.deleted() ? Presence.DELETED : Presence.PRESENT)
        .orElse(Presence.UNKNOWN);
  }
}
