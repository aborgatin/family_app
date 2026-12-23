package io.github.aborgatin.familyapp.picture;

/** A file {@link SmallPictures} makes no picture of. */
public final class UnusablePictureException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why there is no picture. */
  public enum Reason {
    /** Not a JPEG or a PNG, or a broken one. */
    UNSUPPORTED,
    /** More pixels than the maker takes. */
    TOO_LARGE
  }

  private final Reason reason;

  UnusablePictureException(Reason reason) {
    super(reason.name());
    this.reason = reason;
  }

  public Reason reason() {
    return reason;
  }
}
