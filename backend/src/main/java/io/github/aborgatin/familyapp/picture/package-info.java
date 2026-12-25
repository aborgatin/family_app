/**
 * The {@code picture} module: making the small picture that is stored out of a file a Member
 * uploads (a Recipe's cover) or a web page names (a Link's picture, a post's). Its public API is
 * {@link SmallPictures}, a maker with limits of its own, and {@link UnusablePictureException}. It
 * knows neither Recipes nor Links and stores nothing. Dependencies: none.
 */
@ApplicationModule(displayName = "Picture")
package io.github.aborgatin.familyapp.picture;

import org.springframework.modulith.ApplicationModule;
