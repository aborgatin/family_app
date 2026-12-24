package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.links.access.BearerKeys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads the Shortcut key from {@code Authorization: Bearer} and makes the request its Member's, for
 * this request only; the principal is named by the Member id, as a session's is, so {@code
 * family.Members.current()} works unchanged. Without a valid key the request goes on as nobody's
 * and the chain refuses it. Counts each key's calls, and the wrong keys of each client address: an
 * address at its limit is refused before its key is looked up. Never logs the header.
 */
final class ShortcutKeyFilter extends OncePerRequestFilter {

  /** Saving one Link takes two calls. */
  static final int CALLS_PER_KEY = 30;

  static final int WRONG_KEYS_PER_ADDRESS = 20;
  static final Duration WINDOW = Duration.ofMinutes(1);

  private final ShortcutKeys keys;
  private final ShortcutErrors errors;
  private final CallLimit<UUID> calls;
  private final CallLimit<String> wrongKeys;

  ShortcutKeyFilter(ShortcutKeys keys, ShortcutErrors errors, Clock clock) {
    this.keys = keys;
    this.errors = errors;
    this.calls = new CallLimit<>(CALLS_PER_KEY, WINDOW, clock);
    this.wrongKeys = new CallLimit<>(WRONG_KEYS_PER_ADDRESS, WINDOW, clock);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String key = BearerKeys.of(request);
    if (key != null) {
      String address = request.getRemoteAddr();
      Optional<Duration> wait = wrongKeys.retryAfter(address);
      if (wait.isEmpty()) {
        Optional<ShortcutKeys.Holder> holder = keys.holder(key);
        if (holder.isEmpty()) {
          wrongKeys.count(address);
        } else {
          wait = calls.count(holder.get().keyId());
          if (wait.isEmpty()) {
            keys.used(holder.get().keyId());
            BearerKeys.authenticate(holder.get().memberId().toString());
          }
        }
      }
      if (wait.isPresent()) {
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds(wait.get())));
        errors.write(response, HttpStatus.TOO_MANY_REQUESTS, ShortcutMessages.RATE_LIMITED);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  /** Whole seconds, rounded up, so that a call made then is allowed. */
  private static long seconds(Duration wait) {
    return wait.plusSeconds(1).minusNanos(1).toSeconds();
  }
}
