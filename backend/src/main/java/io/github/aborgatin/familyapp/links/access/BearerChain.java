package io.github.aborgatin.familyapp.links.access;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A chain whose endpoints take a key and nothing else. It reads no session, so a logged-in browser
 * is nobody there, and needs no CSRF token, as no cookie counts.
 */
public final class BearerChain {

  /** Writes the {@code 401} of a request without a valid key. */
  @FunctionalInterface
  public interface Refusal {
    void write(HttpServletResponse response) throws IOException;
  }

  private BearerChain() {}

  /**
   * The chain of everything under {@code path}. {@code keys} authenticates a request that has a
   * valid key ({@link BearerKeys}) and lets the others go on, to be refused here. It is made for
   * the chain, not a bean: Spring Boot would add a filter bean to every request.
   */
  public static SecurityFilterChain of(
      HttpSecurity http, String path, OncePerRequestFilter keys, Refusal refusal) throws Exception {
    http.securityMatcher(path + "**")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .addFilterBefore(keys, AnonymousAuthenticationFilter.class)
        .exceptionHandling(
            exceptions ->
                exceptions.authenticationEntryPoint(
                    (request, response, exception) -> {
                      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                      refusal.write(response);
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
