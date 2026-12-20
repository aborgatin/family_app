package io.github.aborgatin.familyapp.mcp.oauth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login continuing to an Assistant's authorization (spec #167 "Who is signing in"): after {@code
 * /login?continue=oauth}, the web app asks for the request saved before login and navigates the
 * whole page to it. Handed over once; {@code 204} when there is none.
 */
@ConditionalOnWebApplication
@RestController
class OAuthContinueController {

  private final OAuthRequestCache requestCache;

  OAuthContinueController(OAuthRequestCache requestCache) {
    this.requestCache = requestCache;
  }

  @GetMapping("/api/assistants/oauth-continue")
  ResponseEntity<Map<String, String>> savedRequest(
      HttpServletRequest request, HttpServletResponse response) {
    return requestCache
        .takeSaved(request, response)
        .map(url -> ResponseEntity.ok(Map.of("url", url)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }
}
