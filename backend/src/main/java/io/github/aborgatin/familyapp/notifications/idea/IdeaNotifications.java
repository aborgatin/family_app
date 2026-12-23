package io.github.aborgatin.familyapp.notifications.idea;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.ideas.IdeaCommented;
import io.github.aborgatin.familyapp.ideas.IdeaProposed;
import io.github.aborgatin.familyapp.ideas.IdeaStatusChanged;
import io.github.aborgatin.familyapp.notifications.PushMessage;
import io.github.aborgatin.familyapp.notifications.Pushes;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Idea Notifications (spec #189 "Notifications", ticket #196): a new Idea to each Member with the
 * New Ideas switch on, a comment to everyone taking part in the Discussion, a Question to the
 * author and a decline to the author as one push each, a change of status to the author. Sent at
 * once, after the push that made the change commits, from a thread of its own, as the dose
 * Notification is; never batched, never to the Member who acted; {@link Pushes#sendTo} leaves out
 * those whose switch is off. The payload carries codes and the Member's own words; the service
 * worker writes the sentence.
 */
@Component
class IdeaNotifications {

  /** What happened, as the service worker reads it. */
  enum Event {
    NEW,
    COMMENT,
    QUESTION,
    DECLINE,
    STATUS;

    @Override
    public String toString() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /** The push payload of an Idea Notification, as the service worker reads it. */
  record IdeaPayload(
      String event,
      String actorName,
      String actorGrammaticalGender,
      String ideaTitle,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String text,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String status,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String via,
      String url) {

    /** Without a text or a status: a new Idea as it is; add one with the {@code with…} below. */
    static IdeaPayload of(
        Event event, MemberSummary actor, String ideaTitle, @Nullable String via, UUID ideaId) {
      return new IdeaPayload(
          event.toString(),
          actor.displayName(),
          actor.grammaticalGender(),
          ideaTitle,
          null,
          null,
          via,
          PushPayloads.ideaUrl(ideaId));
    }

    /** The comment, question or reason. */
    IdeaPayload withText(String text) {
      return new IdeaPayload(
          event, actorName, actorGrammaticalGender, ideaTitle, text, status, via, url);
    }

    /** The status moved to, by its wire name. */
    IdeaPayload withStatus(String status) {
      return new IdeaPayload(
          event, actorName, actorGrammaticalGender, ideaTitle, text, status, via, url);
    }

    @JsonProperty
    String type() {
      return "idea";
    }
  }

  /** The most characters of a comment a push carries; a longer one is cut there, with «…». */
  static final int TEXT_MAX = 120;

  private final Members members;
  private final PushPayloads payloads;
  private final Pushes pushes;

  /** One thread, so pushes go out one at a time in the order the changes were made. */
  private final ExecutorService sender =
      Executors.newSingleThreadExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "idea-push");
            thread.setDaemon(true);
            return thread;
          });

  IdeaNotifications(Members members, PushPayloads payloads, Pushes pushes) {
    this.members = members;
    this.payloads = payloads;
    this.pushes = pushes;
  }

  /** A new Idea: to each Member with the New Ideas switch on, its author left out. */
  @TransactionalEventListener
  void onIdeaProposed(IdeaProposed proposed) {
    Optional<MemberSummary> actor = members.byId(proposed.byMemberId());
    if (actor.isEmpty()) {
      return;
    }
    String payload =
        payloads.write(
            IdeaPayload.of(
                Event.NEW, actor.get(), proposed.ideaTitle(), proposed.via(), proposed.ideaId()));
    for (MemberSummary developer : members.developers()) {
      send(developer.id(), proposed.byMemberId(), payload);
    }
  }

  /**
   * A comment: to every participant but its writer. The author of a Question to the author gets the
   * question instead, and of a decline the decline, with no push for the status it sets.
   */
  @TransactionalEventListener
  void onCommented(IdeaCommented comment) {
    Optional<MemberSummary> actor = members.byId(comment.byMemberId());
    if (actor.isEmpty()) {
      return;
    }
    Event toAuthor =
        comment.declines() ? Event.DECLINE : comment.asksAuthor() ? Event.QUESTION : Event.COMMENT;
    String text = cut(comment.text());
    for (UUID participant : comment.participants()) {
      Event event = participant.equals(comment.ideaAuthorId()) ? toAuthor : Event.COMMENT;
      send(
          participant,
          comment.byMemberId(),
          payloads.write(
              IdeaPayload.of(
                      event, actor.get(), comment.ideaTitle(), comment.via(), comment.ideaId())
                  .withText(text)));
    }
  }

  /**
   * The first {@link #TEXT_MAX} characters (code points, as the Member sees them) and «…» when
   * there are more: a push's payload has a size limit, and a lock screen shows a few lines anyway.
   */
  static String cut(String text) {
    if (FieldErrors.fits(text, TEXT_MAX)) {
      return text;
    }
    return text.substring(0, text.offsetByCodePoints(0, TEXT_MAX)) + "…";
  }

  /** A move to another status: to the Idea's author, unless the author made it. */
  @TransactionalEventListener
  void onStatusChanged(IdeaStatusChanged changed) {
    Optional<MemberSummary> actor = members.byId(changed.byMemberId());
    if (actor.isEmpty()) {
      return;
    }
    send(
        changed.ideaAuthorId(),
        changed.byMemberId(),
        payloads.write(
            IdeaPayload.of(
                    Event.STATUS, actor.get(), changed.ideaTitle(), changed.via(), changed.ideaId())
                .withStatus(changed.status())));
  }

  /** Hands one push to {@link #sender}; never to the Member who acted. */
  private void send(UUID recipient, UUID actor, String payload) {
    if (!recipient.equals(actor)) {
      PushMessage message = PushMessage.notification(recipient, payload);
      sender.execute(() -> pushes.send(message));
    }
  }

  /** Stops taking new sends when the app stops; the queued ones may still go, or be lost. */
  @EventListener(ContextClosedEvent.class)
  void shutDown() {
    sender.shutdown();
  }
}
