package io.github.aborgatin.familyapp.mcp.oauth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;

/**
 * The Assistant of the {@code /mcp} call being handled (spec #167 "Auth": decided by the client's
 * redirect URIs), read on the request's thread from the token's principal, where the {@code /mcp}
 * chain put it ({@link McpSecurityConfig}).
 */
public record CallingAssistant(String code, String name) {

  /** The principal's attribute holding the Assistant's code. */
  static final String CLAIM = "assistant";

  /**
   * The calling Assistant: {@code code} as the web app gets it ({@code CLAUDE}, {@code CHATGPT}),
   * {@code name} as an Operation's {@code via} carries it ({@code Claude}, {@code ChatGPT}).
   */
  public static CallingAssistant current() {
    Authentication caller = SecurityContextHolder.getContext().getAuthentication();
    if (caller == null
        || !(caller.getPrincipal() instanceof OAuth2AuthenticatedPrincipal principal)
        || !(principal.getAttribute(CLAIM) instanceof String code)) {
      throw new IllegalStateException("not an /mcp call");
    }
    Assistant assistant = Assistant.valueOf(code);
    return new CallingAssistant(assistant.name(), assistant.displayName());
  }
}
