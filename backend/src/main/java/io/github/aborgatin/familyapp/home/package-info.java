/**
 * The {@code home} module (ticket #234): what each Member's Home shows. It holds their Module
 * choices and Home block choices (ticket #237), both in {@code module_choice}; the Modules and the
 * blocks themselves are the web app's. Hiding a Module or a block changes only the Member's own
 * Home, except that a Member who hasn't turned a Trial Module on gets no Notifications about it
 * (ticket #264).
 *
 * <p>Public API: {@link ModuleChoices}, which says whether they did. Dependencies: {@code home →
 * sync}, {@code home → error}.
 */
@ApplicationModule(displayName = "Home")
package io.github.aborgatin.familyapp.home;

import org.springframework.modulith.ApplicationModule;
