package io.github.aborgatin.familyapp.mcp.oauth;

import io.github.aborgatin.familyapp.family.Members;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2TokenIntrospectionClaimNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OAuth2IntrospectionAuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * The {@code /mcp} chain (spec #167 "The MCP chain"): a resource server taking bearer tokens only,
 * with no session and no CSRF. Every failure is {@code 401} with {@code WWW-Authenticate: Bearer
 * resource_metadata="…"}, which is how an Assistant finds where to sign in, never a redirect. A
 * token without {@code family} is {@code 403 insufficient_scope} naming it (the MCP spec's scope
 * challenge), so every tool call reaching the server has {@code family}.
 *
 * <p>A token is checked against the authorizations table on every request, so a disconnect or a
 * Password reset takes effect at once. It must be active, issued for this resource (its audience),
 * and its Member still there. Its principal is named by the Member id, as a session's is, so {@code
 * family.Members.current()} works unchanged; its authorities are {@code SCOPE_<scope>}. Each
 * accepted token records the call on its authorization, for Settings «Ассистенты» ({@link
 * Connections}), and carries its client's Assistant ({@link CallingAssistant}).
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class McpSecurityConfig {

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 2)
  SecurityFilterChain mcpSecurityFilterChain(
      HttpSecurity http,
      AssistantsIssuer issuer,
      OAuth2AuthorizationService authorizations,
      Members members,
      Connections connections)
      throws Exception {
    AuthenticationEntryPoint unauthorized =
        (request, response, exception) -> {
          response.setStatus(HttpStatus.UNAUTHORIZED.value());
          response.setHeader(
              HttpHeaders.WWW_AUTHENTICATE,
              "Bearer resource_metadata=\""
                  + issuer.url()
                  + ProtectedResourceMetadataController.PATH
                  + "\"");
        };
    AccessDeniedHandler withoutFamily =
        (request, response, exception) -> {
          response.setStatus(HttpStatus.FORBIDDEN.value());
          response.setHeader(
              HttpHeaders.WWW_AUTHENTICATE,
              "Bearer error=\"insufficient_scope\", scope=\""
                  + Scopes.FAMILY
                  + "\", resource_metadata=\""
                  + issuer.url()
                  + ProtectedResourceMetadataController.PATH
                  + "\"");
        };
    http.securityMatcher(AssistantsIssuer.MCP_PATH, AssistantsIssuer.MCP_PATH + "/**")
        .authorizeHttpRequests(
            requests -> requests.anyRequest().hasAuthority(Scopes.authority(Scopes.FAMILY)))
        .oauth2ResourceServer(
            resourceServer ->
                resourceServer
                    .authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler(withoutFamily)
                    .opaqueToken(
                        opaque ->
                            opaque.introspector(
                                introspector(issuer, authorizations, members, connections))))
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler(withoutFamily))
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable)
        .requestCache(cache -> cache.disable())
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        // Caddy sets Strict-Transport-Security; Spring's own would make it twice (#182).
        .headers(headers -> headers.httpStrictTransportSecurity(hsts -> hsts.disable()));
    return http.build();
  }

  private static OpaqueTokenIntrospector introspector(
      AssistantsIssuer issuer,
      OAuth2AuthorizationService authorizations,
      Members members,
      Connections connections) {
    return token -> {
      OAuth2Authorization authorization =
          authorizations.findByToken(token, OAuth2TokenType.ACCESS_TOKEN);
      OAuth2Authorization.Token<OAuth2AccessToken> accessToken =
          authorization == null ? null : authorization.getAccessToken();
      if (accessToken == null || !accessToken.isActive()) {
        throw new BadOpaqueTokenException("unknown or inactive token");
      }
      Map<String, Object> claims = new HashMap<>(accessToken.getClaims());
      if (!(claims.get("aud") instanceof List<?> audience)
          || !audience.contains(issuer.resource())) {
        throw new BadOpaqueTokenException("token for another resource");
      }
      String memberId = authorization.getPrincipalName();
      if (members.byId(UUID.fromString(memberId)).isEmpty()) {
        throw new BadOpaqueTokenException("the Member is gone");
      }
      connections.recordCall(authorization.getId());
      claims.put(OAuth2TokenIntrospectionClaimNames.ACTIVE, true);
      claims.put(
          CallingAssistant.CLAIM,
          connections.assistantOf(authorization.getRegisteredClientId()).name());
      claims.put(
          OAuth2TokenIntrospectionClaimNames.CLIENT_ID, authorization.getRegisteredClientId());
      List<GrantedAuthority> scopes =
          accessToken.getToken().getScopes().stream()
              .filter(scope -> Scopes.grantable(scope, accessToken.getToken().getScopes()))
              .map(scope -> (GrantedAuthority) new SimpleGrantedAuthority(Scopes.authority(scope)))
              .toList();
      return new OAuth2IntrospectionAuthenticatedPrincipal(memberId, claims, scopes);
    };
  }
}
