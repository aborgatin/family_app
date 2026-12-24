package io.github.aborgatin.familyapp.links.downloader;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.error.ApiError;
import io.github.aborgatin.familyapp.links.access.BearerChain;
import io.github.aborgatin.familyapp.links.access.BearerKeys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The downloader's chain (spec #235, ticket #268), built as the iOS Shortcut's ({@link
 * BearerChain}): what is under {@link #PATH} takes a downloader's key ({@link DownloaderKeys}) and
 * nothing else, and no other chain reads those keys. So what a key can do is what is under this
 * path. It is no Member's: the principal is the {@link Downloader}.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class DownloaderSecurityConfig {

  static final String PATH = "/api/downloader/";

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 4)
  SecurityFilterChain downloaderSecurityFilterChain(
      HttpSecurity http, DownloaderKeys keys, ObjectMapper json) throws Exception {
    return BearerChain.of(
        http,
        PATH,
        new KeyFilter(keys),
        response -> {
          response.setStatus(HttpStatus.UNAUTHORIZED.value());
          response.setContentType(MediaType.APPLICATION_JSON_VALUE);
          json.writeValue(response.getOutputStream(), ApiError.of("downloader_key.invalid"));
        });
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
      String key = BearerKeys.of(request);
      if (key != null) {
        keys.whose(key).ifPresent(BearerKeys::authenticate);
      }
      chain.doFilter(request, response);
    }
  }
}
