/**
 * The {@code lessons} module (spec #330, ADR-0017): «Занятия», the Courses of a Child or of a
 * Member, as syncable tables: {@code course}, {@code course_schedule} and {@code course_payment}.
 * Everything reaches clients through the sync push and pull. It has no public API yet. Who sees a
 * Course is {@link io.github.aborgatin.familyapp.family.Person}'s rule; what hangs on a Course (its
 * schedule, its Payments) is a {@code CourseTable}, which gives its rows the Course's Visibility
 * and deletes them with it. Dependencies: {@code lessons → sync}, {@code lessons → family} ({@code
 * Person}, {@code Children}, {@code ChildDeleted}), {@code lessons → icon}, {@code lessons → time},
 * {@code lessons → error}.
 */
@ApplicationModule(displayName = "Lessons")
package io.github.aborgatin.familyapp.lessons;

import org.springframework.modulith.ApplicationModule;
