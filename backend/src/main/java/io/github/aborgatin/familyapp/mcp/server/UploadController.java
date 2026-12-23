package io.github.aborgatin.familyapp.mcp.server;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The upload URLs of {@code start_upload} and {@code start_cover_upload} (spec #167 "Upload in two
 * steps"; ticket #180): {@code PUT /api/assistants/uploads/<token>} with the file's bytes as the
 * body, as {@code curl -T} sends it, whatever its {@code Content-Type}. No session, no CSRF token:
 * the one-time URL is the credential ({@code SecurityConfig}); any other method is {@code 405}.
 * Answers {@code 201} with {@code {documentId, title, url}}, or for a cover {@code {recipeId,
 * coverId, url}}. The path holds the secret, so nothing here logs it, and Caddy keeps no access log
 * (deployment.md, Caddy).
 */
@RestController
@ConditionalOnWebApplication
class UploadController {

  private final AssistantUploads uploads;

  UploadController(AssistantUploads uploads) {
    this.uploads = uploads;
  }

  @PutMapping(AssistantUploads.PATH + "{token}")
  ResponseEntity<Map<String, Object>> put(@PathVariable String token, HttpServletRequest request)
      throws IOException {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(uploads.receive(token, request.getInputStream()));
  }
}
