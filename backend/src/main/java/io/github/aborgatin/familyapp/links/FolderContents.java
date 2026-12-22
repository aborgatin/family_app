package io.github.aborgatin.familyapp.links;

import java.util.List;

/** A Folder with its Links, newest first, as one Member sees it ({@link Links#contents}). */
public record FolderContents(SeenFolder folder, List<SavedLink> links) {}
