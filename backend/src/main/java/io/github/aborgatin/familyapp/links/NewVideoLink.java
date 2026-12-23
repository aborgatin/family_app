package io.github.aborgatin.familyapp.links;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Link to make of a video from a phone ({@link KeptVideos#saveAsLink}): its id, the client's as
 * for every Link (S3), its Folder, and the title and note, which may be missing or blank.
 */
public record NewVideoLink(
    UUID linkId, UUID folderId, @Nullable String title, @Nullable String note) {}
