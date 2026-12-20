package io.github.aborgatin.familyapp.mcp.oauth;

/**
 * An Assistant (GLOSSARY "Assistants"): the AI chat app an OAuth client belongs to, decided by the
 * client's redirect URIs ({@link RedirectTable}), never by what it calls itself alone. Its code
 * travels to the web app, which shows the Assistant's name.
 */
enum Assistant {
  CLAUDE,
  CHATGPT,
  /** MCP Inspector, the protocol's debugging tool: registered only in the dev profile. */
  INSPECTOR
}
