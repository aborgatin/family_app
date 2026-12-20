/**
 * The {@code ideas} module (spec #189, ADR-0013): Ideas «Идеи», Members' suggestions for the app,
 * seen by every Member, and the rules of who changes them. Dependencies: {@code ideas → sync},
 * {@code ideas → error}.
 */
@ApplicationModule(displayName = "Ideas")
package io.github.aborgatin.familyapp.ideas;

import org.springframework.modulith.ApplicationModule;
