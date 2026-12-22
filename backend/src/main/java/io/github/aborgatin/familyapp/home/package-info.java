/**
 * The {@code home} module (ticket #234): what each Member's Home shows. It holds their Module
 * choices and Home block choices (ticket #237), both in {@code module_choice}; the Modules and the
 * blocks themselves are the web app's. It has no public API: nothing else reads a choice, as hiding
 * a Module or a block changes only the Member's own Home. Dependencies: {@code home → sync}, {@code
 * home → error}.
 */
@ApplicationModule(displayName = "Home")
package io.github.aborgatin.familyapp.home;

import org.springframework.modulith.ApplicationModule;
