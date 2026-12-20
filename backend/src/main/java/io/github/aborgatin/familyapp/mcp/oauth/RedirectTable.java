package io.github.aborgatin.familyapp.mcp.oauth;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.lang.Nullable;

/**
 * The fixed list of redirect URIs a client may register with, and the Assistant each one means
 * (spec #167 "Auth", the redirect table). A loopback redirect only reaches the Member's own
 * machine, so there the client's name says which Assistant's tool it is.
 */
final class RedirectTable {

  private static final String CLAUDE_WEB = "https://claude.ai/api/mcp/auth_callback";
  private static final String CHATGPT_STABLE =
      "https://chatgpt.com/connector_platform_oauth_redirect";
  private static final Pattern CHATGPT_CALLBACK =
      Pattern.compile("https://chatgpt\\.com/connector/oauth/[A-Za-z0-9_-]+");
  private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1");
  private static final Set<String> INSPECTOR_PATHS =
      Set.of("/oauth/callback", "/oauth/callback/debug");

  /** Who a registration belongs to; {@code loopback} for a tool on the Member's computer. */
  record Decision(Assistant assistant, boolean loopback) {}

  /** A registration the table refuses, with its RFC 7591 error code. */
  static final class Refused extends Exception {
    private static final long serialVersionUID = 1L;

    private final String error;

    Refused(String error, String description) {
      super(description);
      this.error = error;
    }

    String error() {
      return error;
    }
  }

  private enum Kind {
    CLAUDE_WEB,
    CHATGPT_WEB,
    LOOPBACK,
    INSPECTOR
  }

  private final boolean inspectorAllowed;

  /** {@code inspectorAllowed}: MCP Inspector's redirect is accepted (the dev profile only). */
  RedirectTable(boolean inspectorAllowed) {
    this.inspectorAllowed = inspectorAllowed;
  }

  Decision decide(@Nullable List<String> redirectUris, @Nullable String clientName) throws Refused {
    if (redirectUris == null || redirectUris.isEmpty()) {
      throw new Refused("invalid_redirect_uri", "redirect_uris is required");
    }
    Set<Kind> kinds = new HashSet<>();
    for (String uri : redirectUris) {
      Kind kind = kindOf(uri);
      if (kind == null) {
        throw new Refused("invalid_redirect_uri", "redirect URI not allowed: " + uri);
      }
      kinds.add(kind);
    }
    if (kinds.size() > 1) {
      throw new Refused("invalid_redirect_uri", "redirect URIs of different Assistants");
    }
    return switch (kinds.iterator().next()) {
      case CLAUDE_WEB -> new Decision(Assistant.CLAUDE, false);
      case CHATGPT_WEB -> new Decision(Assistant.CHATGPT, false);
      case INSPECTOR -> new Decision(Assistant.INSPECTOR, true);
      case LOOPBACK -> new Decision(loopbackAssistant(clientName), true);
    };
  }

  private static Assistant loopbackAssistant(@Nullable String clientName) throws Refused {
    String name = clientName == null ? "" : clientName.toLowerCase(Locale.ROOT);
    if (name.contains("claude")) {
      return Assistant.CLAUDE;
    }
    if (name.contains("codex")) {
      return Assistant.CHATGPT;
    }
    throw new Refused(
        "invalid_client_metadata", "a loopback client_name must name Claude or Codex");
  }

  /**
   * Whether an authorization request's redirect is one of the client's registered loopback
   * redirects on another port: same scheme, host and path (RFC 8252 §7.3; Claude Code and Codex
   * listen on a new port each run). Never true for a redirect that isn't loopback.
   */
  static boolean sameLoopbackOnAnyPort(@Nullable String requested, Collection<String> registered) {
    URI asked = loopback(requested);
    if (asked == null) {
      return false;
    }
    return registered.stream()
        .map(RedirectTable::loopback)
        .anyMatch(
            known ->
                known != null
                    && known.getHost().equals(asked.getHost())
                    && known.getRawPath().equals(asked.getRawPath()));
  }

  /** The URI when it is an {@code http} loopback redirect with nothing but a port and a path. */
  @Nullable
  private static URI loopback(@Nullable String uri) {
    if (uri == null) {
      return null;
    }
    URI parsed;
    try {
      parsed = new URI(uri);
    } catch (URISyntaxException e) {
      return null;
    }
    boolean loopback =
        "http".equals(parsed.getScheme())
            && parsed.getHost() != null
            && LOOPBACK_HOSTS.contains(parsed.getHost())
            && parsed.getRawPath() != null
            && parsed.getRawUserInfo() == null
            && parsed.getRawQuery() == null
            && parsed.getRawFragment() == null;
    return loopback ? parsed : null;
  }

  @Nullable
  private Kind kindOf(String uri) {
    if (CLAUDE_WEB.equals(uri)) {
      return Kind.CLAUDE_WEB;
    }
    if (CHATGPT_STABLE.equals(uri) || CHATGPT_CALLBACK.matcher(uri).matches()) {
      return Kind.CHATGPT_WEB;
    }
    URI parsed = loopback(uri);
    if (parsed == null) {
      return null;
    }
    if ("/callback".equals(parsed.getRawPath())) {
      return Kind.LOOPBACK;
    }
    if (inspectorAllowed && INSPECTOR_PATHS.contains(parsed.getRawPath())) {
      return Kind.INSPECTOR;
    }
    return null;
  }
}
