package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.links.video.VideoForm;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The iOS Shortcut «В Семью» (spec #235, ticket #266): all a Shortcut key can do ({@link
 * ShortcutSecurityConfig}). Every answer has a {@code message} to show as it is, an error's too
 * ({@link ShortcutErrors}); only the list of Folders has {@code folders}, which is how the Shortcut
 * tells that it may go on.
 */
@ConditionalOnWebApplication
@RestController
class ShortcutController {

  private final ShortcutLinks links;
  private final Members members;

  ShortcutController(ShortcutLinks links, Members members) {
    this.links = links;
    this.members = members;
  }

  record Folders(List<String> folders, String message) {}

  /**
   * What to save: {@code shared}, what the share sheet gave; {@code folder}, one of {@link
   * Folders#folders}; {@code note}, missing or blank when skipped.
   */
  record NewLink(@Nullable String shared, @Nullable String folder, @Nullable String note) {}

  record Saved(String message) {}

  @GetMapping(ShortcutSecurityConfig.PATH + "folders")
  Folders folders() {
    return new Folders(links.folders(members.current().id()), ShortcutMessages.CHOOSE_FOLDER);
  }

  @PostMapping(ShortcutSecurityConfig.PATH + "links")
  @ResponseStatus(HttpStatus.CREATED)
  Saved save(@RequestBody NewLink link) {
    links.save(members.current().id(), link.shared(), link.folder(), link.note());
    return new Saved(ShortcutMessages.saved(link.folder()));
  }

  /**
   * A video from Photos: a form ({@code multipart/form-data}, read as it arrives) with {@code
   * folder} and {@code note} as in {@link NewLink}, and the {@code file}.
   */
  @PostMapping(
      path = ShortcutSecurityConfig.PATH + "videos",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  Saved saveVideo(HttpServletRequest request) {
    UUID memberId = members.current().id();
    String[] folder = new String[1];
    VideoForm.read(
        request,
        links.maxVideoBytes(),
        form -> {
          links.saveVideo(memberId, form);
          folder[0] = form.field("folder");
        });
    return new Saved(ShortcutMessages.saved(folder[0]));
  }
}
