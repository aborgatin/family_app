package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.files.LargeEncryptedFiles.Stored;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;

/**
 * A Link's Kept video (GLOSSARY, ADR-0015): the encrypted object {@code links/<id>} in the videos'
 * bucket. A file never changes: another video is another id.
 *
 * @param size of the plain file, in bytes
 * @param chunkSize of the chunks it is encrypted in, plain
 * @param contentType {@code video/mp4} or {@code video/quicktime}, by what the file holds
 */
@Embeddable
record KeptVideo(
    @Column(name = "video_id") UUID id,
    @Column(name = "video_size") Long size,
    @Column(name = "video_chunk_size") Integer chunkSize,
    @Column(name = "video_type") String contentType) {

  Stored stored() {
    return new Stored(size, chunkSize);
  }

  static String objectKey(UUID videoId) {
    return "links/" + videoId;
  }
}
