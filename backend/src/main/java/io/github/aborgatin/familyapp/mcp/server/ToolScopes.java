package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.oauth.Scopes;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Which scope each tool needs (spec #167 "Transport": {@code tools/list} depends on the token's
 * scopes), as the tool's definition in {@code Tools} gives it: in its {@code _meta} under {@link
 * #META_KEY}. Read on the request's thread, where the {@code /mcp} chain put the token's scopes as
 * {@code SCOPE_<scope>} authorities. The {@code /mcp} chain already requires {@code family}, so a
 * refusal here is for a Medical scope: {@code medical} to read, {@code medical_write} to write. A
 * tool whose need depends on the data checks {@link #granted} itself ({@code undo_import}).
 */
final class ToolScopes {

  /** The {@code _meta} key of the scope a tool needs. */
  static final String META_KEY = "familyapp/scope";

  private final Map<String, String> required = new HashMap<>();

  /** Fails at startup for a tool without its scope, so none is callable by all. */
  ToolScopes(Collection<McpSchema.Tool> tools) {
    for (McpSchema.Tool tool : tools) {
      if (!(tool.meta() != null && tool.meta().get(META_KEY) instanceof String scope)) {
        throw new IllegalStateException("no scope for the MCP tool " + tool.name());
      }
      required.put(tool.name(), scope);
    }
  }

  /** A tool definition's {@code _meta}: the scope it needs. */
  static Map<String, Object> meta(String scope) {
    return Map.of(META_KEY, scope);
  }

  /**
   * The scope the caller's token lacks for this tool; empty when it has it, or when no such tool is
   * registered (the server answers that one itself).
   */
  Optional<String> missingFor(String tool) {
    String scope = required.get(tool);
    if (scope == null) {
      return Optional.empty();
    }
    return granted(scope) ? Optional.empty() : Optional.of(scope);
  }

  boolean visible(String tool) {
    return required.containsKey(tool) && missingFor(tool).isEmpty();
  }

  /** Whether the caller's token has the scope. */
  static boolean granted(String scope) {
    Authentication caller = SecurityContextHolder.getContext().getAuthentication();
    return caller != null
        && caller.getAuthorities().stream()
            .anyMatch(authority -> Scopes.authority(scope).equals(authority.getAuthority()));
  }
}
