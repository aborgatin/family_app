package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.error.ApiError;
import io.github.aborgatin.familyapp.error.FieldErrors;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

/**
 * Recipes' covers (spec #218, ticket #253): the pictures, which are not part of sync, for any
 * Member with a session. Which cover a Recipe has, and removing it, go through sync.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/recipes")
class RecipeCoversController {

  private final RecipeCovers covers;

  RecipeCoversController(RecipeCovers covers) {
    this.covers = covers;
  }

  /** Makes the {@code file} the Recipe's cover: {@code 201} with the new cover's id. */
  @PostMapping(path = "/{recipeId}/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ResponseEntity<Map<String, Object>> upload(
      @PathVariable UUID recipeId, @RequestParam(required = false) @Nullable MultipartFile file)
      throws IOException {
    if (file == null) {
      FieldErrors errors = new FieldErrors();
      errors.add("file", FieldErrors.REQUIRED);
      errors.throwIfAny();
    }
    UUID coverId = covers.set(recipeId, file.getBytes());
    return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("coverId", coverId));
  }

  /**
   * The picture. The device keeps it itself, so no cache does ({@code no-store}): it must go with
   * the rest on logout. As an attachment, like a Document's file.
   */
  @GetMapping("/covers/{coverId}")
  ResponseEntity<byte[]> read(@PathVariable UUID coverId) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename("cover.jpg").build().toString())
        .cacheControl(CacheControl.noStore())
        .body(covers.read(coverId));
  }

  /** A file over the multipart limit, found while the body is read, as in Documents. */
  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<ApiError> tooLarge(MaxUploadSizeExceededException ex) {
    return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
        .body(ApiError.of("recipe.cover_too_large"));
  }
}
