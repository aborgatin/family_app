package io.github.aborgatin.familyapp.lists;

import java.util.Optional;
import java.util.UUID;

/**
 * What {@code lists} asks about the Goal of a Goal list (spec #151): owned here and implemented by
 * the {@code goals} module, so that {@code lists} does not depend on {@code goals}.
 */
public interface GoalListGoals {

  /** Whether the Goal is there for the Member, as their own. */
  Presence presence(UUID goalId, UUID memberId);

  /**
   * Whether the Goal's checkpoints (its Goal list's items with a Due date) remind now: the Goal is
   * ACTIVE and its Member's Goals switch is on. A Reminder whose moment comes while they don't is
   * skipped for good.
   */
  boolean checkpointsRemind(UUID goalId);

  /**
   * The Goal's name while it is there (not deleted), for an Assistant's reads (spec #167). It
   * checks no owner: the caller asks only for a Goal list the Member already sees (Visibility, A1).
   */
  Optional<String> name(UUID goalId);

  /** A Goal as one Member sees it. */
  enum Presence {
    /** The Member's own Goal, not deleted. */
    PRESENT,
    /** The Member's own Goal, deleted: a Goal list created for it meanwhile is ignored. */
    DELETED,
    /** Never created, or another Member's Goal, which is treated as unknown. */
    UNKNOWN
  }
}
