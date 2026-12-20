package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.spec.McpSchema;

/** A tool result's JSON as MCP text content: the one serializer of results and errors. */
final class JsonText {

  private static final ObjectMapper json = new ObjectMapper();

  private JsonText() {}

  static McpSchema.TextContent of(Object value) {
    try {
      return new McpSchema.TextContent(json.writeValueAsString(value));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
