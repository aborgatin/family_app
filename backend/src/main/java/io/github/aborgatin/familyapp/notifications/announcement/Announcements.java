package io.github.aborgatin.familyapp.notifications.announcement;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.notifications.Announcement;
import io.github.aborgatin.familyapp.notifications.AnnouncementCatalog;
import io.github.aborgatin.familyapp.notifications.PushMessage;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Announcements a scheduler step sends (spec #120 "Sending: the scheduler step"): the catalog
 * entries not yet in {@link SentAnnouncements}. Each is recorded in the step's transaction; once
 * recorded it is never sent again, whatever happens to the push. A step that records one entry
 * sends it as one push per Member; a step that records two or more (a release with several) sends
 * one Update summary per Member instead (spec #219), opening «Что нового».
 */
@Service
public class Announcements {

  /** Home, {@code /}: the screen an Announcement without a {@code url} opens. */
  private static final String HOME_URL = "/";

  /**
   * «Что нового», {@code /whats-new}: the Announcement list, which the Update summary opens. The
   * web's {@code announcementRoutes.test.ts} reads it here and checks it is that route.
   */
  private static final String ANNOUNCEMENT_LIST_URL = "/whats-new";

  /**
   * The Update summary (GLOSSARY): server-written text, like an Announcement's own (the documented
   * exception to "codes, not texts"); a tap opens the Announcement list.
   */
  private static final AnnouncementPayload UPDATE_SUMMARY =
      new AnnouncementPayload(
          "Приложение обновилось",
          "Сразу несколько новинок. Нажмите, чтобы посмотреть все.",
          ANNOUNCEMENT_LIST_URL);

  /**
   * The push payload of an Announcement, as the service worker reads it ({@code pushPayload.ts}).
   */
  record AnnouncementPayload(String title, String body, String url) {

    @JsonProperty
    String type() {
      return "announcement";
    }
  }

  private final AnnouncementCatalog catalog;
  private final SentAnnouncements sent;
  private final Members members;
  private final PushPayloads payloads;

  Announcements(
      AnnouncementCatalog catalog, SentAnnouncements sent, Members members, PushPayloads payloads) {
    this.catalog = catalog;
    this.sent = sent;
    this.members = members;
    this.payloads = payloads;
  }

  /**
   * Records every catalog entry that has not arrived yet as arrived at {@code now}, in the caller's
   * transaction, and returns their pushes: one per Member, of the entry when there is exactly one,
   * of the {@link #UPDATE_SUMMARY} when there are two or more, none when there are none. The step
   * drops them on a fresh database's first run, so a new installation never gets the Announcements
   * of releases before it.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public List<PushMessage> takeNew(Instant now) {
    List<Announcement> recorded = new ArrayList<>();
    for (Announcement entry : catalog.entries()) {
      if (sent.recordIfNew(entry.id(), now)) {
        recorded.add(entry);
      }
    }
    if (recorded.isEmpty()) {
      return List.of();
    }
    String payload =
        payloads.write(recorded.size() == 1 ? payload(recorded.getFirst()) : UPDATE_SUMMARY);
    List<PushMessage> messages = new ArrayList<>();
    for (MemberSummary member : members.all()) {
      messages.add(PushMessage.announcement(member.id(), payload));
    }
    return messages;
  }

  private static AnnouncementPayload payload(Announcement entry) {
    return new AnnouncementPayload(
        entry.title(), entry.body(), entry.url() == null ? HOME_URL : entry.url());
  }
}
