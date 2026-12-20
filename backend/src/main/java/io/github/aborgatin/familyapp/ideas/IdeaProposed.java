package io.github.aborgatin.familyapp.ideas;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Member proposed a new Idea (spec #189 "Notifications"). Published inside the push operation
 * that creates it, so a listener after the commit hears it only when the push committed. {@code
 * via} is the Assistant it came through ({@code Claude}), {@code null} from a device.
 */
public record IdeaProposed(UUID ideaId, String ideaTitle, UUID byMemberId, @Nullable String via) {}
