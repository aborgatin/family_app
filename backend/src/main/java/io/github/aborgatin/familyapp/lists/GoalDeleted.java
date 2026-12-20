package io.github.aborgatin.familyapp.lists;

import java.util.UUID;

/**
 * A Goal was deleted (spec #151): its Goal list goes with it, Items and all. Published by the
 * {@code goals} module inside the push operation that deletes the Goal, so the listener here runs
 * in its transaction and rolls back with it. The event lives in {@code lists}, which reacts to it,
 * so that {@code lists} does not depend on {@code goals}.
 */
public record GoalDeleted(UUID goalId) {}
