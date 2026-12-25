package io.github.aborgatin.familyapp.links.preview;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * The sites a test makes up, in place of the real {@link Internet} (ticket #263): names with the
 * addresses they resolve to, and what each web address answers. Every connection, whatever address
 * it is made to, ends at this fake, which remembers the address: a refused one would show. {@code
 * https} is real TLS, with a certificate for {@link #SECURE_HOSTS} only.
 */
public final class FakeInternet implements Internet, DisposableBean {

  /** A public address every {@link #site} is at. */
  public static final String PUBLIC = "93.184.215.14";

  static final List<String> SECURE_HOSTS =
      List.of(
          "www.youtube.com",
          "i.ytimg.com",
          "www.threads.com",
          "www.instagram.com",
          "t.me",
          "secure.example");

  private final Map<String, Deque<InetAddress[]>> names = new ConcurrentHashMap<>();
  private final Map<String, HttpHandler> answers = new ConcurrentHashMap<>();
  private final Set<String> silentNames = ConcurrentHashMap.newKeySet();
  private final Set<String> silentAddresses = ConcurrentHashMap.newKeySet();
  private final List<String> connections = new CopyOnWriteArrayList<>();
  private final List<String> requests = new CopyOnWriteArrayList<>();
  private final ExecutorService threads =
      Executors.newCachedThreadPool(
          runnable -> {
            Thread thread = new Thread(runnable, "fake-internet");
            thread.setDaemon(true);
            return thread;
          });
  private final SSLContext tls = certified();
  private final HttpServer http;
  private final HttpsServer https;

  public FakeInternet() throws IOException {
    InetSocketAddress loopback = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
    http = HttpServer.create(loopback, 0);
    https = HttpsServer.create(loopback, 0);
    https.setHttpsConfigurator(new HttpsConfigurator(tls));
    for (HttpServer server : List.of(http, https)) {
      server.setExecutor(threads);
      server.createContext(
          "/", exchange -> answer(server.equals(https) ? "https" : "http", exchange));
      server.start();
    }
  }

  /** The name is a site at {@link #PUBLIC}. */
  public void site(String name) {
    resolves(name, PUBLIC);
  }

  /** The name resolves to all of these addresses. */
  public void resolves(String name, String... addresses) {
    names.put(name, inTurn(parsed(addresses)));
  }

  /** The name resolves to the first address when first asked, to the second one ever after. */
  public void resolvesInTurn(String name, String first, String then) {
    names.put(name, inTurn(parsed(first), parsed(then)));
  }

  /** Asking for the name's addresses is never answered. */
  public void neverResolves(String name) {
    silentNames.add(name);
  }

  /** The name resolves to all of these addresses, and none of them answers a connection. */
  public void neverConnects(String name, String... addresses) {
    resolves(name, addresses);
    silentAddresses.addAll(List.of(addresses));
  }

  /** The site of the address, at {@link #PUBLIC}, answers it with this page. */
  public void page(String address, String html) {
    answers(address, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
  }

  /** As {@link #page}, but counts {@code asked} down and answers once {@code answer} is. */
  public void heldPage(String address, String html, CountDownLatch asked, CountDownLatch answer) {
    page(address, html);
    held(address, asked, answer);
  }

  /** What answers the address counts {@code asked} down first, and waits for {@code answer}. */
  public void held(String address, CountDownLatch asked, CountDownLatch answer) {
    beforeAnswering(
        address,
        exchange -> {
          asked.countDown();
          try {
            assertThat(answer.await(10, TimeUnit.SECONDS)).isTrue();
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
  }

  /** The address counts {@code asked} down and is silent, for longer than any test waits. */
  public void neverAnswers(String address, CountDownLatch asked) {
    handles(
        address,
        exchange -> {
          asked.countDown();
          try {
            Thread.sleep(TimeUnit.MINUTES.toMillis(1));
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
  }

  /** Does this with every request for the address, then answers it as already said. */
  public void beforeAnswering(String address, Consumer<HttpExchange> first) {
    HttpHandler answer = answers.get(address);
    handles(
        address,
        exchange -> {
          first.accept(exchange);
          answer.handle(exchange);
        });
  }

  public void answers(String address, int status, String contentType, byte[] body) {
    handles(
        address,
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", contentType);
          exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
          exchange.getResponseBody().write(body);
        });
  }

  public void redirects(String address, String to) {
    handles(
        address,
        exchange -> {
          exchange.getResponseHeaders().add("Location", to);
          exchange.sendResponseHeaders(302, -1);
        });
  }

  /** Answers the address with {@code handler}; its site is at {@link #PUBLIC} unless said. */
  public void handles(String address, HttpHandler handler) {
    names.computeIfAbsent(
        address.replaceFirst("^https?://", "").replaceFirst("[/?:].*$", ""),
        name -> inTurn(parsed(PUBLIC)));
    answers.put(address, handler);
  }

  /** The addresses connected to, in order: {@code 93.184.215.14:80}. */
  public List<String> connections() {
    return List.copyOf(connections);
  }

  /** The web addresses asked for, in order. */
  public List<String> requests() {
    return List.copyOf(requests);
  }

  /** How many times this web address was asked for. */
  public long requests(String address) {
    return requests.stream().filter(address::equals).count();
  }

  public void reset() {
    names.clear();
    silentNames.clear();
    silentAddresses.clear();
    answers.clear();
    connections.clear();
    requests.clear();
  }

  @Override
  public InetAddress[] resolve(String host) throws UnknownHostException {
    if (silentNames.contains(host)) {
      silence();
    }
    Deque<InetAddress[]> known = names.get(host);
    if (known != null) {
      return known.size() > 1 ? known.pop() : known.peek();
    }
    // An address in any notation, which the JDK reads without asking anybody.
    if (host.matches("[0-9.]+|0x[0-9a-fA-F]+|\\[?[0-9a-fA-F:.]*:[0-9a-fA-F:.]*]?")) {
      return InetAddress.getAllByName(host);
    }
    throw new UnknownHostException(host);
  }

  @Override
  public Socket socket() {
    return new Socket() {
      @Override
      public void connect(SocketAddress endpoint, int timeout) throws IOException {
        InetSocketAddress to = (InetSocketAddress) endpoint;
        connections.add(to.getAddress().getHostAddress() + ":" + to.getPort());
        if (silentAddresses.contains(to.getAddress().getHostAddress())) {
          long end = System.nanoTime() + Duration.ofMillis(timeout).toNanos();
          while (System.nanoTime() < end) {
            if (isClosed()) {
              throw new SocketException("Socket closed");
            }
            LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
          }
          throw new SocketTimeoutException("Connect timed out");
        }
        super.connect((to.getPort() == 443 ? https : http).getAddress(), timeout);
      }
    };
  }

  /** As a name server that doesn't answer: nothing but its own patience ends the wait. */
  private static void silence() throws UnknownHostException {
    long end = System.nanoTime() + Duration.ofMinutes(1).toNanos();
    while (System.nanoTime() < end) {
      LockSupport.parkNanos(Duration.ofMillis(100).toNanos());
      Thread.interrupted(); // The JDK's lookup can't be interrupted either.
    }
    throw new UnknownHostException("no answer");
  }

  @Override
  public SSLContext tls() {
    return tls;
  }

  @Override
  public void destroy() {
    http.stop(0);
    https.stop(0);
    threads.shutdownNow();
  }

  private void answer(String scheme, HttpExchange exchange) throws IOException {
    try (exchange) {
      String host = exchange.getRequestHeaders().getFirst("Host");
      String address = scheme + "://" + host + exchange.getRequestURI();
      requests.add(address);
      HttpHandler handler = answers.get(address);
      if (handler == null) {
        exchange.sendResponseHeaders(404, -1);
      } else {
        handler.handle(exchange);
      }
    }
  }

  private static Deque<InetAddress[]> inTurn(InetAddress[]... answers) {
    return new ArrayDeque<>(Arrays.asList(answers));
  }

  private static InetAddress[] parsed(String... addresses) {
    return Arrays.stream(addresses)
        .map(
            address -> {
              try {
                return InetAddress.getByName(address);
              } catch (UnknownHostException e) {
                throw new IllegalArgumentException(e);
              }
            })
        .toArray(InetAddress[]::new);
  }

  /** A context with a certificate just made for {@link #SECURE_HOSTS}, which it also trusts. */
  private static SSLContext certified() {
    char[] password = "for-tests".toCharArray();
    try {
      Path folder = Files.createTempDirectory("fake-internet");
      Path file = folder.resolve("keys.p12");
      Process keytool =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                  "-genkeypair",
                  "-alias",
                  "fake",
                  "-keyalg",
                  "EC",
                  "-dname",
                  "CN=fake",
                  "-ext",
                  "san="
                      + SECURE_HOSTS.stream()
                          .map(host -> "dns:" + host)
                          .collect(Collectors.joining(",")),
                  "-storetype",
                  "PKCS12",
                  "-storepass",
                  new String(password),
                  "-keystore",
                  file.toString())
              .redirectErrorStream(true)
              .start();
      String said = new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (keytool.waitFor() != 0) {
        throw new IllegalStateException(said);
      }
      KeyStore keys = KeyStore.getInstance("PKCS12");
      try (InputStream in = Files.newInputStream(file)) {
        keys.load(in, password);
      }
      Files.delete(file);
      Files.delete(folder);
      KeyManagerFactory own = KeyManagerFactory.getInstance("PKIX");
      own.init(keys, password);
      TrustManagerFactory trusted = TrustManagerFactory.getInstance("PKIX");
      KeyStore certificates = KeyStore.getInstance("PKCS12");
      certificates.load(null, null);
      certificates.setCertificateEntry("fake", keys.getCertificate("fake"));
      trusted.init(certificates);
      SSLContext context = SSLContext.getInstance("TLS");
      context.init(own.getKeyManagers(), trusted.getTrustManagers(), null);
      return context;
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** Puts a {@code FakeInternet} in the context, in place of the real one. */
  @TestConfiguration(proxyBeanMethods = false)
  public static class Config {

    @Bean
    @Primary
    FakeInternet fakeInternet() throws IOException {
      return new FakeInternet();
    }
  }
}
