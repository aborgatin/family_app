package io.github.aborgatin.familyapp.notifications.batch;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.home.ModuleChoices;
import io.github.aborgatin.familyapp.links.FolderSummary;
import io.github.aborgatin.familyapp.links.LinkAdded;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.links.SavedLink;
import io.github.aborgatin.familyapp.notifications.PushMessage;
import io.github.aborgatin.familyapp.notifications.mute.Mutes;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notifications about Links added to a Shared Folder (spec #235, ticket #264): records them into
 * the pending Batch of (actor, Folder), and turns the due Batches into Notifications. Everything
 * but what was added is decided when it is sent, as for a List's Batch ({@link Batches}).
 */
@Service
public class LinkBatches {

  /**
   * The Module «Ссылки», by its id in the web app ({@code features/home/modules.ts}). It is a Trial
   * Module, so only a Member who turned it on is told. Making it live there must change that here
   * too: a live Module is on for a Member who never chose.
   */
  private static final String MODULE = "links";

  /**
   * The push payload of a Notification about Links, as the service worker reads it ({@code
   * pushPayload.ts}).
   */
  record LinksPayload(
      String actorName,
      String actorGrammaticalGender,
      String folderName,
      List<String> linkNames,
      int addedCount,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String via,
      String url) {

    @JsonProperty
    String type() {
      return "links";
    }
  }

  private final PendingLinkBatches batches;
  private final Links links;
  private final Members members;
  private final ModuleChoices moduleChoices;
  private final Mutes mutes;
  private final PushPayloads payloads;
  private final Clock clock;

  LinkBatches(
      PendingLinkBatches batches,
      Links links,
      Members members,
      ModuleChoices moduleChoices,
      Mutes mutes,
      PushPayloads payloads,
      Clock clock) {
    this.batches = batches;
    this.links = links;
    this.members = members;
    this.moduleChoices = moduleChoices;
    this.mutes = mutes;
    this.payloads = payloads;
    this.clock = clock;
  }

  /**
   * Inside the push operation, so one rolled back records nothing. A Private Folder's Links are
   * recorded too: who sees the Folder is asked when the Batch is sent.
   */
  @EventListener
  void onLinkAdded(LinkAdded event) {
    batches.record(
        event.byMemberId(), event.folderId(), event.via(), event.linkId(), clock.instant());
  }

  /**
   * Takes the Batches due at {@code now} out of the pending ones and returns their Notifications,
   * one per recipient and Batch, in the caller's transaction (the sending happens after it).
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<PushMessage> takeDue(Instant now) {
    List<PushMessage> notifications = new ArrayList<>();
    for (PendingLinkBatches.Batch batch : batches.takeDue(now)) {
      notifications.addAll(notifications(batch));
    }
    return notifications;
  }

  private List<PushMessage> notifications(PendingLinkBatches.Batch batch) {
    Optional<FolderSummary> found = links.folder(batch.folderId());
    Optional<MemberSummary> actor = members.byId(batch.actorId());
    if (found.isEmpty() || actor.isEmpty() || found.get().isPrivate()) {
      return List.of();
    }
    FolderSummary folder = found.get();
    Map<UUID, SavedLink> saved = links.links(batch.linkIds());
    List<SavedLink> added =
        batch.linkIds().stream()
            .map(saved::get)
            .filter(Objects::nonNull)
            .filter(link -> link.folderId().equals(folder.id()))
            .toList();
    Set<UUID> mutedBy = mutes.folderMutedBy(folder.id());
    List<PushMessage> notifications = new ArrayList<>();
    for (UUID recipient : folder.seenBy()) {
      if (recipient.equals(batch.actorId())
          || mutedBy.contains(recipient)
          || !moduleChoices.turnedOn(recipient, MODULE)) {
        continue;
      }
      // The actor may have moved in a Link the recipient saved: no news to them.
      List<String> names =
          added.stream()
              .filter(link -> !link.creatorId().equals(recipient))
              .map(LinkBatches::name)
              .toList();
      if (names.isEmpty()) {
        continue;
      }
      LinksPayload payload =
          new LinksPayload(
              actor.get().displayName(),
              actor.get().grammaticalGender(),
              folder.name(),
              names.stream().limit(Batches.NAMED_ITEMS).toList(),
              names.size(),
              batch.via(),
              PushPayloads.folderUrl(folder.id()));
      notifications.add(PushMessage.notification(recipient, payloads.write(payload)));
    }
    return notifications;
  }

  /** What the Link's row is called, on one line (a note may have several) and cut to fit a push. */
  private static String name(SavedLink link) {
    return PushPayloads.cut(link.shownName().strip().replaceAll("\\s+", " "));
  }
}
