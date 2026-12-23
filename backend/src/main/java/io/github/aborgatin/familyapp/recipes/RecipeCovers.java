package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.files.EncryptedFiles;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

/**
 * Recipes' covers (spec #218, ticket #253, ADR-0016): the picture made small ({@link CoverImage}),
 * kept encrypted under {@code recipe-covers/}. A new cover is a new object under a new id, which
 * the Recipe then names; an object never changes, and is deleted once no Recipe names it.
 */
@Service
public class RecipeCovers {

  /** The content types a cover may have. */
  public static final Set<String> TYPES = Set.of("image/jpeg", "image/png");

  /** The largest file taken: 20 MB, the multipart limit, checked for an upload of any other way. */
  private final DataSize maxSize;

  private final RecipeRepository recipes;
  private final EncryptedFiles files;
  private final SyncLock lock;
  private final TransactionTemplate transaction;

  RecipeCovers(
      RecipeRepository recipes,
      EncryptedFiles files,
      SyncLock lock,
      TransactionTemplate transaction,
      @Value("${spring.servlet.multipart.max-file-size}") DataSize maxSize) {
    this.recipes = recipes;
    this.files = files;
    this.lock = lock;
    this.transaction = transaction;
    this.maxSize = maxSize;
  }

  /**
   * Makes the picture the Recipe's cover, in place of any it has, and answers the cover's id.
   * {@code recipe.not_found} (404) for a Recipe that isn't there, {@code recipe.cover_too_large}
   * (413), {@code recipe.cover_unsupported_type} (415).
   */
  UUID set(UUID recipeId, byte[] file) {
    return set(recipeId, file, set -> {});
  }

  /** A cover just set: the Recipe's name, and its Versions before and after. */
  public record CoverSet(UUID coverId, String recipeName, long versionBefore, long version) {}

  /**
   * {@link #set(UUID, byte[])} for another module (an Assistant's upload, ticket #254): {@code
   * alongside} runs in the transaction that gives the Recipe its cover, so what it writes is there
   * exactly when the cover is.
   */
  public UUID set(UUID recipeId, byte[] file, Consumer<CoverSet> alongside) {
    present(recipeId);
    if (file.length > maxSize.toBytes()) {
      throw CoverImage.tooLarge();
    }
    byte[] picture = CoverImage.of(file);
    UUID coverId = UUID.randomUUID();
    files.put(objectKey(coverId), picture);
    try {
      transaction.executeWithoutResult(
          status -> {
            lock.lock();
            // Read again: changed, or deleted, while the picture was being stored.
            Recipe recipe = present(recipeId);
            deleteOnceUnused(recipe.coverId());
            long versionBefore = recipe.version();
            recipe.changeCover(coverId);
            Recipe saved = recipes.saveAndFlush(recipe);
            alongside.accept(
                new CoverSet(coverId, saved.contents().name(), versionBefore, saved.version()));
          });
    } catch (RuntimeException e) {
      // Not what failed after the commit: the Recipe names the new cover then.
      if (!isNamed(coverId)) {
        files.delete(objectKey(coverId));
      }
      throw e;
    }
    return coverId;
  }

  /** The largest file taken, in bytes. */
  public long maxSize() {
    return maxSize.toBytes();
  }

  /**
   * The picture, a JPEG, of a cover a Recipe names; {@code recipe.cover_not_found} (404) else, or
   * when the store has lost it.
   */
  byte[] read(UUID coverId) {
    return (isNamed(coverId) ? files.get(objectKey(coverId)) : Optional.<byte[]>empty())
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    "recipe.cover_not_found",
                    Map.of("coverId", coverId.toString())));
  }

  /**
   * Deletes the cover ({@code null}: none), which the current transaction takes from its Recipe,
   * once that is committed.
   */
  void deleteOnceUnused(@Nullable UUID coverId) {
    if (coverId != null) {
      files.deleteAfterCommit(objectKey(coverId), () -> !isNamed(coverId));
    }
  }

  private Recipe present(UUID recipeId) {
    return recipes
        .findById(recipeId)
        .filter(recipe -> !recipe.deleted())
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    "recipe.not_found",
                    Map.of("recipeId", recipeId.toString())));
  }

  private boolean isNamed(UUID coverId) {
    return recipes.existsByCoverIdAndDeletedFalse(coverId);
  }

  private static String objectKey(UUID coverId) {
    return "recipe-covers/" + coverId;
  }
}
