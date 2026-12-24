package io.github.aborgatin.familyapp.links.access;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.Nullable;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;

/** For the filter of a {@link BearerChain}: reads the key, and says whose the request is. */
public final class BearerKeys {

  private static final String BEARER = "Bearer ";

  private BearerKeys() {}

  /**
   * The key in {@code Authorization: Bearer}, or {@code null}. The scheme's case doesn't matter
   * (RFC 9110). Not to be logged.
   */
  @Nullable
  public static String of(HttpServletRequest request) {
    String header = request.getHeader(HttpHeaders.AUTHORIZATION);
    return header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())
        ? header.substring(BEARER.length()).strip()
        : null;
  }

  /** Makes the request this principal's, for this request only. */
  public static void authenticate(Object principal) {
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(new PreAuthenticatedAuthenticationToken(principal, "", List.of()));
    SecurityContextHolder.setContext(context);
  }
}
