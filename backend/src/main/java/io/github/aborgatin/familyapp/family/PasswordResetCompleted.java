package io.github.aborgatin.familyapp.family;

import java.util.UUID;

/**
 * A Member's password was reset (story 23). Published inside the reset's transaction, after their
 * sessions were deleted, so a listener that ends more of the Member's access does it all or nothing
 * with the reset: the {@code mcp} module ends their Assistant connections (spec #167).
 */
public record PasswordResetCompleted(UUID memberId) {}
