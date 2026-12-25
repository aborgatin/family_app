/**
 * The {@code links} module (spec #235): Folders and the Links in them, each Member's Pins of
 * Folders, and the Folder each Member used last. Written only through the sync push and read
 * through the pull: a {@code sync.SyncableTable} per table. Its REST endpoints are only the iOS
 * Shortcut's and its keys' ({@code links.shortcut}, ticket #266), the Links' pictures and their
 * Kept videos ({@link KeptVideos}, ticket #267), and the downloader's jobs ({@code
 * DownloaderController}, its access {@code links.downloader}, ticket #268). What a Link's page says
 * of itself is read by {@code links.preview} (ticket #263), and what the app keeps of it, its Kept
 * page, by {@code links.page} (ticket #308; {@code KeptPagesController} asks for one again). It
 * copies the patterns of {@code lists}, not its tables.
 *
 * <p>Public API: the events {@link LinkAdded} and {@link FolderUnshared}, and the {@link Links}
 * query interface with what it answers ({@link FolderSummary}, {@link SeenFolder}, {@link
 * SavedLink}, {@link FolderContents}). {@link KeptVideos} with {@link NewVideoLink} is public for
 * {@code links.shortcut} only. Dependencies: {@code links → sync}, {@code links → error}, {@code
 * links → icon}, {@code links → text}, {@code links → files} and {@code links → picture} (the
 * Links' pictures and videos), {@code links → lists} (only the {@code Visibility} enum), {@code
 * links → family} ({@code Members}, the {@code FirstMemberRegistered} and {@code MemberJoined}
 * events, for the starting Folder, and {@code PasswordResetCompleted}, which ends the Shortcut
 * keys).
 */
@ApplicationModule(displayName = "Links")
package io.github.aborgatin.familyapp.links;

import org.springframework.modulith.ApplicationModule;
