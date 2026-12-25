package io.github.aborgatin.familyapp.links.page;

import java.util.List;

/** One part of a page as its {@link SourceReader} read it: a {@link KeptPart} to be. */
public record PagePart(KeptPart.Kind kind, String text, List<PageMedia> media) {

  /** A post, with its pictures and videos in the source's order. */
  static PagePart post(String text, List<PageMedia> media) {
    return new PagePart(KeptPart.Kind.POST, text, List.copyOf(media));
  }

  static PagePart heading(String text) {
    return new PagePart(KeptPart.Kind.HEADING, text, List.of());
  }

  static PagePart paragraph(String text) {
    return new PagePart(KeptPart.Kind.PARAGRAPH, text, List.of());
  }

  static PagePart picture(PageMedia picture, String caption) {
    return new PagePart(KeptPart.Kind.PICTURE, caption, List.of(picture));
  }
}
