package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.family.Members;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import reactor.core.publisher.Mono;

/**
 * The MCP transport with tools shown and called by the token's scopes (spec #167 "Transport"), and
 * tool calls limited per Member ({@link ToolCallLimits}, spec #167 "Limits"). Spring AI 1.1 and the
 * MCP Java SDK 0.18 list every registered tool to every caller and have no per-request filter (the
 * SDK's {@code ToolFilter} needs SDK 2.x, Spring AI 2, Spring Boot 4; ADR-0012). So the server's
 * request handler is wrapped where the server installs it on the transport: {@code tools/list} is
 * filtered by {@link ToolScopes}, and {@code tools/call} of a tool the token can't see answers an
 * error result instead of running it.
 */
final class ScopedTransport implements McpStatelessServerTransport {

  private final McpStatelessServerTransport delegate;
  private final ToolCallLimits limits;
  private final Members members;
  private final ToolScopes scopes;
  private final ToolErrors errors;

  ScopedTransport(
      McpStatelessServerTransport delegate,
      ToolCallLimits limits,
      Members members,
      ToolScopes scopes,
      ToolErrors errors) {
    this.delegate = delegate;
    this.limits = limits;
    this.members = members;
    this.scopes = scopes;
    this.errors = errors;
  }

  @Override
  public void setMcpHandler(McpStatelessServerHandler handler) {
    delegate.setMcpHandler(new ScopedHandler(handler, limits, members, scopes, errors));
  }

  @Override
  public Mono<Void> closeGracefully() {
    return delegate.closeGracefully();
  }

  @Override
  public List<String> protocolVersions() {
    return delegate.protocolVersions();
  }

  private record ScopedHandler(
      McpStatelessServerHandler handler,
      ToolCallLimits limits,
      Members members,
      ToolScopes scopes,
      ToolErrors errors)
      implements McpStatelessServerHandler {

    @Override
    public Mono<McpSchema.JSONRPCResponse> handleRequest(
        McpTransportContext context, McpSchema.JSONRPCRequest request) {
      if (McpSchema.METHOD_TOOLS_CALL.equals(request.method())) {
        Optional<String> missing = scopes.missingFor(toolName(request.params()));
        if (missing.isPresent()) {
          return refused(
              request, ToolErrors.MEDICAL_SCOPE_REQUIRED, Map.of("scope", missing.get()));
        }
        Optional<Duration> wait = limits.call(members.current().id());
        if (wait.isPresent()) {
          return refused(
              request, ToolErrors.RATE_LIMITED, Map.of("retryAfterSeconds", seconds(wait.get())));
        }
      }
      Mono<McpSchema.JSONRPCResponse> response = handler.handleRequest(context, request);
      if (!McpSchema.METHOD_TOOLS_LIST.equals(request.method())) {
        return response;
      }
      return response.map(
          answer ->
              answer.result() instanceof McpSchema.ListToolsResult tools
                  ? new McpSchema.JSONRPCResponse(
                      answer.jsonrpc(),
                      answer.id(),
                      new McpSchema.ListToolsResult(
                          tools.tools().stream()
                              .filter(tool -> scopes.visible(tool.name()))
                              .toList(),
                          tools.nextCursor(),
                          tools.meta()),
                      answer.error())
                  : answer);
    }

    @Override
    public Mono<Void> handleNotification(
        McpTransportContext context, McpSchema.JSONRPCNotification notification) {
      return handler.handleNotification(context, notification);
    }

    /**
     * A tool call answered with a tool error result instead of running: a JSON-RPC result over HTTP
     * 200, as MCP clients show a tool's errors to the model, not an HTTP error status.
     */
    private Mono<McpSchema.JSONRPCResponse> refused(
        McpSchema.JSONRPCRequest request, String code, Map<String, ?> params) {
      return Mono.just(
          new McpSchema.JSONRPCResponse(
              McpSchema.JSONRPC_VERSION, request.id(), errors.result(code, params), null));
    }

    /** Whole seconds, rounded up, at least 1. */
    private static long seconds(Duration wait) {
      return Math.max(1, wait.plusNanos(999_999_999).toSeconds());
    }

    private static String toolName(Object params) {
      return params instanceof Map<?, ?> map && map.get("name") instanceof String name ? name : "";
    }
  }
}
