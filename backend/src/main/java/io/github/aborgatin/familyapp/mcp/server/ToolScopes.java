package io.github.aborgatin.familyapp.mcp.server;

import java.util.Map;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Which scope each tool needs (spec #167 "Transport": {@code tools/list} depends on the token's
 * scopes). Read on the request's thread, where the {@code /mcp} chain put the token's scopes as
 * {@code SCOPE_<scope>} authorities; a tool missing here is never shown.
 */
final class ToolScopes {

  static final String FAMILY = "family";

  private static final Map<String, String> REQUIRED = Map.of("whoami", FAMILY);

  private ToolScopes() {}

  /** The scope the caller's token lacks for this tool, or empty when it may use it. */
  static Optional<String> missingFor(String tool) {
    String scope = REQUIRED.get(tool);
    if (scope == null) {
      return Optional.of("unknown");
    }
    Authentication caller = SecurityContextHolder.getContext().getAuthentication();
    boolean granted =
        caller != null
            && caller.getAuthorities().stream()
                .anyMatch(authority -> ("SCOPE_" + scope).equals(authority.getAuthority()));
    return granted ? Optional.empty() : Optional.of(scope);
  }

  static boolean visible(String tool) {
    return missingFor(tool).isEmpty();
  }
}
