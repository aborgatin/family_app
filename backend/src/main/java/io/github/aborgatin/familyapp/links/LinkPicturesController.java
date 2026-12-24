package io.github.aborgatin.familyapp.links;

import java.security.Principal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The pictures of Links' pages (ticket #263), which are not part of sync. */
@RestController
@ConditionalOnWebApplication
class LinkPicturesController {

  private final LinkPictures pictures;

  LinkPicturesController(LinkPictures pictures) {
    this.pictures = pictures;
  }

  /** The picture. No cache keeps it ({@code no-store}): nothing of a Link stays after a logout. */
  @GetMapping("/api/links/pictures/{pictureId}")
  ResponseEntity<byte[]> read(@PathVariable UUID pictureId, Principal member) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename("picture.jpg").build().toString())
        .cacheControl(CacheControl.noStore())
        .body(pictures.read(pictureId, UUID.fromString(member.getName())));
  }
}
