package io.github.aborgatin.familyapp.family.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Security for the whole app (spec #5, Authentication & session). Every {@code /api/**} endpoint
 * needs a session except the public ones listed here; failures are {@code {code, params}} bodies,
 * never redirects or HTML.
 *
 * <p>CSRF uses the SPA pattern: the {@code XSRF-TOKEN} cookie is readable by JS and comes back as
 * the {@code X-XSRF-TOKEN} header on every non-GET request. The token is sent back raw (no
 * per-request masking), which is what the web client does.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

  private static final String OAUTH_REGISTER = "/oauth2/register";
  private static final String ASSISTANT_UPLOADS = "/api/assistants/uploads/*";

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      ApiErrorWriter errors,
      SecurityContextRepository securityContextRepository,
      // Both cookies are Secure, as the session cookie's setting says (false only for dev.sh).
      @Value("${server.servlet.session.cookie.secure}") boolean secureCookies)
      throws Exception {
    CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrfTokens.setCookieCustomizer(
        cookie -> cookie.path("/").secure(secureCookies).sameSite("Lax"));

    http.authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers("/actuator/health")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/auth/session")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/auth/bootstrap", "/api/auth/login")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/invites/by-token/*")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/invites/by-token/*/accept")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/password-resets/by-token/*")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/password-resets/by-token/*/complete")
                    .permitAll()
                    // Assistants' OAuth (spec #167): metadata, registration, authorize and token.
                    // Authorize and token are answered by the authorization server's own chain
                    // (mcp.oauth) before this one; listed so the public surface is in one place.
                    .requestMatchers(
                        HttpMethod.GET,
                        "/.well-known/oauth-authorization-server",
                        "/.well-known/oauth-protected-resource",
                        "/.well-known/oauth-protected-resource/mcp")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, OAUTH_REGISTER, "/oauth2/token")
                    .permitAll()
                    .requestMatchers("/oauth2/authorize")
                    .permitAll()
                    // An Assistant's Document upload (#180): its one-time URL is the credential.
                    // Every method, so any but PUT is the controller's 405, not a 401.
                    .requestMatchers(ASSISTANT_UPLOADS)
                    .permitAll()
                    .requestMatchers("/api/**", "/actuator/**")
                    .authenticated()
                    // The web bundle and its SPA routes are public.
                    .anyRequest()
                    .permitAll())
        .csrf(
            csrf ->
                // Registration is a cross-site JSON call by an Assistant: no session, no cookie.
                // So is an upload's PUT (curl -T), whose URL is its credential.
                csrf.ignoringRequestMatchers(OAUTH_REGISTER, ASSISTANT_UPLOADS)
                    .csrfTokenRepository(csrfTokens)
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
        .securityContext(context -> context.securityContextRepository(securityContextRepository))
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(
                        (request, response, ex) ->
                            errors.write(response, HttpStatus.UNAUTHORIZED, "auth.required"))
                    // No rule checks roles, so the only access denial is a CSRF failure; an
                    // anonymous request to a protected endpoint goes to the entry point above.
                    .accessDeniedHandler(
                        (request, response, ex) ->
                            errors.write(response, HttpStatus.FORBIDDEN, "auth.csrf_invalid")))
        .requestCache(cache -> cache.disable())
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        // Caddy sets Strict-Transport-Security; Spring's own would make it twice (#182).
        .headers(headers -> headers.httpStrictTransportSecurity(hsts -> hsts.disable()));
    return http.build();
  }

  @Bean
  SecurityContextRepository securityContextRepository() {
    return new HttpSessionSecurityContextRepository();
  }
}
