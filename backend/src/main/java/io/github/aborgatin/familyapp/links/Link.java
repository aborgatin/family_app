package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.preview.PageTexts;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.lang.Nullable;

/**
 * A Link (GLOSSARY): a web address in a Folder, with an optional title, description and note, or a
 * video from a phone, which has no address (ticket #267); a Link with an address may have a Kept
 * video too. Syncable (S1): the client generates the id (S3). The Creator and created at are set
 * once, by the server; the address never changes either; every other field may, the Folder included
 * (moving).
 */
@Entity
@Table(name = "link")
class Link implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID folderId;

  @Column(nullable = false, updatable = false)
  private UUID creatorId;

  /** {@code null} only with a {@link #video}. */
  @Nullable private String address;

  @Nullable private String title;

  @Nullable private String note;

  /** The Members' own (ticket #281); never without an address. */
  @Nullable private String description;

  /** What the server read of the page (tickets #263, #281). */
  @Nullable private String pageTitle;

  @Nullable private String pageDescription;

  @Nullable private UUID pictureId;

  @Nullable private KeptVideo video;

  /** How getting the video from the source goes ({@link VideoDownloads}); never with a video. */
  @Nullable
  @Enumerated(EnumType.STRING)
  private VideoState videoState;

  /** How getting the Kept page goes, or how it ended without a new one ({@link KeptPages}). */
  @Nullable
  @Enumerated(EnumType.STRING)
  private PageState pageState;

  /** Of the Kept page the Link has, if any. */
  @Nullable private KeptSummary kept;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Link() {}

  Link(UUID id, UUID folderId, UUID creatorId, Instant createdAt, LinkDetails details) {
    this.id = id;
    this.folderId = folderId;
    this.creatorId = creatorId;
    this.createdAt = createdAt;
    replace(details);
  }

  final void replace(LinkDetails details) {
    this.address = details.address();
    this.title = details.title();
    this.note = details.note();
    this.description = details.description();
  }

  /** The page's texts and picture, each {@code null} when the page gives none. */
  void changePreview(PageTexts texts, @Nullable UUID pictureId) {
    this.pageTitle = texts.title();
    this.pageDescription = texts.description();
    this.pictureId = pictureId;
  }

  /** The Kept video, or {@code null}: none any more. Either way there is nothing to get. */
  void changeVideo(@Nullable KeptVideo video) {
    this.video = video;
    this.videoState = null;
  }

  void changeVideoState(@Nullable VideoState videoState) {
    this.videoState = videoState;
  }

  void changePageState(@Nullable PageState pageState) {
    this.pageState = pageState;
  }

  /** The Link has the Kept page of this summary, or {@code null}: none. Nothing is under way. */
  void changeKept(@Nullable KeptSummary kept) {
    this.kept = kept;
    this.pageState = null;
  }

  void moveTo(UUID folderId) {
    this.folderId = folderId;
  }

  /** Soft delete (S2). */
  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID folderId() {
    return folderId;
  }

  UUID creatorId() {
    return creatorId;
  }

  @Nullable
  String address() {
    return address;
  }

  @Nullable
  String title() {
    return title;
  }

  @Nullable
  String note() {
    return note;
  }

  @Nullable
  String pageTitle() {
    return pageTitle;
  }

  @Nullable
  String description() {
    return description;
  }

  @Nullable
  String pageDescription() {
    return pageDescription;
  }

  @Nullable
  UUID pictureId() {
    return pictureId;
  }

  @Nullable
  KeptVideo video() {
    return video;
  }

  @Nullable
  VideoState videoState() {
    return videoState;
  }

  @Nullable
  PageState pageState() {
    return pageState;
  }

  @Nullable
  KeptSummary kept() {
    return kept;
  }

  Instant createdAt() {
    return createdAt;
  }

  @Override
  public long version() {
    return version;
  }

  @Override
  public boolean deleted() {
    return deleted;
  }
}
