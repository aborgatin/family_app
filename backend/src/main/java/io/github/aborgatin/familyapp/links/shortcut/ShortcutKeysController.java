package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.family.Members;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in Member's Shortcut keys in Settings (ticket #266), online only: they see and revoke
 * only their own, and another Member's id is answered as an unknown one is.
 */
@ConditionalOnWebApplication
@RestController
@RequestMapping("/api/shortcut-keys")
class ShortcutKeysController {

  private final ShortcutKeys keys;
  private final Members members;

  ShortcutKeysController(ShortcutKeys keys, Members members) {
    this.keys = keys;
    this.members = members;
  }

  /** What the Member calls the phone. */
  record NewKeyRequest(@Nullable String name) {}

  @GetMapping
  List<ShortcutKeys.Listed> list() {
    return keys.of(members.current().id());
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  ShortcutKeys.Created create(@RequestBody NewKeyRequest request) {
    return keys.create(members.current().id(), request.name());
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void revoke(@PathVariable UUID id) {
    keys.revoke(id, members.current().id());
  }
}
