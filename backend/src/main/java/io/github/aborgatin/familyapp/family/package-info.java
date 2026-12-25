/**
 * The {@code family} module: Family, Member, Invite, Child, Child field and Child field value, plus
 * authentication, because Members are the principals (spec #5). Types in this package are the
 * module's public API: {@link Members} with {@link MemberSummary}, {@link Children} with {@link
 * ChildOverview}, {@link Person} (whose a row is and who sees it), {@link Family}, {@link
 * FamilyLock}, {@link Sessions}, {@link PasswordResets}, and the events {@link
 * FirstMemberRegistered}, {@link MemberJoined}, {@link ChildDeleted} and {@link
 * PasswordResetCompleted}; sub-packages are internal (CODING_STANDARDS M1).
 */
@ApplicationModule(displayName = "Family")
package io.github.aborgatin.familyapp.family;

import org.springframework.modulith.ApplicationModule;
