/**
 * The {@code lessons} module (spec #330, ADR-0017): «Занятия», the Courses of a Child or of a
 * Member, as syncable tables: {@code course}, {@code course_schedule}, {@code course_payment},
 * {@code lesson_change} and {@code course_break}. Everything reaches clients through the sync push
 * and pull. Its public API reads: {@link Courses}, the Courses a Member sees or those to pay for on
 * a day, each a {@link CourseOverview} with its {@link CourseStanding} (the count of paid Lessons
 * left, whether it is due a Payment, its next and past {@link Lesson}s), sums in a {@link
 * Currency}, worked out by {@code LessonsRule}, the server's copy of the web's rule. Who sees a
 * Course is {@link io.github.aborgatin.familyapp.family.Person}'s rule; what hangs on a Course (its
 * schedule, its Payments, its changed Lessons, its Breaks) is a {@code CourseTable}, which gives
 * its rows the Course's Visibility and deletes them with it. Dependencies: {@code lessons → sync},
 * {@code lessons → family} ({@code Person}, {@code Children}, {@code ChildDeleted}), {@code lessons
 * → icon}, {@code lessons → time}, {@code lessons → text}, {@code lessons → error}.
 */
@ApplicationModule(displayName = "Lessons")
package io.github.aborgatin.familyapp.lessons;

import org.springframework.modulith.ApplicationModule;
