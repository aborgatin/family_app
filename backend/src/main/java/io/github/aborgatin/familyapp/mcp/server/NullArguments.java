package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.aborgatin.familyapp.mcp.oauth.AssistantsIssuer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps the names of a tool call's arguments sent as JSON {@code null}. The MCP SDK drops them when
 * it reads the call (it converts the JSON-RPC message with Jackson's non-absent inclusion), but a
 * write tool needs them: {@code null} clears a field (spec #167 "Tools"). So this filter reads a
 * {@code POST /mcp} body first, notes those names in a request attribute, and hands the same bytes
 * on; the tool's handler, on the same request thread, reads them back with {@link #current()}.
 */
@ConditionalOnWebApplication
@Component
class NullArguments extends OncePerRequestFilter {

  private static final String ATTRIBUTE = NullArguments.class.getName();

  private final ObjectMapper json;

  NullArguments(ObjectMapper json) {
    this.json = json;
  }

  /** The names of the current tool call's arguments that are {@code null}; empty outside one. */
  static Set<String> current() {
    RequestAttributes request = RequestContextHolder.getRequestAttributes();
    Object names =
        request == null ? null : request.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
    @SuppressWarnings("unchecked") // only this filter sets the attribute, always to a Set<String>
    Set<String> found = names instanceof Set<?> ? (Set<String>) names : Set.of();
    return found;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !"POST".equals(request.getMethod())
        || !AssistantsIssuer.MCP_PATH.equals(request.getServletPath());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    byte[] body = request.getInputStream().readAllBytes();
    request.setAttribute(ATTRIBUTE, nullArguments(body));
    chain.doFilter(new Replayed(request, body), response);
  }

  private Set<String> nullArguments(byte[] body) {
    Set<String> names = new HashSet<>();
    try {
      JsonNode message = json.readTree(body);
      JsonNode arguments = message == null ? null : message.path("params").path("arguments");
      if (arguments != null
          && "tools/call".equals(message.path("method").asText())
          && arguments.isObject()) {
        arguments
            .properties()
            .forEach(
                argument -> {
                  if (argument.getValue().isNull()) {
                    names.add(argument.getKey());
                  }
                });
      }
    } catch (IOException notJson) {
      // The transport answers a malformed message itself.
    }
    return Set.copyOf(names);
  }

  /** The request with its body read again from the bytes already read. */
  private static final class Replayed extends HttpServletRequestWrapper {

    private final byte[] body;

    Replayed(HttpServletRequest request, byte[] body) {
      super(request);
      this.body = body;
    }

    @Override
    public ServletInputStream getInputStream() {
      ByteArrayInputStream bytes = new ByteArrayInputStream(body);
      return new ServletInputStream() {
        @Override
        public int read() {
          return bytes.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
          return bytes.read(buffer, offset, length);
        }

        @Override
        public boolean isFinished() {
          return bytes.available() == 0;
        }

        @Override
        public boolean isReady() {
          return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
          throw new UnsupportedOperationException();
        }
      };
    }

    @Override
    public BufferedReader getReader() {
      return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
    }
  }
}
