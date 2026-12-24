package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.links.FolderContents;
import io.github.aborgatin.familyapp.links.Links;
import io.github.aborgatin.familyapp.links.SavedLink;
import io.github.aborgatin.familyapp.links.SeenFolder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The Links read tools (spec #235, ticket #265): {@code list_folders}, {@code get_folder} and
 * {@code search_links}, on {@code links.Links}, so an Assistant sees the Folders and Links its
 * Member sees. An answer leaves out what a Link doesn't have.
 */
@Component
class LinkReads {

  private final Members members;
  private final MemberNames memberNames;
  private final Links links;
  private final AppUrls urls;

  LinkReads(Members members, MemberNames memberNames, Links links, AppUrls urls) {
    this.members = members;
    this.memberNames = memberNames;
    this.links = links;
    this.urls = urls;
  }

  /** {@code list_folders()}: in the order of «Ссылки», pinned ones first. */
  Map<String, Object> listFolders() {
    return Map.of(
        "folders", links.foldersSeenBy(members.current().id()).stream().map(this::folder).toList());
  }

  /** {@code get_folder(folderId)}: the Folder with all its Links, newest first. */
  Map<String, Object> getFolder(ToolArguments arguments) {
    UUID folderId = arguments.requiredUuid("folderId");
    FolderContents contents = links.contents(folderId, members.current().id());
    Map<UUID, String> names = memberNames.all();
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("folder", folder(contents.folder()));
    answer.put("links", contents.links().stream().map(link -> link(link, names)).toList());
    return answer;
  }

  /** {@code search_links(text, limit?=30)}: newest first, each with its Folder. */
  Map<String, Object> searchLinks(ToolArguments arguments) {
    String text = arguments.requiredText("text");
    int limit = arguments.number("limit", 30, 1, 200);
    UUID memberId = members.current().id();
    Map<UUID, SeenFolder> folders =
        links.foldersSeenBy(memberId).stream()
            .collect(Collectors.toMap(SeenFolder::id, Function.identity()));
    Map<UUID, String> names = memberNames.all();
    List<Map<String, Object>> found =
        links.search(memberId, text).stream()
            .limit(limit)
            .map(link -> inFolder(link, folders.get(link.folderId()), names))
            .toList();
    return Map.of("links", found);
  }

  Map<String, Object> folder(SeenFolder folder) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", folder.id().toString());
    answer.put("name", folder.name());
    answer.put("visibility", ListReads.code(folder.visibility()));
    answer.put("pinned", folder.pinned());
    answer.put("links", folder.links());
    answer.put("url", urls.folder(folder.id()));
    return answer;
  }

  /** The Link with its Folder, as this Member sees them; {@code link.not_found} otherwise. */
  Map<String, Object> link(UUID linkId, UUID memberId) {
    SavedLink link = visible(linkId, memberId);
    return inFolder(link, links.contents(link.folderId(), memberId).folder(), memberNames.all());
  }

  /** The Link, when this Member sees it; {@code link.not_found} otherwise. */
  SavedLink visible(UUID linkId, UUID memberId) {
    return links
        .link(linkId, memberId)
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND,
                    ToolErrors.LINK_NOT_FOUND,
                    Map.of("linkId", linkId.toString())));
  }

  private Map<String, Object> inFolder(SavedLink link, SeenFolder folder, Map<UUID, String> names) {
    Map<String, Object> answer = link(link, names);
    answer.put("folder", Map.of("id", folder.id().toString(), "name", folder.name()));
    return answer;
  }

  private Map<String, Object> link(SavedLink link, Map<UUID, String> names) {
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("id", link.id().toString());
    answer.put("title", link.shownTitle());
    answer.put("description", link.shownDescription());
    answer.put("note", link.note());
    answer.put("address", link.address());
    answer.values().removeIf(value -> value == null);
    answer.put("creator", MemberNames.member(link.creatorId(), names));
    answer.put("added", LocalMoment.of(link.createdAt()));
    answer.put("url", urls.link(link.id()));
    return answer;
  }
}
