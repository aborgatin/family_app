package io.github.aborgatin.familyapp.mcp.server;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import reactor.core.publisher.Mono;

/**
 * The MCP transport with tools shown and called by the token's scopes (spec #167 "Transport").
 * Spring AI 1.1 and the MCP Java SDK 0.18 list every registered tool to every caller and have no
 * per-request filter (the SDK's {@code ToolFilter} needs SDK 2.x, Spring AI 2, Spring Boot 4;
 * ADR-0012). So the server's request handler is wrapped where the server installs it on the
 * transport: {@code tools/list} is filtered by {@link ToolScopes}, and {@code tools/call} of a tool
 * the token can't see answers an error result instead of running it.
 */
final class ScopedTransport implements McpStatelessServerTransport {

  private final McpStatelessServerTransport delegate;

  ScopedTransport(McpStatelessServerTransport delegate) {
    this.delegate = delegate;
  }

  @Override
  public void setMcpHandler(McpStatelessServerHandler handler) {
    delegate.setMcpHandler(new ScopedHandler(handler));
  }

  @Override
  public Mono<Void> closeGracefully() {
    return delegate.closeGracefully();
  }

  @Override
  public List<String> protocolVersions() {
    return delegate.protocolVersions();
  }

  private record ScopedHandler(McpStatelessServerHandler handler)
      implements McpStatelessServerHandler {

    @Override
    public Mono<McpSchema.JSONRPCResponse> handleRequest(
        McpTransportContext context, McpSchema.JSONRPCRequest request) {
      if (McpSchema.METHOD_TOOLS_CALL.equals(request.method())) {
        Optional<String> missing = ToolScopes.missingFor(toolName(request.params()));
        if (missing.isPresent()) {
          return Mono.just(
              new McpSchema.JSONRPCResponse(
                  McpSchema.JSONRPC_VERSION,
                  request.id(),
                  ToolErrors.result(
                      ToolErrors.MEDICAL_SCOPE_REQUIRED, Map.of("scope", missing.get())),
                  null));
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
                              .filter(tool -> ToolScopes.visible(tool.name()))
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

    private static String toolName(Object params) {
      return params instanceof Map<?, ?> map && map.get("name") instanceof String name ? name : "";
    }
  }
}
