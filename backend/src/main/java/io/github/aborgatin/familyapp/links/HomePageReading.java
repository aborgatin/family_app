package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.HomePages.Taken;
import io.github.aborgatin.familyapp.links.PostPictures.Gathering;
import io.github.aborgatin.familyapp.links.page.Sources;
import io.github.aborgatin.familyapp.links.page.Sources.Reading;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers.Answer;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers.NotBroughtException;
import io.github.aborgatin.familyapp.links.preview.BroughtAnswers.Question;
import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PictureFetch;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads the pages the home downloader brings (spec #305, ticket #317), as {@link KeptPageReading}
 * reads those the server gets, by the same readers: they alone know what to ask next. So a job is
 * steps: an address to ask, what it answered, the next address, until the page is kept or can't be.
 * The pictures the server gets itself; one it is refused is asked at home too.
 *
 * <p>What was brought so far is in memory only, of one job at a time, as the program at home does
 * one after another: after a restart, or when another job is taken, the job lapses and begins anew.
 */
@Component
class HomePageReading {

  private static final Logger log = LoggerFactory.getLogger(HomePageReading.class);

  /**
   * How many pictures the server tries to get in one answer to the program, which waits meanwhile:
   * each may take {@code links.previews.time-limit}.
   */
  private static final int PICTURES_AN_ANSWER = 3;

  /** How a job ended. */
  enum Result {
    KEPT,
    /** The page is there, and has nothing to keep. */
    NOTHING,
    /** The site refuses it at home too, or gave no answer too often. */
    FAILED,
    /** The site gave no answer, at least for the rest: the job is given out again. */
    LATER
  }

  /** How the job goes on after an answer. */
  sealed interface Next {}

  /** What to do next; without a {@code question}, only to say that the job goes on. */
  record Step(UUID id, int number, @Nullable Question question) implements Next {}

  /** The job is over. */
  record Ended(Result result) implements Next {}

  /** The job under way. */
  private static final class Job {

    final Taken taken;
    final BroughtAnswers pages = new BroughtAnswers();

    /** Once the page is read: what of it is kept, and its pictures. */
    @Nullable Reading.Found found;

    @Nullable Gathering pictures;

    /** The next picture, once the server couldn't get it. */
    @Nullable BroughtAnswers picture;

    Step step;

    Job(Taken taken) {
      this.taken = taken;
      this.step = new Step(taken.id(), 0, null);
    }

    Next ask(@Nullable Question question) {
      step = new Step(taken.id(), step.number() + 1, question);
      return step;
    }
  }

  private final HomePages jobs;
  private final Sources sources;
  private final PostPictures postPictures;
  private final PictureFetch fetch;

  @Nullable private Job job;

  HomePageReading(HomePages jobs, Sources sources, PostPictures postPictures, PictureFetch fetch) {
    this.jobs = jobs;
    this.sources = sources;
    this.postPictures = postPictures;
    this.fetch = fetch;
  }

  /** The first step of the job waiting longest, or empty. */
  synchronized Optional<Step> take() {
    leave();
    for (Optional<Taken> taken = jobs.take(); taken.isPresent(); taken = jobs.take()) {
      job = new Job(taken.get());
      if (goOn(job) instanceof Step first) {
        return Optional.of(first);
      }
      job = null; // Nothing to ask: no source has such an address any more.
    }
    return Optional.empty();
  }

  /**
   * What the step's address answered; empty when the job isn't the downloader's, or not any more.
   * The same answer sent twice counts once.
   */
  synchronized Optional<Next> answered(UUID takeId, int step, Answer answer) {
    Job now = job;
    if (now == null || !now.taken.id().equals(takeId)) {
      return Optional.empty();
    }
    if (!jobs.going(takeId)) {
      leave();
      return Optional.empty();
    }
    if (step != now.step.number()) {
      return Optional.of(now.step);
    }
    Question question = now.step.question();
    if (question != null) {
      (now.picture == null ? now.pages : now.picture).add(question, answer);
    }
    Next next = goOn(now);
    if (next instanceof Ended) {
      job = null;
    }
    return Optional.of(next);
  }

  /** The job before, if it didn't end, is nobody's until it lapses; its pictures go. */
  private void leave() {
    if (job != null && job.pictures != null) {
      job.pictures.discard();
    }
    job = null;
  }

  /** Reads on as far as what was brought allows. A page that breaks something costs its try. */
  private Next goOn(Job job) {
    try {
      return job.pictures == null ? page(job) : pictures(job);
    } catch (NotBroughtException e) {
      return job.ask(e.question());
    } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
      log.warn("Could not keep the page of home job {}", job.taken.id(), e);
      if (job.pictures != null) {
        job.pictures.discard();
      }
      return again(job);
    }
  }

  private Next page(Job job) {
    PageFetch brought = job.pages.pages();
    return switch (sources.read(job.taken.address(), brought)) {
      case Reading.Found found -> {
        job.found = found;
        job.pictures = postPictures.gather(found.content());
        yield pictures(job);
      }
      case Reading.Nothing nothing -> end(job, PageState.NOTHING, Result.NOTHING);
      case Reading.Refused refused -> end(job, PageState.FAILED, Result.FAILED);
      case Reading.NotNow notNow -> again(job);
    };
  }

  private Next pictures(Job job) {
    Gathering pictures = job.pictures;
    int tried = 0;
    for (Optional<URI> next = pictures.next(); next.isPresent(); next = pictures.next()) {
      if (job.picture == null) {
        if (tried++ == PICTURES_AN_ANSWER) {
          return job.ask(null);
        }
        PictureFetch.Got here = fetch.get(next.get());
        if (!here.withheld()) {
          pictures.got(here);
          continue;
        }
        job.picture = new BroughtAnswers();
      }
      PictureFetch.Got brought = fetch.get(next.get(), job.picture);
      job.picture = null;
      pictures.got(brought);
    }
    return keep(job, pictures);
  }

  private Next keep(Job job, Gathering pictures) {
    job.pictures = null; // Whatever fails from here on, they are the Kept page's, or gone below.
    boolean restRefused = job.found.stopped() == PageFetch.Reason.REFUSED;
    boolean unanswered = job.found.stopped() == PageFetch.Reason.NOT_NOW || pictures.unanswered();
    boolean kept = false;
    try {
      kept = jobs.keep(job.taken.id(), pictures.draft(), restRefused || unanswered);
    } finally {
      if (!kept) {
        pictures.discard();
      }
    }
    if (unanswered) {
      return again(job);
    }
    return restRefused
        ? end(job, PageState.FAILED, Result.FAILED)
        : new Ended(kept ? Result.KEPT : Result.FAILED);
  }

  private Next again(Job job) {
    return new Ended(jobs.again(job.taken.id()) ? Result.LATER : Result.FAILED);
  }

  private Next end(Job job, PageState state, Result result) {
    jobs.end(job.taken.id(), state);
    return new Ended(result);
  }
}
