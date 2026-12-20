package io.github.aborgatin.familyapp.medical;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Member logged a new Medicine dose on a Child's card (spec #128 "Notification"). Published
 * inside the push operation that creates the dose, so a listener after the commit hears it only
 * when the push committed. Never for an edit, nor for a dose on a Member's card, nor for one dated
 * more than a day back, nor for a quiet write ({@code sync.Operation.quiet}: an Assistant import),
 * whoever enters it. {@code via} is the Assistant it came through ({@code Claude}), {@code null}
 * from a device.
 */
public record MedicineDoseLogged(
    UUID childId, UUID illnessId, UUID byMemberId, @Nullable String via) {}
