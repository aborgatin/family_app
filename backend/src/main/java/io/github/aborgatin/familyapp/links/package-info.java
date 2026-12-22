/**
 * The {@code links} module (spec #235): Folders and the Links in them, each Member's Pins of
 * Folders, and the Folder each Member used last. Written only through the sync push and read
 * through the pull: a {@code sync.SyncableTable} per table. Its only REST endpoints are the iOS
 * Shortcut's and its keys' ({@code links.shortcut}, ticket #266). It copies the patterns of {@code
 * lists}, not its tables.
 *
 * <p>Public API: the events {@link LinkAdded} and {@link FolderUnshared}, and the {@link Links}
 * query interface with what it answers ({@link FolderSummary}, {@link SeenFolder}, {@link
 * SavedLink}, {@link FolderContents}). Dependencies: {@code links → sync}, {@code links → error},
 * {@code links → icon}, {@code links → lists} (only the {@code Visibility} enum), {@code links →
 * family} ({@code Members}, the {@code FirstMemberRegistered} and {@code MemberJoined} events, for
 * the starting Folder, and {@code PasswordResetCompleted}, which ends the Shortcut keys).
 */
@ApplicationModule(displayName = "Links")
package io.github.aborgatin.familyapp.links;

import org.springframework.modulith.ApplicationModule;
