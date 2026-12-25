package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageFetch.Reason;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/** The sources whose posts the app keeps: every {@link SourceReader}. */
@Component
public class Sources {

  /** What came of reading an address. */
  public sealed interface Reading {

    /**
     * What to keep, within the limits.
     *
     * @param stopped why the pages with the rest of it weren't read; {@code null} when none failed
     */
    record Found(KeptContent content, @Nullable Reason stopped) implements Reading {

      /** Whether asking again may give the rest. */
      public boolean mayGoOn() {
        return stopped == Reason.NOT_NOW || stopped == Reason.REFUSED;
      }
    }

    /** The page is there and has nothing to keep; asking again would change nothing. */
    record Nothing() implements Reading {}

    /** The source doesn't give the post to this server. */
    record Refused() implements Reading {}

    /** No answer, or a failure of the source's own. */
    record NotNow() implements Reading {}
  }

  private final List<SourceReader> readers;
  private final PageFetch pages;

  Sources(List<SourceReader> readers, PageFetch pages) {
    this.readers = readers;
    this.pages = pages;
  }

  /** Whether the address is one of a source's posts, as far as it says itself. */
  public boolean know(@Nullable String address) {
    return PageFetch.address(address).flatMap(this::readerOf).isPresent();
  }

  /** Whether the app gets the videos of the address's site itself, not the Downloader. */
  public boolean giveVideos(@Nullable String address) {
    return PageFetch.address(address)
        .filter(page -> readers.stream().anyMatch(reader -> reader.givesVideos(page)))
        .isPresent();
  }

  /** Reads the post at the address: seconds, or a few pages' worth of them. */
  public Reading read(String address) {
    return read(address, pages);
  }

  /** {@link #read(String)}, the pages got this way. */
  public Reading read(String address, PageFetch pages) {
    Optional<URI> page = PageFetch.address(address);
    Optional<SourceReader> reader = page.flatMap(this::readerOf);
    if (reader.isEmpty()) {
      return new Reading.Nothing();
    }
    try {
      return reader
          .get()
          .read(page.get(), pages)
          .<Reading>map(found -> new Reading.Found(found.content().fitted(), found.stopped()))
          .orElseGet(Reading.Nothing::new);
    } catch (NotReadException e) {
      return e.reason() == Reason.NOT_NOW ? new Reading.NotNow() : new Reading.Refused();
    }
  }

  private Optional<SourceReader> readerOf(URI address) {
    return readers.stream().filter(reader -> reader.knows(address)).findFirst();
  }
}
