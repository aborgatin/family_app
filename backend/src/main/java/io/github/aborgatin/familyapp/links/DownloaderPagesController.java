package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.links.HomePageReading.Next;
import io.github.aborgatin.familyapp.links.HomePageReading.Result;
import io.github.aborgatin.familyapp.links.HomePageReading.Step;
import io.github.aborgatin.familyapp.links.downloader.Downloader;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers.Answer;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers.Question;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The home downloader's page jobs (spec #305, ticket #317), beside its videos ({@link
 * DownloaderController}) and with the same key. They have a path of their own, so a program from
 * before them asks only for videos and is never given one. The server's downloader gets none: what
 * it could get, the app gets itself. backend.md "links" has the contract.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/downloader/pages")
class DownloaderPagesController {

  private static final Pattern STATUS = Pattern.compile("[1-5]\\d\\d");

  private final HomePageReading reading;

  DownloaderPagesController(HomePageReading reading) {
    this.reading = reading;
  }

  /**
   * A step: what to ask a site, and nothing of the Member, the Folder or the Link.
   *
   * @param address {@code null}: nothing to ask, only to answer, as the app isn't done yet
   */
  record PageStep(
      UUID id, int step, @Nullable String address, Map<String, String> headers, int maxBytes) {

    static PageStep of(Step step) {
      Question question = step.question();
      return question == null
          ? new PageStep(step.id(), step.number(), null, Map.of(), 0)
          : new PageStep(
              step.id(),
              step.number(),
              question.address().toString(),
              question.headers(),
              question.maxBytes());
    }
  }

  /** The next step, or how the job ended. */
  record Answered(@Nullable PageStep next, @Nullable Result result) {}

  /** The first step of the next job, or {@code 204}. */
  @PostMapping
  ResponseEntity<PageStep> take(@AuthenticationPrincipal Downloader downloader) {
    return Optional.of(downloader)
        .filter(Downloader.HOME::equals)
        .flatMap(home -> reading.take())
        .map(step -> ResponseEntity.ok(PageStep.of(step)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  /**
   * What the step's address answered: its status in {@code Site-Answer}, or why there is none
   * ({@code REFUSED}, {@code NO_CONNECTION}); where the redirects led; and the body of a 200 as the
   * request's own.
   */
  @PostMapping("/{jobId}/{step}")
  Answered answer(
      @AuthenticationPrincipal Downloader downloader,
      @PathVariable UUID jobId,
      @PathVariable int step,
      @RequestHeader("Site-Answer") String said,
      @RequestHeader(name = "Site-Address", required = false) @Nullable String address,
      @RequestHeader(name = "Site-Content-Type", required = false) @Nullable String contentType,
      HttpServletRequest request) {
    byte[] body;
    try { // One byte over tells that it is too large.
      body = request.getInputStream().readNBytes(BroughtAnswers.MAX_BYTES + 1);
    } catch (IOException e) { // It broke off: the job goes on.
      throw invalid();
    }
    Answer answer =
        switch (said) {
          case "REFUSED" -> new Answer.Refused();
          case "NO_CONNECTION" -> new Answer.NoConnection();
          default -> {
            if (!STATUS.matcher(said).matches()) {
              throw invalid();
            }
            yield new Answer.Said(Integer.parseInt(said), address, contentType, body);
          }
        };
    if (downloader != Downloader.HOME) {
      throw DownloaderController.gone();
    }
    Next next = reading.answered(jobId, step, answer).orElseThrow(DownloaderController::gone);
    return new Answered(next.step() == null ? null : PageStep.of(next.step()), next.result());
  }

  private static ApiException invalid() {
    return new ApiException(HttpStatus.BAD_REQUEST, "request.invalid");
  }
}
