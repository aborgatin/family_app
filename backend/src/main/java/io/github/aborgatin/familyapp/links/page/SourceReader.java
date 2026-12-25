package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.page.Sources.Reading.Found;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads the pages of one source, the only place that knows how they are made (spec #305): a bean,
 * which {@link Sources} finds. A site that changed is repaired in its reader alone.
 */
interface SourceReader {

  /** Whether the address is on one of these hosts, written in small letters. */
  static boolean isOn(Pattern hosts, URI address) {
    return hosts.matcher(address.getHost().toLowerCase(Locale.ROOT)).matches();
  }

  /** Whether the address is on the source's site, a post's or not. Asks nobody. */
  boolean isAtSource(URI address);

  /** Whether the address is one of the source's that may be a post's. Asks nobody. */
  boolean knows(URI address);

  /**
   * Whether the address is of a site whose pages name the videos' own files, so that the app gets
   * them itself and the Downloader is never asked (ticket #314). Asks nobody.
   */
  default boolean givesVideos(URI address) {
    return false;
  }

  /**
   * What the page at the address, one it {@link #knows}, says; empty when there is nothing to keep
   * there. {@link NotReadException} from the fetch goes through, and is thrown for a page that
   * answers but doesn't give the post ({@code REFUSED}); once there is something to keep, it ends
   * the reading instead, as {@link Found#stopped}. It needn't keep to the limits.
   */
  Optional<Found> read(URI address, PageFetch pages) throws NotReadException;
}
