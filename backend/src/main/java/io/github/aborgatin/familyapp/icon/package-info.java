/**
 * The {@code icon} module: the fixed set of pictures and colours an icon is chosen from ({@link
 * io.github.aborgatin.familyapp.icon.IconSet}), shared by Lists and Folders. A module of its own,
 * depending on {@code error} only, so that neither feature owns the other's icons.
 */
@ApplicationModule(displayName = "Icons")
package io.github.aborgatin.familyapp.icon;

import org.springframework.modulith.ApplicationModule;
