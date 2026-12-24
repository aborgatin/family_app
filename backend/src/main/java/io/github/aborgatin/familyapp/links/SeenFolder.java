package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.lists.Visibility;
import java.util.UUID;

/**
 * A Folder as one Member sees it ({@link Links#foldersSeenBy}): whether they pinned it, and how
 * many Links it holds.
 */
public record SeenFolder(
    UUID id, String name, Visibility visibility, UUID ownerId, boolean pinned, int links) {}
