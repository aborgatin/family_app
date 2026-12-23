/**
 * The {@code files} module (ADR-0010, ADR-0016): the one store of files outside PostgreSQL, a
 * bucket in production, and their encryption. Its public API is {@link
 * io.github.aborgatin.familyapp.files.EncryptedFiles}: a module puts, gets and deletes a file under
 * an object key with a prefix of its own, and decides itself who may read it. It knows nothing of
 * Documents, covers or Links' pictures. The settings keep the names {@code DOCUMENTS_*} from when
 * it held only Documents. Dependencies: none.
 */
@ApplicationModule(displayName = "Files")
package io.github.aborgatin.familyapp.files;

import org.springframework.modulith.ApplicationModule;
