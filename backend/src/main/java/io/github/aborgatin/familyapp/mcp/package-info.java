/**
 * The {@code mcp} module (spec #167, ADR-0012): Assistants. The app's own OAuth server that lets an
 * Assistant connect as a Member ({@code mcp.oauth}: Spring Authorization Server, open client
 * registration from a fixed list of redirect URIs, the protected resource's metadata, the {@code
 * /mcp} security chain), the stateless MCP server on {@code /mcp} with its tools ({@code
 * mcp.server}), the Assistant actions log ({@code mcp.actions}) and Assistant imports ({@code
 * mcp.imports}). It has no public API: nothing depends on it. Dependencies: {@code mcp → family}
 * ({@code Members}, {@code Children}, {@code PasswordResetCompleted}), {@code mcp → lists} ({@code
 * Lists}, {@code ItemNames}, {@code ShoppingLists}), {@code mcp → goals} ({@code GoalsSwitch}),
 * {@code mcp → ideas} ({@code Ideas}), {@code mcp → lessons} ({@code Courses}), {@code mcp → links}
 * ({@code Links}), {@code mcp → medical} ({@code MedicalCards}), {@code mcp → recipes} ({@code
 * Recipes}, {@code RecipeCovers}, {@code RecipeFields}), {@code mcp → sync} ({@code Writes}, {@code
 * SyncLock}).
 */
@ApplicationModule(displayName = "Assistants (MCP)")
package io.github.aborgatin.familyapp.mcp;

import org.springframework.modulith.ApplicationModule;
