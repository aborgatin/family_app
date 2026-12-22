/**
 * The {@code goals} module (spec #151): «Цели и сферы», a Member's own Life areas, Goals, Habits
 * and Monthly reviews, and the Goals switch that turns them on ({@code goals_profile}). Every row
 * belongs to one Member and reaches only that Member; who sees a row is decided in one place,
 * {@link io.github.aborgatin.familyapp.goals.Owner}. Its public API: {@link GoalsSwitch}, whether a
 * Member's switch is on; {@link GoalsOverview}, an Assistant's reads, with the enums {@link
 * GoalStatus}, {@link ProgressKind} and {@link HabitPeriod}; {@link GoalRowIds}, the ids of rows
 * that exist once per something; and {@link InstallationDay}, today in the installation's time
 * zone. Dependencies: {@code goals → sync}, {@code goals → family} ({@code Members}, {@code
 * FamilyLock}), {@code goals → lists} (it implements {@code GoalListGoals}), {@code goals →
 * notifications} (it implements {@code UnratedMonths}), {@code goals → error}.
 */
@ApplicationModule(displayName = "Goals")
package io.github.aborgatin.familyapp.goals;

import org.springframework.modulith.ApplicationModule;
