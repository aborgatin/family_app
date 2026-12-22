/**
 * The {@code home} module (ticket #234): what each Member's Home shows. It holds their Module
 * choices ({@code module_choice}); the Modules themselves are the web app's. It has no public API:
 * nothing else reads a choice, as hiding a Module changes only the Member's own Home. Dependencies:
 * {@code home → sync}, {@code home → error}.
 */
@ApplicationModule(displayName = "Home")
package io.github.aborgatin.familyapp.home;

import org.springframework.modulith.ApplicationModule;
