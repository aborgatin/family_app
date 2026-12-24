package io.github.aborgatin.familyapp.links;

import java.util.UUID;

/**
 * A Shared Folder stopped being Shared: its Owner made it Private or deleted it. Published inside
 * the push operation that does it, as {@link LinkAdded}.
 */
public record FolderUnshared(UUID folderId) {}
