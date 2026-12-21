package io.github.aborgatin.familyapp.notifications.announcement;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.aborgatin.familyapp.notifications.Announcement;
import io.github.aborgatin.familyapp.notifications.AnnouncementCatalog;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Announcement list «Что нового» (spec #219 "Read API", ticket #220): the catalog entries the
 * scheduler step has recorded as arrived and that are still in the catalog, in catalog order, each
 * with the time it arrived. Online-only, like Invites; needs a session.
 */
@RestController
@ConditionalOnWebApplication
class AnnouncementsController {

  private final AnnouncementCatalog catalog;
  private final SentAnnouncements sent;

  AnnouncementsController(AnnouncementCatalog catalog, SentAnnouncements sent) {
    this.catalog = catalog;
    this.sent = sent;
  }

  @GetMapping("/api/announcements")
  List<ListedAnnouncement> list() {
    Map<String, Instant> arrivedAt = sent.arrivals();
    return catalog.entries().stream()
        .filter(entry -> arrivedAt.containsKey(entry.id()))
        .map(entry -> ListedAnnouncement.of(entry, arrivedAt.get(entry.id())))
        .toList();
  }

  /** An entry of the list; {@code url} is left out when the entry names no screen. */
  record ListedAnnouncement(
      String id,
      String title,
      String body,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String url,
      Instant arrivedAt) {

    static ListedAnnouncement of(Announcement entry, Instant arrivedAt) {
      return new ListedAnnouncement(
          entry.id(), entry.title(), entry.body(), entry.url(), arrivedAt);
    }
  }
}
