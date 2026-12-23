package io.github.aborgatin.familyapp.links.downloader;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The downloader's chain (spec #235, ticket #268), built as the iOS Shortcut's ({@code
 * links.shortcut.ShortcutSecurityConfig}): what is under {@link #PATH} takes a downloader's key
 * ({@link DownloaderKeys}) and nothing else, and no other chain reads those keys. So what a key can
 * do is what is under this path. It is no Member's: the principal is the {@link Downloader}.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class DownloaderSecurityConfig {

  static final String PATH = "/api/downloader/";

  private static final String BEARER = "Bearer ";

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 4)
  SecurityFilterChain downloaderSecurityFilterChain(
      HttpSecurity http, DownloaderKeys keys, ObjectMapper json) throws Exception {
    http.securityMatcher(PATH + "**")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        // Made here, not a bean: Spring Boot would add a filter bean to every request.
        .addFilterBefore(new KeyFilter(keys), AnonymousAuthenticationFilter.class)
        .exceptionHandling(
            exceptions ->
                exceptions.authenticationEntryPoint(
                    (request, response, exception) -> {
                      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                      response.setStatus(HttpStatus.UNAUTHORIZED.value());
                      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                      json.writeValue(
                          response.getOutputStream(), ApiError.of("downloader_key.invalid"));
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

  /**
   * Makes a request with a downloader's key that downloader's, for this request only. The key is
   * random and long, so wrong ones aren't counted. Never logs the header.
   */
  private static final class KeyFilter extends OncePerRequestFilter {

    private final DownloaderKeys keys;

    private KeyFilter(DownloaderKeys keys) {
      this.keys = keys;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      String header = request.getHeader(HttpHeaders.AUTHORIZATION);
      if (header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
        keys.whose(header.substring(BEARER.length()).strip()).ifPresent(this::authenticate);
      }
      chain.doFilter(request, response);
    }

    private void authenticate(Downloader downloader) {
      SecurityContext context = SecurityContextHolder.createEmptyContext();
      context.setAuthentication(new PreAuthenticatedAuthenticationToken(downloader, "", List.of()));
      SecurityContextHolder.setContext(context);
    }
  }
}
