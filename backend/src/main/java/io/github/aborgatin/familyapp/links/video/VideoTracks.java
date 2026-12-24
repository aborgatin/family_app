package io.github.aborgatin.familyapp.links.video;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.lang.Nullable;

/**
 * Finds out what an MP4 or MOV file holds while its bytes go by, keeping none of them. Such a file
 * is a row of boxes, each a size, a four-letter type and its contents; a few hold boxes themselves.
 * The first box is {@code ftyp}; each track in {@code moov} (which an iPhone writes at the end of
 * the file) says what it is in {@code hdlr} and its codec in {@code stsd}.
 */
final class VideoTracks {

  /** The boxes whose contents are boxes on the way to a track's codec. */
  private static final Set<String> CONTAINERS = Set.of("moov", "trak", "mdia", "minf", "stbl");

  /** What an iPhone plays: H.264, and HEVC as Apple writes it ({@code hev1} it doesn't play). */
  private static final Set<String> PLAYED = Set.of("avc1", "hvc1");

  private static final int SHORT_HEADER = 8;
  private static final int LONG_HEADER = 16;

  /** {@code hdlr} up to its handler type; {@code stsd} up to its first entry's codec. */
  private static final int LOOKED_INTO = 16;

  /** The head of the current box: its header, then as much of its contents as is looked into. */
  private final byte[] head = new byte[LONG_HEADER + LOOKED_INTO];

  private int filled;
  private int wanted = SHORT_HEADER;

  /** What is left of a box nobody looks into. */
  private long skip;

  /** Where in {@link #head} the contents of the box looked into start; 0 while in its header. */
  private int contents;

  private long boxSize;
  private boolean first = true;
  private boolean broken;
  private boolean videoTrack;
  private boolean played;
  @Nullable private String contentType;

  /** The next bytes of the file. */
  void add(byte[] bytes, int offset, int length) {
    int at = offset;
    int end = offset + length;
    while (at < end && !broken) {
      if (skip > 0) {
        int skipped = (int) Math.min(skip, end - at);
        skip -= skipped;
        at += skipped;
        continue;
      }
      int taken = Math.min(wanted - filled, end - at);
      System.arraycopy(bytes, at, head, filled, taken);
      filled += taken;
      at += taken;
      if (filled == wanted) {
        if (contents == 0) {
          header();
        } else {
          lookInto();
        }
      }
    }
  }

  /** Whether these can't be the bytes of an MP4 or MOV file. */
  boolean broken() {
    return broken;
  }

  /**
   * The file's content type, once it has shown a video an iPhone plays; {@code null} until then.
   */
  @Nullable
  String contentType() {
    return played && !broken ? contentType : null;
  }

  private void header() {
    long size = number(0, 4);
    String type = text(4);
    int length = SHORT_HEADER;
    if (size == 1) { // The real size follows the type.
      if (filled < LONG_HEADER) {
        wanted = LONG_HEADER;
        return;
      }
      size = number(SHORT_HEADER, 8);
      length = LONG_HEADER;
    }
    if (first != type.equals("ftyp")) {
      broken = true;
      return;
    }
    first = false;
    boxSize = size == 0 ? Long.MAX_VALUE : size - length; // 0: to the end of the file.
    if (boxSize < 0) {
      broken = true;
    } else if (type.equals("trak")) {
      videoTrack = false;
      nextBox();
    } else if (CONTAINERS.contains(type)) {
      nextBox();
    } else if (type.equals("ftyp") || type.equals("hdlr") || type.equals("stsd")) {
      int looked = type.equals("ftyp") ? 4 : type.equals("hdlr") ? 12 : LOOKED_INTO;
      if (boxSize < looked) {
        skip = boxSize;
        nextBox();
      } else {
        contents = length;
        wanted = length + looked;
      }
    } else {
      skip = boxSize;
      nextBox();
    }
  }

  private void lookInto() {
    switch (text(4)) {
      case "ftyp" -> contentType = text(contents).equals("qt  ") ? "video/quicktime" : "video/mp4";
      case "hdlr" -> {
        // A QuickTime file has a second one, inside minf, about its data ("dhlr"), not the track.
        if (!text(contents + 4).equals("dhlr")) {
          videoTrack = text(contents + 8).equals("vide");
        }
      }
      default -> played |= videoTrack && PLAYED.contains(text(contents + 12));
    }
    skip = boxSize - (wanted - contents);
    nextBox();
  }

  private void nextBox() {
    filled = 0;
    contents = 0;
    wanted = SHORT_HEADER;
  }

  private long number(int at, int length) {
    long number = 0;
    for (int i = at; i < at + length; i++) {
      number = number << 8 | (head[i] & 0xff);
    }
    return number;
  }

  private String text(int at) {
    return new String(head, at, 4, StandardCharsets.ISO_8859_1);
  }
}
