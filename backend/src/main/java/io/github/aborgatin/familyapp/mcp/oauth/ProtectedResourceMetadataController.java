package io.github.aborgatin.familyapp.mcp.oauth;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The protected resource's metadata (RFC 9728), where an Assistant starts after {@code /mcp}
 * answers 401: the resource is {@code https://<DOMAIN>/mcp}, the URL the Member typed, and the
 * authorization server is the app itself. Served at the root and with the resource's path, the two
 * places MCP clients look.
 */
@ConditionalOnWebApplication
@RestController
class ProtectedResourceMetadataController {

  static final String PATH = "/.well-known/oauth-protected-resource";

  private final AssistantsIssuer issuer;

  ProtectedResourceMetadataController(AssistantsIssuer issuer) {
    this.issuer = issuer;
  }

  @GetMapping({PATH, PATH + AssistantsIssuer.MCP_PATH})
  Map<String, Object> metadata() {
    Map<String, Object> metadata = new LinkedHashMap<>();
    metadata.put("resource", issuer.resource());
    metadata.put("authorization_servers", List.of(issuer.url()));
    metadata.put("bearer_methods_supported", List.of("header"));
    metadata.put("scopes_supported", Scopes.OF_RESOURCE);
    return metadata;
  }
}
