package io.github.aborgatin.familyapp.links.preview;

import java.net.IDN;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.lang.Nullable;

/**
 * A web address as people and pages write it, made one that may be asked: http or https, on their
 * own port, without a name and password in it.
 */
final class WebAddress {

  /** The longest address asked, as it is written: a Link's own is no longer. */
  private static final int MAX_LENGTH = 4000;

  private static final Pattern PARTS =
      Pattern.compile("(?i)(https?)://([^/?#]*)([^?#]*)(\\?[^#]*)?(?:#.*)?", Pattern.DOTALL);

  /** A name or an address in any notation, then maybe a port; so no {@code user@}. */
  private static final Pattern AUTHORITY =
      Pattern.compile("([a-z0-9._-]+|\\[[0-9a-f:.]+])(?::(\\d*))?");

  private static final Pattern ABSOLUTE = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]*:.*");

  private WebAddress() {}

  /** Empty for an address that is not to be asked. */
  static Optional<URI> of(String written) {
    if (written.length() > MAX_LENGTH) {
      return Optional.empty();
    }
    Matcher parts = PARTS.matcher(written.strip());
    if (!parts.matches()) {
      return Optional.empty();
    }
    String scheme = parts.group(1).toLowerCase(Locale.ROOT);
    Matcher authority = AUTHORITY.matcher(ascii(parts.group(2)));
    if (!authority.matches()) {
      return Optional.empty();
    }
    String port = authority.group(2);
    String own = scheme.equals("https") ? "443" : "80";
    if (port != null && !port.isEmpty() && !port.equals(own)) {
      return Optional.empty();
    }
    String path = parts.group(3).isEmpty() ? "/" : parts.group(3);
    String query = parts.group(4) == null ? "" : parts.group(4);
    try {
      URI address =
          URI.create(scheme + "://" + authority.group(1) + encoded(path) + encoded(query));
      // No host: one that Java's rules for a name refuse.
      return Optional.of(address).filter(uri -> uri.getHost() != null);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  /**
   * What {@code reference}, a redirect or a picture's address, names on the page at {@code base}.
   */
  static Optional<URI> of(URI base, @Nullable String reference) {
    if (reference == null || reference.isBlank() || reference.length() > MAX_LENGTH) {
      return Optional.empty();
    }
    String written = reference.strip();
    if (ABSOLUTE.matcher(written).matches()) {
      return of(written);
    }
    if (written.startsWith("//")) {
      return of(base.getScheme() + ":" + written);
    }
    String site = base.getScheme() + "://" + base.getRawAuthority();
    if (written.startsWith("/")) {
      return of(site + written);
    }
    String path = base.getRawPath();
    if (written.startsWith("?") || written.startsWith("#")) {
      return of(site + path + written);
    }
    try {
      URI folder = URI.create(site + path.substring(0, path.lastIndexOf('/') + 1));
      return of(folder.resolve(encoded(written)).toString());
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  /** «пример.рф» as DNS knows it; what can't be is left, for {@link #AUTHORITY} to refuse. */
  private static String ascii(String authority) {
    if (authority.startsWith("[")) {
      return authority.toLowerCase(Locale.ROOT);
    }
    try {
      return IDN.toASCII(authority, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
    } catch (IllegalArgumentException e) {
      return authority;
    }
  }

  /** Everything an address can't hold as it is, percent-encoded; what already is, left alone. */
  private static String encoded(String text) {
    StringBuilder encoded = new StringBuilder();
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    for (int i = 0; i < bytes.length; i++) {
      char c = (char) (bytes[i] & 0xFF);
      boolean kept =
          c == '%'
              ? i + 2 < bytes.length && isHex(bytes[i + 1]) && isHex(bytes[i + 2])
              : (c >= 'a' && c <= 'z')
                  || (c >= 'A' && c <= 'Z')
                  || (c >= '0' && c <= '9')
                  || "-._~!$&'()*+,;=:@/?".indexOf(c) >= 0;
      if (kept) {
        encoded.append(c);
      } else {
        encoded.append('%').append(String.format("%02X", (int) c));
      }
    }
    return encoded.toString();
  }

  private static boolean isHex(byte b) {
    return Character.digit((char) b, 16) >= 0;
  }
}
