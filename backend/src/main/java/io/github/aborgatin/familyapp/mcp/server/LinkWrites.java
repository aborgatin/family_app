package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.links.FolderContents;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.links.SavedLink;
import io.github.aborgatin.familyapp.links.SeenFolder;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.sync.Write;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Links write tools (spec #235, ticket #265): {@code create_folder}, {@code add_links} and
 * {@code update_link}. As the tools on Lists ({@link ListWrites}), each call is one {@code
 * sync.Writes} push as the Member, through the calling Assistant, so the app's own rules hold, and,
 * when it wrote something, one row of the Assistant actions log, in one transaction under the
 * {@code SyncLock}. Nothing is deleted here.
 */
@Component
class LinkWrites {

  /** At most this many Links in one {@code add_links} call. */
  static final int MAX_LINKS = 50;

  private final Links links;
  private final AssistantWrites writes;
  private final LinkReads reads;
  private final AppUrls urls;

  LinkWrites(Links links, AssistantWrites writes, LinkReads reads, AppUrls urls) {
    this.links = links;
    this.writes = writes;
    this.reads = reads;
    this.urls = urls;
  }

  /**
   * {@code create_folder(name, visibility?=private)}: a Folder the Member already sees with this
   * name (ignoring case) is returned with {@code existing: true} and nothing is written.
   */
  @Transactional
  Map<String, Object> createFolder(ToolArguments arguments) {
    String name = arguments.requiredText("name");
    Visibility visibility =
        arguments.choice("visibility", Visibility.values()).orElse(Visibility.PRIVATE);
    UUID memberId = writes.lockedMember();
    Optional<SeenFolder> existing =
        links.foldersSeenBy(memberId).stream()
            .filter(folder -> Names.same(folder.name(), name))
            .findFirst();
    if (existing.isPresent()) {
      return answer(existing.get(), true);
    }
    UUID folderId = UUID.randomUUID();
    writes.push(
        memberId,
        List.of(
            Write.upsert(
                "folder", folderId, Map.of("name", name, "visibility", visibility.name()))));
    SeenFolder created = links.contents(folderId, memberId).folder();
    writes.log(
        memberId,
        "create_folder",
        Summaries.folderCreated(created.name()),
        Target.folder(folderId),
        urls.folder(folderId));
    return answer(created, false);
  }

  /**
   * {@code add_links(folderId, links[≤50])}: an address already in the Folder, or twice in the
   * call, is skipped (compared as written: letter case matters in an address). The texts' limits
   * are checked here too, so that the refusal names the Link ({@code links[2].title}).
   */
  @Transactional
  Map<String, Object> addLinks(ToolArguments arguments) {
    UUID folderId = arguments.requiredUuid("folderId");
    List<ToolArguments> given = arguments.objects("links", MAX_LINKS);
    UUID memberId = writes.lockedMember();
    FolderContents contents = links.contents(folderId, memberId);
    Map<String, UUID> there = new HashMap<>();
    contents.links().stream()
        .filter(link -> link.address() != null)
        .forEach(link -> there.putIfAbsent(link.address(), link.id()));

    List<Write> toWrite = new ArrayList<>();
    List<Map<String, Object>> added = new ArrayList<>();
    List<Map<String, Object>> skipped = new ArrayList<>();
    for (ToolArguments link : given) {
      String address = link.requiredText("address", SavedLink.MAX_ADDRESS);
      UUID linkId = UUID.randomUUID();
      UUID same = there.putIfAbsent(address, linkId);
      if (same != null) {
        skipped.add(brief(same, address));
        continue;
      }
      Map<String, Object> fields = new HashMap<>();
      fields.put("folderId", folderId.toString());
      fields.put("address", address);
      fields.put("title", link.optionalText("title", SavedLink.MAX_TITLE));
      fields.put("note", link.optionalText("note", SavedLink.MAX_NOTE));
      toWrite.add(Write.upsert("link", linkId, fields));
      added.add(brief(linkId, address));
    }
    if (!toWrite.isEmpty()) {
      writes.push(memberId, toWrite);
      String firstName = reads.visible(toWrite.get(0).id(), memberId).shownName();
      writes.log(
          memberId,
          "add_links",
          Summaries.linksAdded(firstName, toWrite.size(), skipped.size(), contents.folder().name()),
          Target.folder(folderId),
          urls.folder(folderId));
    }
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put(
        "folder",
        Map.of(
            "id",
            folderId.toString(),
            "name",
            contents.folder().name(),
            "url",
            urls.folder(folderId)));
    answer.put("added", added);
    answer.put("skipped", skipped);
    return answer;
  }

  /**
   * {@code update_link(linkId, title?, description?, note?, folderId?)}: only the fields the call
   * carries change, {@code null} clears a text (the page's title or description then shows again),
   * another {@code folderId} moves the Link. What the Link already shows, its page's texts
   * included, writes and logs nothing, so a retry is safe. An address isn't offered: one from an
   * Assistant that read the tools when it was, is refused by the push unless the Link has it
   * ({@code link.address_immutable}), as if left out it would seem saved.
   */
  @Transactional
  Map<String, Object> updateLink(ToolArguments arguments) {
    UUID linkId = arguments.requiredUuid("linkId");
    Map<String, Object> fields = new HashMap<>();
    for (String field : List.of("title", "description", "note")) {
      if (arguments.has(field)) {
        fields.put(field, arguments.optionalText(field));
      }
    }
    if (arguments.has("address")) {
      fields.put("address", arguments.requiredText("address"));
    }
    if (arguments.has("folderId")) {
      fields.put("folderId", arguments.requiredUuid("folderId").toString());
    }
    UUID memberId = writes.lockedMember();
    SavedLink link = reads.visible(linkId, memberId);
    fields.entrySet().removeIf(field -> has(link, field.getKey(), field.getValue()));
    if (!fields.isEmpty()) {
      writes.push(memberId, List.of(Write.upsert("link", linkId, fields)));
      boolean moves = fields.containsKey("folderId");
      writes.log(
          memberId,
          "update_link",
          Summaries.linkUpdated(
              link.shownName(), moves ? folderName(linkId, memberId) : null, fields.size() > 1),
          Target.link(linkId),
          urls.link(linkId));
    }
    return Map.of("link", reads.link(linkId, memberId));
  }

  /** Whether writing {@code value} to this field of the {@code link} table would change nothing. */
  private static boolean has(SavedLink link, String field, @Nullable Object value) {
    return switch (field) {
      case "title" -> showsTheSame(value, link.title(), link.pageTitle());
      case "description" -> showsTheSame(value, link.description(), link.pageDescription());
      case "note" -> Objects.equals(value, link.note());
      case "address" -> Objects.equals(value, link.address());
      case "folderId" -> value != null && value.equals(link.folderId().toString());
      default -> throw new IllegalArgumentException(field);
    };
  }

  /** Whether the Link shows the same with {@code value} as with its own text; none: its page's. */
  private static boolean showsTheSame(
      @Nullable Object value, @Nullable String own, @Nullable String pageText) {
    return Objects.equals(value == null ? pageText : value, own == null ? pageText : own);
  }

  /** The name of the Folder the Link is in now. */
  private String folderName(UUID linkId, UUID memberId) {
    UUID folderId = reads.visible(linkId, memberId).folderId();
    return links.contents(folderId, memberId).folder().name();
  }

  private Map<String, Object> brief(UUID linkId, String address) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", linkId.toString());
    answer.put("address", address);
    answer.put("url", urls.link(linkId));
    return answer;
  }

  private Map<String, Object> answer(SeenFolder folder, boolean existing) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("folder", reads.folder(folder));
    answer.put("existing", existing);
    return answer;
  }
}
