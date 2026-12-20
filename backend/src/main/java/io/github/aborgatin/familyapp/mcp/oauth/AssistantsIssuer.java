package io.github.aborgatin.familyapp.mcp.oauth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Where Assistants reach the app: the OAuth issuer {@code https://<DOMAIN>} ({@code
 * ASSISTANTS_ISSUER} overrides it, e.g. for {@code scripts/dev.sh} on plain http) and the protected
 * resource {@code <issuer>/mcp}, the URL a Member adds as a connector.
 */
@Component
class AssistantsIssuer {

  static final String MCP_PATH = "/mcp";

  private final String url;

  AssistantsIssuer(@Value("${assistants.issuer}") String url) {
    this.url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  String url() {
    return url;
  }

  String resource() {
    return url + MCP_PATH;
  }
}
