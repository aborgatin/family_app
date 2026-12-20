package io.github.aborgatin.familyapp.mcp.oauth;

/**
 * An Assistant (GLOSSARY "Assistants"): the AI chat app an OAuth client belongs to, decided by the
 * client's redirect URIs ({@link RedirectTable}), never by what it calls itself alone. Its code
 * travels to the web app, which shows the Assistant's name.
 */
enum Assistant {
  CLAUDE("Claude"),
  CHATGPT("ChatGPT"),
  /** MCP Inspector, the protocol's debugging tool: registered only in the dev profile. */
  INSPECTOR("MCP Inspector");

  /** Its own name, the same in every language: what an Operation's {@code via} carries. */
  private final String displayName;

  Assistant(String displayName) {
    this.displayName = displayName;
  }

  String displayName() {
    return displayName;
  }
}
