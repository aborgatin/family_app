package io.github.aborgatin.familyapp.links.page;

import java.net.URI;

/**
 * The file of a video that a page names, for the app to get itself (ticket #314).
 *
 * @param id which of the source's videos it is: the same however often, and from whichever page, it
 *     is read, while {@code file} is good for some time only
 */
public record PageVideo(String id, URI file) {}
