package io.github.aborgatin.familyapp.links.page;

/**
 * One part of a Kept page, as it is stored and synced: plain text with its line breaks, never
 * markup, and empty for a post that says nothing.
 */
public record KeptPart(Kind kind, String text) {

  /** What a part is; the web app shows none it doesn't know. */
  public enum Kind {
    /** A post, of a thread or alone. */
    POST
  }

  public static KeptPart post(String text) {
    return new KeptPart(Kind.POST, text);
  }

  KeptPart with(String text) {
    return new KeptPart(kind, text);
  }
}
