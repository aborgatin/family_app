package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Asking for a Link's Kept page (ticket #308); the page itself, and how it goes, sync. */
@RestController
@ConditionalOnWebApplication
class KeptPagesController {

  private final Members members;
  private final LinkService links;
  private final SyncLock lock;
  private final TransactionTemplate transaction;

  KeptPagesController(
      Members members, LinkService links, SyncLock lock, TransactionTemplate transaction) {
    this.members = members;
    this.links = links;
    this.lock = lock;
    this.transaction = transaction;
  }

  record Wanted(@Nullable String linkId) {}

  /**
   * «Попробовать ещё раз»: has the Link's page read again. The Link says how it goes ({@link
   * PageState}); asking meanwhile changes nothing.
   */
  @PostMapping("/api/links/kept-pages")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ask(@RequestBody Wanted wanted) {
    FieldErrors errors = new FieldErrors();
    UUID linkId = errors.requiredUuid("linkId", wanted.linkId());
    errors.throwIfAny();
    UUID memberId = members.current().id();
    transaction.executeWithoutResult(
        status -> {
          lock.lock();
          links.askForPage(Objects.requireNonNull(linkId), memberId);
        });
  }
}
