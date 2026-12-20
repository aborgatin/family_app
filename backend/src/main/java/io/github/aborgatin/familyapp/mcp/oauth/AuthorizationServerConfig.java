package io.github.aborgatin.familyapp.mcp.oauth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationConverter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.session.DisableEncodeUrlFilter;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * The app's own OAuth 2.1 server for Assistants (spec #167 "Auth", ADR-0012): Spring Authorization
 * Server with the pieces it lacks in 1.5.x added here: {@code iss} in every authorization response
 * (RFC 9207), the token's audience from {@code resource} (RFC 8707, {@link Audience}), refresh
 * tokens for public clients, and the metadata that advertises them. Clients register at our own
 * {@code /oauth2/register} ({@link ClientRegistrationController}).
 *
 * <p>Authorize uses the Member's session from the app's login. Without one, this chain saves the
 * request in its own request cache ({@link OAuthRequestCache}; the app's chain keeps its cache off)
 * and sends the browser to {@code /login?continue=oauth}; the web app comes back to it after login.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class AuthorizationServerConfig {

  static final String LOGIN_TO_CONTINUE = "/login?continue=oauth";
  static final String CONSENT_PAGE = "/oauth/consent";
  static final String REGISTRATION_PATH = "/oauth2/register";

  /**
   * The metadata keeps only what the app serves to Assistants (#182): Spring's device flow,
   * introspection, JWK set, DPoP and mTLS entries go.
   */
  private static final Set<String> ADVERTISED_METADATA =
      Set.of(
          "issuer",
          "authorization_endpoint",
          "token_endpoint",
          "token_endpoint_auth_methods_supported",
          "registration_endpoint",
          "revocation_endpoint",
          "revocation_endpoint_auth_methods_supported",
          "scopes_supported",
          "response_types_supported",
          "grant_types_supported",
          "code_challenge_methods_supported",
          "authorization_response_iss_parameter_supported");

  /**
   * Before the app's chain, after the web bundle's (which leaves these paths alone). Its matcher is
   * only the server's endpoints: metadata, authorize, token, revoke, and the ones answered {@code
   * 404} by {@link UnservedEndpoints}.
   */
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 1)
  SecurityFilterChain authorizationServerSecurityFilterChain(
      HttpSecurity http,
      AssistantsIssuer issuer,
      RegisteredClientRepository clients,
      OAuth2AuthorizationService authorizations,
      OAuthRequestCache requestCache,
      AuthorizationServerSettings settings,
      Clock clock)
      throws Exception {
    OAuth2AuthorizationServerConfigurer server =
        OAuth2AuthorizationServerConfigurer.authorizationServer();
    http.securityMatcher(server.getEndpointsMatcher())
        .with(
            server,
            as ->
                as.tokenGenerator(tokenGenerator(issuer, clock))
                    .authorizationEndpoint(
                        endpoint ->
                            endpoint
                                .authenticationProviders(
                                    AuthorizationServerConfig::acceptLoopbackOnAnyPort)
                                .consentPage(CONSENT_PAGE)
                                .authorizationResponseHandler(AuthorizationServerConfig::sendCode)
                                .errorResponseHandler(AuthorizationServerConfig::sendError))
                    .clientAuthentication(
                        auth ->
                            auth.authenticationConverter(new PublicClientRefreshConverter())
                                .authenticationProvider(new PublicClientRefreshProvider(clients)))
                    .authorizationServerMetadataEndpoint(
                        metadata ->
                            metadata.authorizationServerMetadataCustomizer(
                                builder ->
                                    builder
                                        .scopes(scopes -> scopes.addAll(Scopes.SUPPORTED))
                                        .clientRegistrationEndpoint(
                                            issuer.url() + REGISTRATION_PATH)
                                        .grantTypes(
                                            grantTypes ->
                                                grantTypes.retainAll(
                                                    List.of("authorization_code", "refresh_token")))
                                        .tokenEndpointAuthenticationMethods(
                                            AuthorizationServerConfig::onlyPublicClients)
                                        .tokenRevocationEndpointAuthenticationMethods(
                                            AuthorizationServerConfig::onlyPublicClients)
                                        .claim(
                                            "authorization_response_iss_parameter_supported", true)
                                        .claims(
                                            claims ->
                                                claims.keySet().retainAll(ADVERTISED_METADATA)))))
        .addFilterBefore(new UnservedEndpoints(settings), DisableEncodeUrlFilter.class)
        // Caddy sets Strict-Transport-Security; Spring's own would make it twice (#182).
        .headers(headers -> headers.httpStrictTransportSecurity(hsts -> hsts.disable()))
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .requestCache(cache -> cache.requestCache(requestCache.cache()))
        .exceptionHandling(
            exceptions ->
                exceptions.defaultAuthenticationEntryPointFor(
                    new LoginUrlAuthenticationEntryPoint(LOGIN_TO_CONTINUE),
                    PathPatternRequestMatcher.withDefaults()
                        .matcher(HttpMethod.GET, "/oauth2/authorize")));
    return http.build();
  }

  @Bean
  AuthorizationServerSettings authorizationServerSettings(AssistantsIssuer issuer) {
    return AuthorizationServerSettings.builder().issuer(issuer.url()).build();
  }

  @Bean
  RegisteredClientRepository registeredClientRepository(JdbcOperations jdbc) {
    return new AnyScopeClients(new JdbcRegisteredClientRepository(jdbc));
  }

  @Bean
  OAuth2AuthorizationService oauth2AuthorizationService(
      JdbcOperations jdbc, RegisteredClientRepository clients) {
    return new MemberAuthorizations(new JdbcOAuth2AuthorizationService(jdbc, clients));
  }

  @Bean
  OAuth2AuthorizationConsentService oauth2AuthorizationConsentService(
      JdbcOperations jdbc, RegisteredClientRepository clients) {
    return new JdbcOAuth2AuthorizationConsentService(jdbc, clients);
  }

  /**
   * Opaque access tokens whose audience is the requested resource, and refresh tokens for public
   * clients too: Spring's own refresh-token generator issues none to a client without a secret, and
   * every Assistant is one.
   */
  private static OAuth2TokenGenerator<?> tokenGenerator(AssistantsIssuer issuer, Clock clock) {
    OAuth2AccessTokenGenerator accessTokens = new OAuth2AccessTokenGenerator();
    accessTokens.setAccessTokenCustomizer(new Audience(issuer));
    StringKeyGenerator refreshTokenValues =
        new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 96);
    OAuth2TokenGenerator<OAuth2RefreshToken> refreshTokens =
        context -> {
          if (!OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())) {
            return null;
          }
          Instant issuedAt = clock.instant();
          return new OAuth2RefreshToken(
              refreshTokenValues.generateKey(),
              issuedAt,
              issuedAt.plus(
                  context.getRegisteredClient().getTokenSettings().getRefreshTokenTimeToLive()));
        };
    return new DelegatingOAuth2TokenGenerator(accessTokens, refreshTokens);
  }

  /**
   * A registered loopback redirect matches on any port. Spring does this only for {@code 127.0.0.1}
   * and refuses {@code localhost}, which Claude Code uses; any other redirect still has to match
   * exactly.
   */
  private static void acceptLoopbackOnAnyPort(List<AuthenticationProvider> providers) {
    Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> redirect =
        context -> {
          if (!RedirectTable.sameLoopbackOnAnyPort(
              context
                  .<OAuth2AuthorizationCodeRequestAuthenticationToken>getAuthentication()
                  .getRedirectUri(),
              context.getRegisteredClient().getRedirectUris())) {
            OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_REDIRECT_URI_VALIDATOR
                .accept(context);
          }
        };
    for (AuthenticationProvider provider : providers) {
      if (provider instanceof OAuth2AuthorizationCodeRequestAuthenticationProvider codeRequests) {
        codeRequests.setAuthenticationValidator(
            redirect.andThen(
                OAuth2AuthorizationCodeRequestAuthenticationValidator.DEFAULT_SCOPE_VALIDATOR));
      }
    }
  }

  /** Every Assistant is a public client with PKCE: {@code none} is the only method. */
  private static void onlyPublicClients(List<String> methods) {
    methods.clear();
    methods.add(ClientAuthenticationMethod.NONE.getValue());
  }

  /**
   * Spring's endpoints the app doesn't serve to Assistants answer {@code 404} (#182): the device
   * flow, introspection and the JWK set. Spring Authorization Server 1.5 has no switch to turn them
   * off, so this filter runs first in the chain.
   */
  private static final class UnservedEndpoints extends OncePerRequestFilter {

    private final Set<String> paths;

    UnservedEndpoints(AuthorizationServerSettings settings) {
      this.paths =
          Set.of(
              settings.getDeviceAuthorizationEndpoint(),
              settings.getDeviceVerificationEndpoint(),
              settings.getTokenIntrospectionEndpoint(),
              settings.getJwkSetEndpoint());
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      if (paths.contains(request.getRequestURI().substring(request.getContextPath().length()))) {
        response.sendError(HttpStatus.NOT_FOUND.value());
        return;
      }
      chain.doFilter(request, response);
    }
  }

  private static final RedirectStrategy redirects = new DefaultRedirectStrategy();

  /** The code back to the client, with {@code iss} (RFC 9207). */
  private static void sendCode(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication)
      throws IOException {
    var result = (OAuth2AuthorizationCodeRequestAuthenticationToken) authentication;
    var uri =
        UriComponentsBuilder.fromUriString(result.getRedirectUri())
            .queryParam(OAuth2ParameterNames.CODE, result.getAuthorizationCode().getTokenValue());
    addStateAndIssuer(uri, result.getState());
    redirects.sendRedirect(request, response, uri.build(true).toUriString());
  }

  /**
   * An error back to the client as Spring sends it, with {@code iss} (RFC 9207: ChatGPT expects it
   * on errors too); a request without a usable redirect URI gets a plain 400.
   */
  private static void sendError(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
      throws IOException {
    var failure = (OAuth2AuthorizationCodeRequestAuthenticationException) exception;
    OAuth2Error error = failure.getError();
    var attempted = failure.getAuthorizationCodeRequestAuthentication();
    if (attempted == null || !StringUtils.hasText(attempted.getRedirectUri())) {
      response.sendError(HttpStatus.BAD_REQUEST.value(), error.toString());
      return;
    }
    var uri =
        UriComponentsBuilder.fromUriString(attempted.getRedirectUri())
            .queryParam(OAuth2ParameterNames.ERROR, error.getErrorCode());
    if (StringUtils.hasText(error.getDescription())) {
      uri.queryParam(OAuth2ParameterNames.ERROR_DESCRIPTION, encode(error.getDescription()));
    }
    if (StringUtils.hasText(error.getUri())) {
      uri.queryParam(OAuth2ParameterNames.ERROR_URI, encode(error.getUri()));
    }
    addStateAndIssuer(uri, attempted.getState());
    redirects.sendRedirect(request, response, uri.build(true).toUriString());
  }

  private static void addStateAndIssuer(UriComponentsBuilder uri, String state) {
    if (StringUtils.hasText(state)) {
      uri.queryParam(OAuth2ParameterNames.STATE, encode(state));
    }
    uri.queryParam("iss", encode(AuthorizationServerContextHolder.getContext().getIssuer()));
  }

  private static String encode(String value) {
    return UriUtils.encode(value, StandardCharsets.UTF_8);
  }

  /**
   * A refresh (or revocation) request from a public client: its {@code client_id} without a secret.
   * Spring accepts a public client only on the code exchange, with its PKCE verifier.
   */
  private static final class PublicClientRefreshConverter implements AuthenticationConverter {

    @Override
    public Authentication convert(HttpServletRequest request) {
      boolean refresh =
          "refresh_token".equals(request.getParameter(OAuth2ParameterNames.GRANT_TYPE));
      boolean revoke = request.getRequestURI().endsWith("/oauth2/revoke");
      if (!refresh && !revoke) {
        return null;
      }
      String clientId = request.getParameter(OAuth2ParameterNames.CLIENT_ID);
      if (!StringUtils.hasText(clientId)
          || request.getHeader("Authorization") != null
          || request.getParameter(OAuth2ParameterNames.CLIENT_SECRET) != null) {
        return null;
      }
      return new OAuth2ClientAuthenticationToken(
          clientId, ClientAuthenticationMethod.NONE, null, Map.of("public_refresh", true));
    }
  }

  /** Authenticates the request above: a registered client that has no secret. */
  private static final class PublicClientRefreshProvider implements AuthenticationProvider {

    private final RegisteredClientRepository clients;

    PublicClientRefreshProvider(RegisteredClientRepository clients) {
      this.clients = clients;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
      var token = (OAuth2ClientAuthenticationToken) authentication;
      if (!ClientAuthenticationMethod.NONE.equals(token.getClientAuthenticationMethod())
          || !Boolean.TRUE.equals(token.getAdditionalParameters().get("public_refresh"))) {
        return null;
      }
      RegisteredClient client = clients.findByClientId((String) token.getPrincipal());
      if (client == null
          || !client.getClientAuthenticationMethods().contains(ClientAuthenticationMethod.NONE)) {
        throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
      }
      return new OAuth2ClientAuthenticationToken(client, ClientAuthenticationMethod.NONE, null);
    }

    @Override
    public boolean supports(Class<?> type) {
      return OAuth2ClientAuthenticationToken.class.isAssignableFrom(type);
    }
  }
}
