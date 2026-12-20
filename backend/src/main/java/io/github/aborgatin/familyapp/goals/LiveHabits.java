package io.github.aborgatin.familyapp.goals;

import org.springframework.stereotype.Component;

/**
 * The Habit a write of this module points at, looked up for its Member: the rule shared by
 * Check-ins and From-habit Goals that another Member's Habit, or one that never existed, is {@code
 * goals.not_found} ({@link #visible}), and that a Check-in unchecked with its Habit stays unchecked
 * ({@link #deleted}).
 */
@Component
class LiveHabits extends ParentRows<Habit> {

  LiveHabits(HabitRepository habits) {
    super(habits::findById, "habitId");
  }
}
