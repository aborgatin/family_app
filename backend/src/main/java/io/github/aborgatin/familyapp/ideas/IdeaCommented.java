package io.github.aborgatin.familyapp.ideas;

import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Member wrote a comment in an Idea's Discussion (spec #189 "Notifications"): {@code
 * ideaAuthorId} is the Idea's author (not the writer, {@code byMemberId}); {@code participants} are
 * the Idea's author and every Member who has commented on it, this writer included, each once;
 * {@code asksAuthor} when it is a Question to the author, {@code declines} when it declines the
 * Idea (the status it sets is told by this event alone). Published inside the push operation that
 * writes it. {@code via} as in {@link IdeaProposed}.
 */
public record IdeaCommented(
    UUID ideaId,
    String ideaTitle,
    UUID ideaAuthorId,
    List<UUID> participants,
    String text,
    boolean asksAuthor,
    boolean declines,
    UUID byMemberId,
    @Nullable String via) {}
