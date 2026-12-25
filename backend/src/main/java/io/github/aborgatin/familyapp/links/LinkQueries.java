package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.family.MemberSummary;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.lists.ItemNames;
import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The {@link Links} query API for other modules, on the repositories. */
@Service
@Transactional(readOnly = true)
class LinkQueries implements Links {

  /** The Folders of «Ссылки»: pinned first, by name the Russian way («ё» with «е»), then by id. */
  private static final Comparator<SeenFolder> AS_SHOWN =
      Comparator.comparing(SeenFolder::pinned, Comparator.reverseOrder())
          .thenComparing(SeenFolder::name, Collator.getInstance(Locale.forLanguageTag("ru")))
          .thenComparing(SeenFolder::id);

  private static final Comparator<Link> NEWEST_FIRST =
      Comparator.comparing(Link::createdAt, Comparator.reverseOrder()).thenComparing(Link::id);

  private final FolderRepository folders;
  private final LinkRepository links;
  private final FolderPinRepository pins;
  private final LastFolderRepository lastFolders;
  private final KeptPageRepository keptPages;
  private final Members members;

  LinkQueries(
      FolderRepository folders,
      LinkRepository links,
      FolderPinRepository pins,
      LastFolderRepository lastFolders,
      KeptPageRepository keptPages,
      Members members) {
    this.folders = folders;
    this.links = links;
    this.pins = pins;
    this.lastFolders = lastFolders;
    this.keptPages = keptPages;
    this.members = members;
  }

  @Override
  public Optional<FolderSummary> folder(UUID folderId) {
    return folders
        .findById(folderId)
        .filter(folder -> !folder.deleted())
        .map(
            folder ->
                new FolderSummary(
                    folder.id(),
                    folder.name(),
                    folder.visibility(),
                    folder.ownerId(),
                    seenBy(folder, everyMember())));
  }

  @Override
  public boolean folderDeleted(UUID folderId) {
    return folders.findById(folderId).filter(Folder::deleted).isPresent();
  }

  @Override
  public Map<UUID, SavedLink> links(Collection<UUID> linkIds) {
    return saved(links.findByIdInAndDeletedFalse(linkIds)).stream()
        .collect(Collectors.toMap(SavedLink::id, Function.identity()));
  }

  @Override
  public List<SeenFolder> foldersSeenBy(UUID memberId) {
    List<Folder> seen = foldersOf(memberId);
    Set<UUID> pinned =
        pins.findByMemberIdAndDeletedFalse(memberId).stream()
            .map(FolderPin::folderId)
            .collect(Collectors.toSet());
    Map<UUID, Long> counts =
        links.findByFolderIdInAndDeletedFalse(seen.stream().map(Folder::id).toList()).stream()
            .collect(Collectors.groupingBy(Link::folderId, Collectors.counting()));
    return seen.stream()
        .map(
            folder ->
                new SeenFolder(
                    folder.id(),
                    folder.name(),
                    folder.visibility(),
                    folder.ownerId(),
                    pinned.contains(folder.id()),
                    counts.getOrDefault(folder.id(), 0L).intValue()))
        .sorted(AS_SHOWN)
        .toList();
  }

  @Override
  public Optional<SeenFolder> folderToOfferFirst(UUID memberId) {
    List<SeenFolder> seen = foldersSeenBy(memberId);
    UUID last = lastFolders.findByMemberId(memberId).map(LastFolder::folderId).orElse(null);
    UUID starting =
        foldersOf(memberId).stream()
            .filter(folder -> folder.starting() && folder.ownerId().equals(memberId))
            .map(Folder::id)
            .findFirst()
            .orElse(null);
    return withId(seen, last).or(() -> withId(seen, starting)).or(() -> seen.stream().findFirst());
  }

  private static Optional<SeenFolder> withId(List<SeenFolder> seen, @Nullable UUID id) {
    return seen.stream().filter(folder -> folder.id().equals(id)).findFirst();
  }

  @Override
  public FolderContents contents(UUID folderId, UUID memberId) {
    SeenFolder folder =
        withId(foldersSeenBy(memberId), folderId).orElseThrow(() -> Folder.notFound(folderId));
    return new FolderContents(
        folder, newestFirst(links.findByFolderIdInAndDeletedFalse(List.of(folderId))));
  }

  @Override
  public Optional<SavedLink> link(UUID linkId, UUID memberId) {
    return Optional.ofNullable(links(List.of(linkId)).get(linkId))
        .filter(link -> link.seenBy().contains(memberId));
  }

  @Override
  public List<SavedLink> search(UUID memberId, String text) {
    String wanted = ItemNames.key(text);
    if (wanted.isEmpty()) {
      return List.of();
    }
    List<UUID> seen = foldersOf(memberId).stream().map(Folder::id).toList();
    List<Link> inSeen = links.findByFolderIdInAndDeletedFalse(seen);
    Set<UUID> byKeptPage =
        keptPages.findByLinkIdInAndDeletedFalse(inSeen.stream().map(Link::id).toList()).stream()
            .filter(page -> contains(page, wanted))
            .map(KeptPage::linkId)
            .collect(Collectors.toSet());
    return newestFirst(
        inSeen.stream()
            .filter(
                link -> byKeptPage.contains(link.id()) || contains(saved(link, List.of()), wanted))
            .toList());
  }

  private static boolean contains(KeptPage page, String wanted) {
    return contains(page.author(), wanted)
        || page.parts().stream().anyMatch(part -> contains(part.text(), wanted));
  }

  private static boolean contains(SavedLink link, String wanted) {
    return contains(link.shownTitle(), wanted)
        || contains(link.shownDescription(), wanted)
        || contains(link.note(), wanted)
        || contains(link.address(), wanted);
  }

  /** Compared as names are, ignoring case and ё/е, as on the device ({@code findLinks}). */
  private static boolean contains(@Nullable String text, String wanted) {
    return text != null && ItemNames.key(text).contains(wanted);
  }

  private List<Folder> foldersOf(UUID memberId) {
    return folders.findByDeletedFalse().stream()
        .filter(folder -> folder.visibleTo(memberId))
        .toList();
  }

  private List<SavedLink> newestFirst(List<Link> found) {
    return saved(found.stream().sorted(NEWEST_FIRST).toList());
  }

  private List<SavedLink> saved(List<Link> found) {
    Map<UUID, Folder> foldersById =
        folders.findAllById(found.stream().map(Link::folderId).distinct().toList()).stream()
            .collect(Collectors.toMap(Folder::id, Function.identity()));
    List<UUID> everyMember = everyMember();
    return found.stream()
        .map(link -> saved(link, seenBy(foldersById.get(link.folderId()), everyMember)))
        .toList();
  }

  private static SavedLink saved(Link link, List<UUID> seenBy) {
    return new SavedLink(
        link.id(),
        link.folderId(),
        link.creatorId(),
        link.address(),
        link.title(),
        link.pageTitle(),
        link.description(),
        link.pageDescription(),
        link.note(),
        link.createdAt(),
        seenBy);
  }

  private List<UUID> everyMember() {
    return members.all().stream().map(MemberSummary::id).toList();
  }

  private static List<UUID> seenBy(Folder folder, List<UUID> everyMember) {
    return folder.isPrivate() ? List.of(folder.ownerId()) : everyMember;
  }
}
