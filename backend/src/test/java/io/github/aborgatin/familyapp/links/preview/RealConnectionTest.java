package io.github.aborgatin.familyapp.links.preview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The one part of a preview no other test runs, as {@link FakeInternet} stands in for it: {@link
 * RealInternet}'s own names, sockets and certificates (ticket #263). It reads a server of the
 * test's own, on this computer, which only {@link SafeFetch}'s constructor for this test allows: no
 * public seam leads to an address that isn't public.
 */
class RealConnectionTest {

  private static final Duration LIMIT = Duration.ofSeconds(5);

  private final AtomicInteger asked = new AtomicInteger();
  private HttpServer server;

  @BeforeEach
  void aServerOnThisComputer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    answers(server);
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private void answers(HttpServer any) {
    any.createContext(
        "/",
        exchange -> {
          asked.incrementAndGet();
          byte[] page = "Страница".getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, page.length);
          try (exchange) {
            exchange.getResponseBody().write(page);
          }
        });
    any.start();
  }

  private static SafeFetch allowingThisComputer() {
    return new SafeFetch(new RealInternet(), LIMIT, InetAddress::isLoopbackAddress);
  }

  private URI page() {
    return URI.create("http://localhost:" + server.getAddress().getPort() + "/page");
  }

  @Test
  void aPageIsReadOverARealConnection() throws IOException {
    SafeFetch.Fetched page = allowingThisComputer().get(page(), "text/html", 1024);

    assertThat(new String(page.body(), StandardCharsets.UTF_8)).isEqualTo("Страница");
    assertThat(page.whole()).isTrue();
  }

  /** As the app makes it. */
  @Test
  void thisComputerIsRefusedWithoutTheTestsAllowance() {
    SafeFetch fetch = new SafeFetch(new RealInternet(), LIMIT);

    assertThatThrownBy(() -> fetch.get(page(), "text/html", 1024))
        .isInstanceOf(SafeFetch.RefusedException.class);
    assertThat(asked).hasValue(0);
  }

  /** A proxy would look the name up itself, and connect to whatever it found. */
  @Test
  void noProxyOfTheSettingsIsAsked() throws IOException {
    List<URI> askedAbout = new CopyOnWriteArrayList<>();
    ProxySelector before = ProxySelector.getDefault();
    ProxySelector.setDefault(
        new ProxySelector() {
          @Override
          public List<Proxy> select(URI uri) {
            askedAbout.add(uri);
            return List.of(Proxy.NO_PROXY);
          }

          @Override
          public void connectFailed(URI uri, SocketAddress address, IOException failure) {}
        });
    try {
      allowingThisComputer().get(page(), "text/html", 1024);
    } finally {
      ProxySelector.setDefault(before);
    }

    assertThat(askedAbout).isEmpty();
  }

  @Test
  void aCertificateNobodyVouchesForIsRefused() throws Exception {
    FakeInternet certified = new FakeInternet();
    HttpsServer secure =
        HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    try {
      secure.setHttpsConfigurator(new HttpsConfigurator(certified.tls()));
      answers(secure);
      // Not by name: that has an IPv6 address too, where nobody listens, and the last error counts.
      URI address = URI.create("https://127.0.0.1:" + secure.getAddress().getPort() + "/page");

      assertThatThrownBy(() -> allowingThisComputer().get(address, "text/html", 1024))
          .isInstanceOf(SSLException.class);
    } finally {
      secure.stop(0);
      certified.destroy();
    }

    assertThat(asked).hasValue(0);
  }
}
