package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.family.Members;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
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

  KeptPagesController(Members members, LinkService links) {
    this.members = members;
    this.links = links;
  }

  /**
   * «Скачать», «Попробовать ещё раз» and «Скачать заново»: has the Link's page read, or read again.
   * The Link says how it goes ({@link PageState}); asking meanwhile changes nothing.
   */
  @PostMapping("/api/links/kept-pages")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ask(@RequestBody WantedLink wanted) {
    links.askForPage(wanted.id(), members.current().id());
  }
}
