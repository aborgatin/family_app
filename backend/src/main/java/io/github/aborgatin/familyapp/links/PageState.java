package io.github.aborgatin.familyapp.links;

/**
 * How getting a Link's Kept page goes, as the Members see it (ticket #308); {@code null} on the
 * Link when it was never asked for, also when it was saved before Kept pages and is tried without a
 * word (ticket #318), or is there, even in part with the rest still to be read. With a Kept page it
 * tells of getting that one again (ticket #315), which stays meanwhile and after a failure. The web
 * app shows nothing for a state it doesn't know.
 */
enum PageState {
  /** It is to be read, or read again after a failure. */
  SAVING,
  /** The server's tries failed; it waits for the home downloader ({@link HomePages}). */
  WAITING_FOR_HOME,
  /** Every try failed, or gave nothing that takes the place of the Kept page there is. */
  FAILED,
  /** The page was read and has nothing to keep: the app says nothing of it. */
  NOTHING
}
