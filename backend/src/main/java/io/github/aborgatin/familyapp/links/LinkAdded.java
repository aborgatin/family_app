package io.github.aborgatin.familyapp.links;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Link became newly seen in a Folder: a Member saved it there, or moved it there out of a Private
 * Folder. Not published for a move out of a Shared Folder, an edit, or an operation pushed again.
 * As {@code lists.ItemAdded}, it is published for a Private Folder too: a listener that tells other
 * Members checks who sees the Folder ({@link Links#folder}). Published inside the push operation,
 * so a listener runs in its transaction and rolls back with it; never for a quiet write. {@code
 * byMemberId} is the Member who did it (for a move, not always the Creator), {@code via} the
 * Assistant they did it through ({@code Claude}), {@code null} from their own device.
 */
public record LinkAdded(UUID folderId, UUID linkId, UUID byMemberId, @Nullable String via) {}
