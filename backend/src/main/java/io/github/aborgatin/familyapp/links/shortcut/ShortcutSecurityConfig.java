package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.links.access.BearerChain;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The iOS Shortcut's chain (spec #235, ticket #266): what is under {@link #PATH} takes a Shortcut
 * key ({@link ShortcutKeyFilter}) and nothing else ({@link BearerChain}). No other chain reads a
 * Shortcut key, so a key opens nothing else: an endpoint is one of the key's uses exactly when it
 * is under this path. The keys' own endpoints, {@code /api/shortcut-keys}, are the API chain's.
 */
@ConditionalOnWebApplication
@Configuration(proxyBeanMethods = false)
class ShortcutSecurityConfig {

  static final String PATH = "/api/shortcut/";

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE + 3)
  SecurityFilterChain shortcutSecurityFilterChain(
      HttpSecurity http, ShortcutKeys keys, ShortcutErrors errors, Clock clock) throws Exception {
    return BearerChain.of(
        http,
        PATH,
        new ShortcutKeyFilter(keys, errors, clock),
        response -> errors.write(response, HttpStatus.UNAUTHORIZED, ShortcutMessages.KEY_INVALID));
  }
}
