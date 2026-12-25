package io.github.aborgatin.familyapp.links.preview;

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import org.springframework.lang.Nullable;

/**
 * What the home downloader brought from other people's sites (spec #305, ticket #317), in the place
 * of {@link SafeFetch}: it is given an address and brings back what is there, and everything else
 * is decided here. The app never waits for it. Reading what isn't brought yet ends with {@link
 * NotBroughtException}, which names the question; once that is answered, the reading begins anew
 * and comes further.
 *
 * <p>What is brought is a stranger's, as what {@link SafeFetch} gets: it goes through the same
 * readers and limits. Not for several threads at once.
 */
public final class BroughtAnswers {

  /** The most bytes any question asks for. */
  public static final int MAX_BYTES = Math.max(PageFetch.MAX_BYTES, PagePreviews.MAX_PICTURE_BYTES);

  /** An address to ask at home, telling the site exactly this; at most so many bytes count. */
  public record Question(URI address, Map<String, String> headers, int maxBytes) {}

  /** What came of asking. */
  public sealed interface Answer {

    /**
     * The site answered.
     *
     * @param address where the redirects led, as the downloader says
     * @param body empty unless the status is 200
     */
    @SuppressWarnings("ArrayRecordComponent") // Handed over once, never compared.
    record Said(int status, @Nullable String address, @Nullable String contentType, byte[] body)
        implements Answer {}

    /** The address leads somewhere that may not be asked, or to more than may be taken. */
    record Refused() implements Answer {}

    /** There was no answer. */
    record NoConnection() implements Answer {}
  }

  /** The reading can't go on before this is asked at home. */
  public static final class NotBroughtException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient Question question;

    private NotBroughtException(Question question) {
      super("not brought yet");
      this.question = question;
    }

    public Question question() {
      return question;
    }
  }

  private final Map<URI, Answer> answers = new HashMap<>();

  public void add(Question question, Answer answer) {
    answers.put(question.address(), answer);
  }

  /** The pages brought, for the readers. */
  public PageFetch pages() {
    return new PageFetch(this::get);
  }

  SafeFetch.Fetched get(URI address, String accept, int maxBytes, String agent) throws IOException {
    Answer answer = answers.get(address);
    if (answer == null) {
      throw new NotBroughtException(
          new Question(address, SafeFetch.headers(accept, agent), maxBytes));
    }
    return switch (answer) {
      case Answer.Said said when said.status() != 200 -> throw SafeFetch.failure(said.status());
      case Answer.Said said ->
          new SafeFetch.Fetched(
              PageFetch.address(said.address())
                  .orElseThrow(
                      () -> new SafeFetch.RefusedException("led to nowhere that may be asked")),
              said.contentType(),
              said.body(),
              said.body().length <= maxBytes);
      case Answer.Refused refused -> throw new SafeFetch.RefusedException("refused at home");
      case Answer.NoConnection none -> throw new IOException("no answer at home");
    };
  }
}
