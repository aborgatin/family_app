/**
 * The {@code ideas} module (spec #189, ADR-0013): Ideas «Идеи», Members' suggestions for the app,
 * seen by every Member, and the rules of who changes them. Its public API is the events {@code
 * notifications} sends Idea Notifications for: {@link IdeaProposed}, {@link IdeaCommented}, {@link
 * IdeaStatusChanged}, and {@link TextLimit#fits}, the length of a text as the Member sees it, which
 * it cuts a comment's push by; and {@link Ideas} with {@link IdeaStatus}, every Idea and its
 * Discussion, which {@code mcp}'s Ideas tools read (ticket #197). Dependencies: {@code ideas →
 * sync}, {@code ideas → error}.
 */
@ApplicationModule(displayName = "Ideas")
package io.github.aborgatin.familyapp.ideas;

import org.springframework.modulith.ApplicationModule;
