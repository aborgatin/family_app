package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.family.Members;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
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
}
