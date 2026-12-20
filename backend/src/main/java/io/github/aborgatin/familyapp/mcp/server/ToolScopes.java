package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.oauth.Scopes;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Which scope each tool needs (spec #167 "Transport": {@code tools/list} depends on the token's
 * scopes). Read on the request's thread, where the {@code /mcp} chain put the token's scopes as
 * {@code SCOPE_<scope>} authorities. The {@code /mcp} chain already requires {@code family}, so a
 * refusal here is for a Medical scope: {@code medical} to read, {@code medical_write} to write.
 */
final class ToolScopes {

  private static final Map<String, String> REQUIRED =
      Map.ofEntries(
          Map.entry("whoami", Scopes.FAMILY),
          Map.entry("get_family", Scopes.FAMILY),
          Map.entry("list_lists", Scopes.FAMILY),
          Map.entry("get_list", Scopes.FAMILY),
          Map.entry("get_upcoming", Scopes.FAMILY),
          Map.entry("search_items", Scopes.FAMILY),
          Map.entry("get_goals_overview", Scopes.FAMILY),
          Map.entry("get_month_review", Scopes.FAMILY),
          Map.entry("create_list", Scopes.FAMILY),
          Map.entry("add_items", Scopes.FAMILY),
          Map.entry("update_item", Scopes.FAMILY),
          Map.entry("set_child_field", Scopes.FAMILY),
          Map.entry("check_in", Scopes.FAMILY),
          Map.entry("rate_month", Scopes.FAMILY),
          Map.entry("set_goal_value", Scopes.FAMILY),
          Map.entry("save_review_answers", Scopes.FAMILY),
          Map.entry("get_medical_history", Scopes.MEDICAL),
          Map.entry("list_documents", Scopes.MEDICAL),
          Map.entry("get_document", Scopes.MEDICAL),
          Map.entry("create_illness", Scopes.MEDICAL_WRITE),
          Map.entry("create_condition", Scopes.MEDICAL_WRITE),
          Map.entry("log_dose", Scopes.MEDICAL_WRITE),
          Map.entry("log_temperature", Scopes.MEDICAL_WRITE),
          Map.entry("add_note", Scopes.MEDICAL_WRITE),
          Map.entry("start_upload", Scopes.MEDICAL_WRITE),
          Map.entry("undo_import", Scopes.MEDICAL_WRITE));

  private ToolScopes() {}

  /**
   * The scope the caller's token lacks for this tool; empty when it has it, or when no such tool is
   * registered (the server answers that one itself).
   */
  static Optional<String> missingFor(String tool) {
    String scope = REQUIRED.get(tool);
    if (scope == null) {
      return Optional.empty();
    }
    return granted(scope) ? Optional.empty() : Optional.of(scope);
  }

  /** Whether the caller's token has the scope. */
  static boolean granted(String scope) {
    Authentication caller = SecurityContextHolder.getContext().getAuthentication();
    return caller != null
        && caller.getAuthorities().stream()
            .anyMatch(authority -> Scopes.authority(scope).equals(authority.getAuthority()));
  }

  static boolean visible(String tool) {
    return REQUIRED.containsKey(tool) && missingFor(tool).isEmpty();
  }

  /** Fails at startup for a registered tool without its scope here, so none is callable by all. */
  static String checked(String tool) {
    if (!REQUIRED.containsKey(tool)) {
      throw new IllegalStateException("no scope for the MCP tool " + tool);
    }
    return tool;
  }
}
