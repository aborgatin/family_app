package io.github.aborgatin.familyapp.family;

import java.util.UUID;

/**
 * Published inside the transaction that registers a Member by accepting an Invite, while that
 * transaction holds the {@link FamilyLock} (the first Member is {@link FirstMemberRegistered}
 * instead). Synchronous listeners write what a new Member starts with, such as their starting Pins
 * (spec #13); a listener that throws rolls the registration back.
 */
public record MemberJoined(UUID memberId) {}
