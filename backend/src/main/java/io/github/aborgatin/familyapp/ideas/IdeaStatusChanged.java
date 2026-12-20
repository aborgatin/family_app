package io.github.aborgatin.familyapp.ideas;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Member moved an Idea to another status (spec #189 "Notifications"): {@code ideaAuthorId} is the
 * Idea's author (not the mover, {@code byMemberId}); {@code status} its wire name ({@code new},
 * {@code discussing}, {@code in_progress}, {@code done}). Published inside the push operation, and
 * only for a move to another status; never for {@code declined}, which a declining comment sets and
 * {@link IdeaCommented} tells. {@code via} as in {@link IdeaProposed}.
 */
public record IdeaStatusChanged(
    UUID ideaId,
    String ideaTitle,
    UUID ideaAuthorId,
    String status,
    UUID byMemberId,
    @Nullable String via) {}
