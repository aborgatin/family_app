# 0011 — Habits are their own model, not repeating todo items

- **Status:** Accepted
- **Date:** 2026-12-19

## Context
The Goals module (spec #151) has Habits: «N раз в день / неделю / месяц», with a Check-in per
day, a Streak, and Goals whose progress counts a Habit's Check-ins. A todo item can already recur
with a Repeat (ADR-0009). That looks like a habit, and reusing it would add no tables.

Alternatives considered:
- **A Habit is a todo item with a Repeat**, in a Goal list or a list of its own. Each Done item
  leaves a copy behind (ADR-0009), and those copies would be the Check-ins.
  - A Repeat says "every day / week / month", not "N times per week". «3 раза в неделю» would need
    three items or a new Repeat rule.
  - The history would be scattered over Done items, each with its own Due date and Assignee. The
    Streak and the Check-in counts would have to be rebuilt from them.
  - A Goal list counted By tasks could never reach 100 %, because every Done item adds an open copy.
- **A Habit with its own Check-ins** (chosen).

## Decision
- A Habit is its own row: a name, an optional Life area, a period (day, week, month) and N
  times per period. It can be stopped and resumed.
- A Check-in is its own row: one Habit and one day, at most one per Habit per day. Its id is
  derived from the Habit and the day (UUID v5), so two devices checking in the same day offline
  make one row. Unchecking deletes it, and checking in again restores it.
- The Streak and Goal progress are computed from the Check-ins. Nothing about them is stored.
- Items in a Goal list cannot have a Repeat: an action repeated on a schedule is a Habit.

## Consequences
- Two new syncable tables (`habit`, `check_in`) instead of none. Neither ever conflicts on a value:
  a Check-in either exists or is deleted.
- Repeat and Habit are two kinds of recurrence with different rules. The glossary keeps them apart:
  a Repeat makes copies of an item, while a Habit keeps a history of Check-ins.
- Habit Reminders, a weekday schedule and a Streak that tolerates a miss can be added to the Habit
  later without touching todo items.
