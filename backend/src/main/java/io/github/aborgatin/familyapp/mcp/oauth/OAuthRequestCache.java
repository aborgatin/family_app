package io.github.aborgatin.familyapp.mcp.oauth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.Optional;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.stereotype.Component;

/**
 * The authorization request an Assistant started before the Member logged in, kept in the session
 * (spec #167 "Who is signing in"). Only the authorization server's chain saves into it, and only a
 * {@code GET /oauth2/authorize}; {@link OAuthContinueController} hands it to the web app once.
 */
@Component
class OAuthRequestCache {

  private final HttpSessionRequestCache cache = new HttpSessionRequestCache();

  OAuthRequestCache() {
    cache.setSessionAttrName("FAMILY_APP_OAUTH_SAVED_REQUEST");
    cache.setRequestMatcher(
        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/oauth2/authorize"));
    // Read back by the continue endpoint, not by a request carrying ?continue.
    cache.setMatchingRequestParameterName(null);
  }

  RequestCache cache() {
    return cache;
  }

  /**
   * The saved request's path and query, taken out of the session, if one was saved and it is an
   * authorization request of this server.
   */
  Optional<String> takeSaved(HttpServletRequest request, HttpServletResponse response) {
    SavedRequest saved = cache.getRequest(request, response);
    if (saved == null) {
      return Optional.empty();
    }
    cache.removeRequest(request, response);
    URI uri = URI.create(saved.getRedirectUrl());
    if (!"/oauth2/authorize".equals(uri.getRawPath())) {
      return Optional.empty();
    }
    return Optional.of(
        uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
  }
}
