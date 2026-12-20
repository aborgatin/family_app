package io.github.aborgatin.familyapp.mcp.oauth;

import java.security.Principal;
import java.util.List;
import org.springframework.lang.Nullable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

/**
 * The authorizations table, storing the signed-in Member as just their id. Spring keeps the
 * session's whole principal with each authorization as JSON, and the app's principal type is
 * internal to {@code family}, so it is replaced by a plain one named by the Member id, the only
 * thing read back.
 */
final class MemberAuthorizations implements OAuth2AuthorizationService {

  private final OAuth2AuthorizationService delegate;

  MemberAuthorizations(OAuth2AuthorizationService delegate) {
    this.delegate = delegate;
  }

  @Override
  public void save(OAuth2Authorization authorization) {
    Object principal = authorization.getAttribute(Principal.class.getName());
    if (principal instanceof Authentication member && !(member.getPrincipal() instanceof String)) {
      authorization =
          OAuth2Authorization.from(authorization)
              .attribute(
                  Principal.class.getName(),
                  UsernamePasswordAuthenticationToken.authenticated(
                      member.getName(), null, List.of()))
              .build();
    }
    delegate.save(authorization);
  }

  @Override
  public void remove(OAuth2Authorization authorization) {
    delegate.remove(authorization);
  }

  @Override
  @Nullable
  public OAuth2Authorization findById(String id) {
    return delegate.findById(id);
  }

  @Override
  @Nullable
  public OAuth2Authorization findByToken(String token, @Nullable OAuth2TokenType tokenType) {
    return delegate.findByToken(token, tokenType);
  }
}
