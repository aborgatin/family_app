/**
 * The {@code files} module (ADR-0010, ADR-0015, ADR-0016): the stores of files outside PostgreSQL,
 * buckets in production, and their encryption. Its public API is {@link
 * io.github.aborgatin.familyapp.files.EncryptedFiles}, for files held whole (Documents, covers,
 * Links' pictures), and {@link io.github.aborgatin.familyapp.files.LargeEncryptedFiles}, for those
 * too large for that (Kept videos), in a bucket of their own with a key of their own. A module
 * puts, gets and deletes a file under an object key with a prefix of its own, and decides itself
 * who may read it: this one knows nothing of what the files are. The settings {@code DOCUMENTS_*}
 * keep their name from when their bucket held only Documents; the large files' are {@code
 * VIDEOS_*}. Dependencies: none.
 */
@ApplicationModule(displayName = "Files")
package io.github.aborgatin.familyapp.files;

import org.springframework.modulith.ApplicationModule;
