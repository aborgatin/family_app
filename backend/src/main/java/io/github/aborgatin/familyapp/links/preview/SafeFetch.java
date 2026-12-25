package io.github.aborgatin.familyapp.links.preview;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.IDN;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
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
import org.apache.hc.client5.http.impl.io.ManagedHttpClientConnectionFactory;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.MessageConstraintException;
import org.apache.hc.core5.http.config.Http1Config;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.io.Closer;
import org.apache.hc.core5.util.Timeout;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Autowired;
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
 * passwords, compression or retries. No message made here names the address, which may hold a
 * secret.
 */
@Component
class SafeFetch {

  private static final int MAX_REDIRECTS = 5;
  private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);

  /** The name the app goes by where only its own will do. */
  static final String APP = "FamilyAppLinkPreview/1.0";

  private static final String AGENT = "Mozilla/5.0 (compatible; " + APP + ")";

  private static final Pattern CHARSET =
      Pattern.compile("(?i);\\s*charset\\s*=\\s*\"?([^\\s;\"]+)");

  /** Far above what a real site sends. Without them the headers alone could fill the memory. */
  private static final Http1Config HEADER_LIMITS =
      Http1Config.custom().setMaxLineLength(16 * 1024).setMaxHeaderCount(200).build();

  private final Internet internet;
  private final Duration timeLimit;
  private final Predicate<InetAddress> allowed;

  /** Ends each {@link Attempt} whose time is over. */
  private final ScheduledExecutorService deadlines =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "link-preview-deadline");
            thread.setDaemon(true);
            return thread;
          });

  /**
   * Looks names up. The JDK's lookup can't be stopped, so one that a name server keeps waiting is
   * left behind here until the system gives it up; a few of those, and the next names wait too.
   */
  private final ExecutorService lookups =
      new ThreadPoolExecutor(
          0,
          8,
          1,
          TimeUnit.MINUTES,
          new SynchronousQueue<>(),
          runnable -> {
            Thread thread = new Thread(runnable, "link-preview-lookup");
            thread.setDaemon(true);
            return thread;
          });

  @Autowired
  SafeFetch(Internet internet, @Value("${links.previews.time-limit:10s}") Duration timeLimit) {
    this(internet, timeLimit, PublicAddresses::contain);
  }

  /**
   * For the test of {@link RealInternet} only, which has no public address to connect to: no
   * setting leads here, so the app can't be made to allow another address.
   */
  SafeFetch(Internet internet, Duration timeLimit, Predicate<InetAddress> allowed) {
    this.internet = internet;
    this.timeLimit = timeLimit;
    this.allowed = allowed;
  }

  /**
   * What an address answered with 200: {@code address}, where the redirects led; the {@code body},
   * only its start when not {@code whole}.
   */
  @SuppressWarnings("ArrayRecordComponent") // Handed over once, never compared.
  record Fetched(URI address, @Nullable String contentType, byte[] body, boolean whole) {

    /** The body as a page; without a charset in the header jsoup finds the page's own. */
    Document html() {
      try {
        return Jsoup.parse(
            new ByteArrayInputStream(body), charset(contentType), address.toString());
      } catch (IOException e) { // From memory.
        throw new UncheckedIOException(e);
      }
    }
  }

  /**
   * Asks an address: this server does, or the computer at home in its place ({@link
   * BroughtAnswers}).
   */
  @FunctionalInterface
  interface Fetcher {
    /** As {@link SafeFetch#get(URI, String, int, String)}. */
    Fetched get(URI address, String accept, int maxBytes, String agent) throws IOException;
  }

  /** Not worth asking again: a refused address, or an answer that isn't one. */
  static class RefusedException extends IOException {

    private static final long serialVersionUID = 1L;

    RefusedException(String message) {
      super(message);
    }
  }

  /** The site says that there is nothing at the address. */
  static final class GoneException extends RefusedException {

    private static final long serialVersionUID = 1L;

    private GoneException(int status) {
      super("answered " + status);
    }
  }

  /** The name led to an address that isn't public. */
  private static final class NotPublicException extends UnknownHostException {

    private static final long serialVersionUID = 1L;

    NotPublicException() {
      super("not a public address");
    }
  }

  /**
   * One {@link #get}, and its time: once that is over, the wait for a name ends, the socket is
   * closed wherever it is (connecting, or between two bytes), and no other is opened.
   */
  private final class Attempt implements AutoCloseable {

    private final long end = System.nanoTime() + timeLimit.toNanos();
    private final ScheduledFuture<?> deadline =
        deadlines.schedule(this::stop, timeLimit.toNanos(), TimeUnit.NANOSECONDS);
    private boolean over;
    @Nullable private Socket socket;

    /**
     * The next socket to connect; the one before is done with. The clock is asked too: a connection
     * given up at the end of the time may be so just before {@link #stop} has run.
     */
    synchronized Socket socket() throws IOException {
      if (over || System.nanoTime() - end >= 0) {
        throw new SocketTimeoutException("no answer in time");
      }
      socket = internet.socket();
      return socket;
    }

    private synchronized void stop() {
      over = true;
      Closer.closeQuietly(socket);
    }

    /** Every address of the host, when all of them are allowed. */
    InetAddress[] addresses(String host) throws UnknownHostException {
      InetAddress[] addresses = lookedUp(host);
      for (InetAddress address : addresses) {
        if (!allowed.test(address)) {
          throw new NotPublicException();
        }
      }
      return addresses;
    }

    private InetAddress[] lookedUp(String host) throws UnknownHostException {
      try {
        // The client asks for «пример.рф», which DNS knows as xn--….
        return lookups
            .submit(() -> internet.resolve(IDN.toASCII(host, IDN.ALLOW_UNASSIGNED)))
            .get(end - System.nanoTime(), TimeUnit.NANOSECONDS);
      } catch (ExecutionException e) { // No such name, or one that can't be.
        throw new UnknownHostException("no address");
      } catch (TimeoutException | RejectedExecutionException e) {
        throw new UnknownHostException("no address in time");
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new UnknownHostException("stopped");
      }
    }

    /** Its time ends no more. */
    @Override
    public void close() {
      deadline.cancel(false);
    }
  }

  /**
   * Reads at most {@code maxBytes} from the address, in at most the time limit, redirects included.
   * {@link RefusedException} when asking again would not help; any other {@link IOException} when
   * it might (no answer in time, a server's failure).
   */
  Fetched get(URI address, String accept, int maxBytes) throws IOException {
    return get(address, accept, maxBytes, AGENT);
  }

  /** {@link #get(URI, String, int)}, the app naming itself {@code agent}. */
  Fetched get(URI address, String accept, int maxBytes, String agent) throws IOException {
    return answered(address, accept, agent, (attempt, at, entity) -> read(at, entity, maxBytes));
  }

  /**
   * Has {@code use} read what the address answers while it arrives, however much and however long
   * it is; else as {@link #get}. The time limit is for the answer to begin, and then for each wait
   * for more of it. What {@code use} throws goes through.
   */
  void stream(URI address, String accept, String agent, VideoFetch.Use use) throws IOException {
    answered(
        address,
        accept,
        agent,
        (attempt, at, entity) -> {
          attempt.close();
          if (entity == null) {
            throw new RefusedException("answered nothing");
          }
          use.of(entity.getContent(), entity.getContentLength());
          return at;
        });
  }

  /** What is made of a 200; {@code at}: where the redirects led. */
  @FunctionalInterface
  private interface Answered<T> {
    T of(Attempt attempt, URI at, @Nullable HttpEntity entity) throws IOException;
  }

  private <T> T answered(URI address, String accept, String agent, Answered<T> use)
      throws IOException {
    try (Attempt attempt = new Attempt();
        CloseableHttpClient client = client(attempt)) {
      URI next = address;
      for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
        HttpGet request = new HttpGet(next);
        headers(accept, agent).forEach(request::setHeader);
        ClassicHttpResponse response = null;
        try {
          response = client.executeOpen(null, request, null);
          Optional<URI> redirect = redirect(next, response);
          if (redirect.isEmpty()) {
            return use.of(attempt, next, response.getEntity());
          }
          next = redirect.get();
        } catch (NotPublicException e) {
          throw new RefusedException("not a public address");
        } catch (MessageConstraintException e) {
          throw new RefusedException("too many headers, or too long");
        } finally {
          // Whatever more there is of the answer, maybe endless, is dropped: closing it reads on.
          request.cancel();
          Closer.closeQuietly(response);
        }
      }
      throw new RefusedException("too many redirects");
    }
  }

  /** All that a site is told of who asks and for what. */
  static Map<String, String> headers(String accept, String agent) {
    return Map.of("User-Agent", agent, "Accept", accept, "Accept-Language", "ru,en;q=0.7");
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
    throw failure(status);
  }

  /** What an answer with this status, neither a 200 nor a redirect, is. */
  static IOException failure(int status) {
    if (status == 408 || status == 429 || status >= 500) {
      return new IOException("answered " + status);
    }
    if (status == 404 || status == 410) {
      return new GoneException(status);
    }
    return new RefusedException("answered " + status);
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

  private CloseableHttpClient client(Attempt attempt) {
    Timeout limit = Timeout.of(timeLimit);
    BasicHttpClientConnectionManager connections =
        new BasicHttpClientConnectionManager(
            new DefaultHttpClientConnectionOperator(
                proxy -> attempt.socket(),
                null,
                checked(attempt),
                RegistryBuilder.<TlsSocketStrategy>create()
                    .register("https", new DefaultClientTlsStrategy(internet.tls()))
                    .build()),
            ManagedHttpClientConnectionFactory.builder().http1Config(HEADER_LIMITS).build());
    connections.setConnectionConfig(
        ConnectionConfig.custom().setConnectTimeout(limit).setSocketTimeout(limit).build());
    connections.setTlsConfig(TlsConfig.custom().setHandshakeTimeout(limit).build());
    return HttpClients.custom()
        .setConnectionManager(connections)
        .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(limit).build())
        .setConnectionReuseStrategy((request, response, context) -> false)
        .disableRedirectHandling()
        .disableAutomaticRetries()
        .disableContentCompression()
        .disableCookieManagement()
        .disableAuthCaching()
        .build();
  }

  private static DnsResolver checked(Attempt attempt) {
    return new DnsResolver() {
      @Override
      public InetAddress[] resolve(String host) throws UnknownHostException {
        return attempt.addresses(host);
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
