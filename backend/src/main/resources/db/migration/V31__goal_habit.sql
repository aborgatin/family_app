-- Goals counted from a Habit (spec #151 "Yearly Goals", ticket #161): a FROM_HABIT Goal counts the
-- Check-ins of one of its Member's Habits dated in the Goal's year, towards target, a whole number
-- of Check-ins; it has no start, current or unit. Deleting the Habit turns each of its FROM_HABIT
-- Goals into a NUMBER Goal from 0 to the same target, its current value the Check-ins it had
-- counted, in the same transaction: the only change of a Goal's progress_kind, made only by the
-- server. A NUMBER Goal has no habit_id.
ALTER TABLE goal ADD COLUMN habit_id UUID REFERENCES habit (id);

ALTER TABLE goal ADD CONSTRAINT goal_from_habit_check CHECK (
  (progress_kind = 'FROM_HABIT') = (habit_id IS NOT NULL)
  AND (progress_kind <> 'FROM_HABIT' OR (target IS NOT NULL AND target >= 1)));

CREATE INDEX goal_habit_id_idx ON goal (habit_id);
