package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.family.Members;
import java.security.Principal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Asking for a Link's Kept page (ticket #308) and its pictures (#310); the page itself, and how it
 * goes, sync.
 */
@RestController
@ConditionalOnWebApplication
class KeptPagesController {

  private final Members members;
  private final LinkService links;
  private final PostPictures pictures;

  KeptPagesController(Members members, LinkService links, PostPictures pictures) {
    this.members = members;
    this.links = links;
    this.pictures = pictures;
  }

  /**
   * «Попробовать ещё раз»: has the Link's page read again. The Link says how it goes ({@link
   * PageState}); asking meanwhile changes nothing.
   */
  @PostMapping("/api/links/kept-pages")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ask(@RequestBody WantedLink wanted) {
    links.askForPage(wanted.id(), members.current().id());
  }

  /**
   * A picture of a Kept page, or a video's cover. No cache keeps it ({@code no-store}): nothing of
   * a Link stays after a logout.
   */
  @GetMapping("/api/links/kept-pages/pictures/{pictureId}")
  ResponseEntity<byte[]> picture(@PathVariable UUID pictureId, Principal member) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename("picture.jpg").build().toString())
        .cacheControl(CacheControl.noStore())
        .body(pictures.read(pictureId, UUID.fromString(member.getName())));
  }
}
