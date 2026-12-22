package io.github.aborgatin.familyapp.links.shortcut;

import java.time.Clock;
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
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * The iOS Shortcut's chain (spec #235, ticket #266): what is under {@link #PATH} takes a Shortcut
 * key ({@link ShortcutKeyFilter}) and nothing else. It reads no session, so a logged-in browser is
 * nobody here, and needs no CSRF token, as no cookie counts. No other chain reads a Shortcut key,
 * so a key opens nothing else: an endpoint is one of the key's uses exactly when it is under this
 * path. The keys' own endpoints, {@code /api/shortcut-keys}, are the API chain's.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class ShortcutSecurityConfig {

  static final String PATH = "/api/shortcut/";

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 3)
  SecurityFilterChain shortcutSecurityFilterChain(
      HttpSecurity http, ShortcutKeys keys, ShortcutErrors errors, Clock clock) throws Exception {
    http.securityMatcher(PATH + "**")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        // Made here, not a bean: Spring Boot would add a filter bean to every request.
        .addFilterBefore(
            new ShortcutKeyFilter(keys, errors, clock), AnonymousAuthenticationFilter.class)
        .exceptionHandling(
            exceptions ->
                exceptions.authenticationEntryPoint(
                    (request, response, exception) -> {
                      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                      errors.write(response, HttpStatus.UNAUTHORIZED, ShortcutMessages.KEY_INVALID);
                    }))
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
}
