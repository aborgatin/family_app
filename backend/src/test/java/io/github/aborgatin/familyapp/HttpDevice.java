package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.jdbc.JdbcConnectionDetails;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * A browser on one device talking to a really running app over HTTP: keeps its cookies across app
 * restarts and sends the CSRF header on writes. (The JDK's cookie store won't send {@code Secure}
 * cookies over plain HTTP.) For tests that restart the app against the same database.
 */
public final class HttpDevice {

  private final HttpClient http = HttpClient.newHttpClient();
  private final Map<String, String> cookies = new LinkedHashMap<>();
  private String base = "";

  /**
   * Starts the whole app on a random port against {@code postgres}, with these test configurations
   * too (such as {@code FakePushGateway.Config}, {@code TestClock.Config}).
   */
  public static ConfigurableApplicationContext startApp(
      JdbcConnectionDetails postgres, Class<?>... testConfigurations) {
    return startApp(postgres, List.of(), testConfigurations);
  }

  /** The same with command-line {@code arguments}, which win over the tests' settings. */
  public static ConfigurableApplicationContext startApp(
      JdbcConnectionDetails postgres, List<String> arguments, Class<?>... testConfigurations) {
    return new SpringApplicationBuilder(FamilyAppApplication.class)
        .sources(testConfigurations)
        .properties(
            "server.port=0",
            "DATASOURCE_URL=" + postgres.getJdbcUrl(),
            "DATASOURCE_USERNAME=" + postgres.getUsername(),
            "DATASOURCE_PASSWORD=" + postgres.getPassword())
        .run(arguments.toArray(String[]::new));
  }

  public HttpDevice at(ConfigurableApplicationContext app) {
    base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port");
    return this;
  }

  /** Sets up the Installation of the app, with Anna its first Member, signed in here. */
  public void bootstrapAnna() throws IOException, InterruptedException {
    send("GET", "/api/auth/session", null);
    HttpResponse<String> response =
        send(
            "POST",
            "/api/auth/bootstrap",
            """
            {"email":"anna@example.com","password":"secret123","displayName":"Анна",
             "grammaticalGender":"FEMININE"}
            """);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }

  public HttpResponse<String> send(String method, String path, String json)
      throws IOException, InterruptedException {
    BodyPublisher body = json == null ? BodyPublishers.noBody() : BodyPublishers.ofString(json);
    return send(method, path, "application/json", body);
  }

  /** Pushes one sync operation, which the server must apply. */
  public void pushApplied(String operation) throws IOException, InterruptedException {
    assertThat(send("POST", "/api/sync/push", "{\"operations\":[" + operation + "]}").body())
        .contains("\"applied\"");
  }

  /** A request with a body of any type, such as {@code multipart/form-data} (a file upload). */
  public HttpResponse<String> send(
      String method, String path, String contentType, BodyPublisher body)
      throws IOException, InterruptedException {
    HttpResponse<String> response =
        http.send(request(method, path, contentType, body), BodyHandlers.ofString());
    for (String setCookie : response.headers().allValues("Set-Cookie")) {
      String pair = setCookie.split(";", 2)[0];
      int eq = pair.indexOf('=');
      cookies.put(pair.substring(0, eq), pair.substring(eq + 1));
    }
    return response;
  }

  /** A {@code multipart/form-data} upload: the text fields, then the {@code file}. */
  public HttpResponse<String> sendFile(String path, Map<String, String> fields, byte[] file)
      throws IOException, InterruptedException {
    String boundary = "----family-app-test-boundary";
    String part = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"";
    String before =
        fields.entrySet().stream()
                .map(field -> part + field.getKey() + "\"\r\n\r\n" + field.getValue() + "\r\n")
                .collect(Collectors.joining())
            + part
            + "file\"; filename=\"file\"\r\nContent-Type: application/octet-stream\r\n\r\n";
    // The file is sent from its own array, not copied into the body: a 20 MB file copied (and the
    // copy's buffer grown) takes heap the suite's other cached contexts need.
    return send(
        "POST",
        path,
        "multipart/form-data; boundary=" + boundary,
        BodyPublishers.concat(
            BodyPublishers.ofString(before),
            BodyPublishers.ofByteArray(file),
            BodyPublishers.ofString("\r\n--" + boundary + "--\r\n")));
  }

  /** A {@code GET} of a file, or of the {@code range} of it ({@code null}: all of it). */
  public HttpResponse<byte[]> getBytes(String path, String range)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(
            request("GET", path, "application/json", BodyPublishers.noBody()), (n, v) -> true);
    if (range != null) {
      request.header("Range", range);
    }
    return http.send(request.build(), BodyHandlers.ofByteArray());
  }

  /** The headers this device sends with a write, for a test that writes to the socket itself. */
  public Map<String, String> writeHeaders() {
    HttpRequest request = request("POST", "/", "text/plain", BodyPublishers.noBody());
    return Map.of(
        "Cookie", request.headers().firstValue("Cookie").orElse(""),
        "X-XSRF-TOKEN", request.headers().firstValue("X-XSRF-TOKEN").orElse(""));
  }

  /**
   * Opens a long-lived {@code GET} (such as an event stream) whose body is read line by line as it
   * arrives; the lines end when the server ends the response.
   */
  public HttpResponse<Stream<String>> openLines(String path)
      throws IOException, InterruptedException {
    return http.send(
        request("GET", path, "application/json", BodyPublishers.noBody()), BodyHandlers.ofLines());
  }

  private HttpRequest request(String method, String path, String contentType, BodyPublisher body) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(base + path))
            .method(method, body)
            .header("Content-Type", contentType);
    if (!cookies.isEmpty()) {
      request.header(
          "Cookie",
          cookies.entrySet().stream()
              .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
              .collect(Collectors.joining("; ")));
    }
    String xsrf = cookies.get("XSRF-TOKEN");
    if (xsrf != null && !method.equals("GET")) {
      request.header("X-XSRF-TOKEN", xsrf);
    }
    return request.build();
  }
}
