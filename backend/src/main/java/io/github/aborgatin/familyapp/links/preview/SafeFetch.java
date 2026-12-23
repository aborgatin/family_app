package io.github.aborgatin.familyapp.links.preview;

import java.io.IOException;
import java.io.InputStream;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.config.TlsConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.BasicHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.DefaultHttpClientConnectionOperator;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.io.Closer;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads what an address anybody could have sent answers (spec #235 "Preview"), without reaching
 * inside the server's own network and without taking more time or memory than allowed.
 *
 * <p>The client connects to exactly the addresses {@link #checked} gives it, so what was checked is
 * what is connected to: a name is never looked up a second time. A connection serves one request
 * and redirects are followed here, one by one, so each is checked anew. No proxy, cookies,
 * passwords, compression or retries.
 */
@Component
class SafeFetch {

  private static final int MAX_REDIRECTS = 5;
  private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);
  private static final String AGENT = "Mozilla/5.0 (compatible; FamilyAppLinkPreview/1.0)";

  private static final Pattern CHARSET =
      Pattern.compile("(?i);\\s*charset\\s*=\\s*\"?([^\\s;\"]+)");

  private final Internet internet;
  private final Duration timeLimit;

  /** Stops a request whose time is over, wherever it is: connecting, or between two bytes. */
  private final ScheduledExecutorService deadlines =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "link-preview-deadline");
            thread.setDaemon(true);
            return thread;
          });

  SafeFetch(Internet internet, @Value("${links.previews.time-limit:10s}") Duration timeLimit) {
    this.internet = internet;
    this.timeLimit = timeLimit;
  }

  /**
   * What an address answered with 200: {@code address}, where the redirects led; the {@code body},
   * only its start when not {@code whole}.
   */
  @SuppressWarnings("ArrayRecordComponent") // Handed over once, never compared.
  record Fetched(URI address, @Nullable String contentType, byte[] body, boolean whole) {}

  /** Not worth asking again: a refused address, or an answer that isn't one. */
  static final class RefusedException extends IOException {

    private static final long serialVersionUID = 1L;

    RefusedException(String message) {
      super(message);
    }
  }

  /** The name led to an address that isn't public. */
  private static final class NotPublicException extends UnknownHostException {

    private static final long serialVersionUID = 1L;

    NotPublicException(String host) {
      super(host + " is not a public address");
    }
  }

  /**
   * Reads at most {@code maxBytes} from the address, in at most the time limit, redirects included.
   * {@link RefusedException} when asking again would not help; any other {@link IOException} when
   * it might (no answer in time, a server's failure).
   */
  Fetched get(URI address, String accept, int maxBytes) throws IOException {
    long end = System.nanoTime() + timeLimit.toNanos();
    try (CloseableHttpClient client = client()) {
      URI next = address;
      for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
        HttpGet request = new HttpGet(next);
        request.setHeader("Accept", accept);
        request.setHeader("Accept-Language", "ru,en;q=0.7");
        ScheduledFuture<?> deadline =
            deadlines.schedule(request::cancel, end - System.nanoTime(), TimeUnit.NANOSECONDS);
        ClassicHttpResponse response = null;
        try {
          response = client.executeOpen(null, request, null);
          Optional<URI> redirect = redirect(next, response);
          if (redirect.isEmpty()) {
            return read(next, response.getEntity(), maxBytes);
          }
          next = redirect.get();
        } catch (NotPublicException e) {
          throw new RefusedException(e.getMessage());
        } finally {
          deadline.cancel(false);
          // Whatever more there is of the answer, maybe endless, is dropped: closing it reads on.
          request.cancel();
          Closer.closeQuietly(response);
        }
      }
      throw new RefusedException("too many redirects");
    }
  }

  /** Where the answer leads, or empty for a 200; anything else is thrown. */
  private static Optional<URI> redirect(URI address, ClassicHttpResponse response)
      throws IOException {
    int status = response.getCode();
    if (status == 200) {
      return Optional.empty();
    }
    if (REDIRECTS.contains(status)) {
      Header location = response.getFirstHeader("Location");
      Optional<URI> next = WebAddress.of(address, location == null ? null : location.getValue());
      if (next.isPresent()) {
        return next;
      }
      throw new RefusedException("a redirect to nowhere that may be asked");
    }
    if (status == 408 || status == 429 || status >= 500) {
      throw new IOException("answered " + status);
    }
    throw new RefusedException("answered " + status);
  }

  private static Fetched read(URI address, @Nullable HttpEntity entity, int maxBytes)
      throws IOException {
    if (entity == null) {
      return new Fetched(address, null, new byte[0], true);
    }
    InputStream body = entity.getContent();
    byte[] bytes = body.readNBytes(maxBytes);
    boolean whole = bytes.length < maxBytes || body.read() < 0;
    return new Fetched(address, entity.getContentType(), bytes, whole);
  }

  private CloseableHttpClient client() {
    Timeout limit = Timeout.of(timeLimit);
    BasicHttpClientConnectionManager connections =
        new BasicHttpClientConnectionManager(
            new DefaultHttpClientConnectionOperator(
                proxy -> internet.socket(),
                null,
                checked(),
                RegistryBuilder.<TlsSocketStrategy>create()
                    .register("https", new DefaultClientTlsStrategy(internet.tls()))
                    .build()),
            null);
    connections.setConnectionConfig(
        ConnectionConfig.custom().setConnectTimeout(limit).setSocketTimeout(limit).build());
    connections.setTlsConfig(TlsConfig.custom().setHandshakeTimeout(limit).build());
    return HttpClients.custom()
        .setConnectionManager(connections)
        .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(limit).build())
        .setConnectionReuseStrategy((request, response, context) -> false)
        .setUserAgent(AGENT)
        .disableRedirectHandling()
        .disableAutomaticRetries()
        .disableContentCompression()
        .disableCookieManagement()
        .disableAuthCaching()
        .build();
  }

  /** Every address of the host, when all of them are public. */
  private DnsResolver checked() {
    return new DnsResolver() {
      @Override
      public InetAddress[] resolve(String host) throws UnknownHostException {
        // The client asks for «пример.рф», which DNS knows as xn--….
        InetAddress[] addresses = internet.resolve(IDN.toASCII(host, IDN.ALLOW_UNASSIGNED));
        for (InetAddress address : addresses) {
          if (!PublicAddresses.contain(address)) {
            throw new NotPublicException(host);
          }
        }
        return addresses;
      }

      @Override
      public String resolveCanonicalHostname(String host) {
        return host;
      }
    };
  }

  /** {@code text/html} of {@code Text/HTML; charset=utf-8}. */
  static Optional<String> mediaType(@Nullable String contentType) {
    return Optional.ofNullable(contentType)
        .map(type -> type.replaceFirst(";.*", "").strip().toLowerCase(Locale.ROOT));
  }

  /** The charset the header names, or {@code null} without one this server knows. */
  @Nullable
  static String charset(@Nullable String contentType) {
    Matcher charset = CHARSET.matcher(contentType == null ? "" : contentType);
    try {
      return charset.find() && Charset.isSupported(charset.group(1)) ? charset.group(1) : null;
    } catch (IllegalCharsetNameException e) {
      return null;
    }
  }
}
