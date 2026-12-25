# 0017 — Lessons are computed from the schedule; only exceptions are stored

- **Status:** Accepted
- **Date:** 2026-12-25

## Context
A Course has a weekly schedule, and each of its Lessons uses up one paid Lesson once its day is
over, without anyone marking it. Members record only what differs: a Lesson cancelled, moved or
added. The count of paid Lessons left must be right offline (ADR-0003), and correcting a past
Lesson must correct it too.

Alternatives considered:
- **The server creates a row per Lesson**, by a daily job. Every Lesson is an ordinary record, but
  a device that has been offline shows a stale count, a missed job leaves holes, and a changed
  schedule or a Break means rewriting rows made ahead.
- **A stored count**, lowered by one per Lesson. Two devices changing it would lose one of the
  changes under Last write wins, and a correction in the past has to undo what was counted.
- **Lessons computed from the schedule, with stored exceptions** (chosen).

## Decision
- Stored: the Course, its schedule with the day each version of it applies from, its Breaks, its
  Payments, the exceptions (cancelled, moved, added Lessons), and the days it was finished and last
  resumed on.
- Not stored: the Lessons that went as scheduled, and the count of paid Lessons left. Both are
  computed from the above and today's date.
- A changed schedule is a new version from a chosen day; earlier Lessons keep the one they had. A
  version still to come may be replaced or removed; one that has applied never changes.
- A moved Lesson belongs to its scheduled day. When that day stops having one (a Break, a new
  schedule, finishing), a Lesson already held on its new day isn't lost: it stays there and counts.
- Whether a day is over is judged by the installation's time zone on the server and by the device's
  clock on a device, as for Due dates.

## Consequences
- The count is right offline, and any correction, however late, changes it at once.
- The rule exists twice: in the web app, and on the server for Reminders and Assistants. One set of
  example cases tests both. In different time zones the two can differ for a few hours.
- Undoing a change through an Assistant leaves a stored row that equals the Lesson as scheduled, as
  an Assistant never deletes (ADR-0012); the rule reads it as an ordinary Lesson.
- A schedule version that has applied is never edited in place, or past Lessons would change.
