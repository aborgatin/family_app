package io.github.aborgatin.familyapp.mcp.oauth;

import java.util.ArrayList;
import java.util.List;
import org.springframework.lang.Nullable;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationGrantAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenClaimsContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

/**
 * An access token's audience is the {@code resource} the client asked for (RFC 8707): the token
 * request's, else the authorization request's. A client that names none gets the app's own MCP
 * resource. {@code /mcp} accepts only tokens for itself ({@link McpSecurityConfig}).
 */
final class Audience implements OAuth2TokenCustomizer<OAuth2TokenClaimsContext> {

  static final String RESOURCE = "resource";

  private final AssistantsIssuer issuer;

  Audience(AssistantsIssuer issuer) {
    this.issuer = issuer;
  }

  @Override
  public void customize(OAuth2TokenClaimsContext context) {
    if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
      return;
    }
    String resource = null;
    if (context.getAuthorizationGrant()
        instanceof OAuth2AuthorizationGrantAuthenticationToken grant) {
      resource = first(grant.getAdditionalParameters().get(RESOURCE));
    }
    if (resource == null && context.getAuthorization() != null) {
      OAuth2AuthorizationRequest request =
          context.getAuthorization().getAttribute(OAuth2AuthorizationRequest.class.getName());
      if (request != null) {
        resource = first(request.getAdditionalParameters().get(RESOURCE));
      }
    }
    // A mutable list: the claims are stored as JSON, and Spring reads back only allowed types.
    context
        .getClaims()
        .audience(new ArrayList<>(List.of(resource != null ? resource : issuer.resource())));
  }

  /** A parameter given once is a {@code String}; given several times, a {@code String[]}. */
  @Nullable
  private static String first(@Nullable Object value) {
    if (value instanceof String text) {
      return text;
    }
    if (value instanceof String[] texts && texts.length > 0) {
      return texts[0];
    }
    return null;
  }
}
