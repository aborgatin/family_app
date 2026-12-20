package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.lists.GoalListGoals;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Answers {@code lists} about the Goal of a Goal list (spec #151), by this module's visibility
 * rule: another Member's Goal is unknown ({@link Owner}).
 */
@Component
class GoalsOfGoalLists implements GoalListGoals {

  private final GoalRepository goals;
  private final GoalsProfileRepository profiles;

  GoalsOfGoalLists(GoalRepository goals, GoalsProfileRepository profiles) {
    this.goals = goals;
    this.profiles = profiles;
  }

  @Override
  public Presence presence(UUID goalId, UUID memberId) {
    return goals
        .findById(goalId)
        .filter(goal -> goal.owner().visibleTo(memberId))
        .map(goal -> goal.deleted() ? Presence.DELETED : Presence.PRESENT)
        .orElse(Presence.UNKNOWN);
  }

  @Override
  public Optional<String> name(UUID goalId) {
    return goals
        .findById(goalId)
        .filter(goal -> !goal.deleted())
        .map(goal -> goal.details().name());
  }

  @Override
  public boolean checkpointsRemind(UUID goalId) {
    return goals
        .findById(goalId)
        .filter(goal -> !goal.deleted() && goal.details().status() == Goal.Status.ACTIVE)
        .flatMap(goal -> profiles.findByMemberIdAndDeletedFalse(goal.owner().memberId()))
        .filter(GoalsProfile::enabled)
        .isPresent();
  }
}
