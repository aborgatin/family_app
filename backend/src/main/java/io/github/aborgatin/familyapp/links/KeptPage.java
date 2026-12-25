package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.links.page.KeptPart;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * A Kept page (GLOSSARY): what the page of a Link says, held by the app, at most one a Link.
 * Syncable (S1), written only by the server, which makes its id; a Member may delete it.
 */
@Entity
@Table(name = "kept_page")
class KeptPage implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private UUID linkId;

  @Column(nullable = false)
  private String author;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<KeptPart> parts = List.of();

  /** Every picture the {@link #parts} name, to find the page by one. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false)
  private List<UUID> pictureIds = List.of();

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected KeptPage() {}

  /** To be given its content by {@link #replace}. */
  KeptPage(UUID linkId) {
    this.id = UUID.randomUUID();
    this.linkId = linkId;
  }

  /** The pictures it named until now are nobody's then. */
  void replace(KeptDraft draft) {
    this.author = draft.author();
    this.parts = draft.parts();
    this.pictureIds = draft.pictureIds();
  }

  /** Soft delete (S2). */
  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID linkId() {
    return linkId;
  }

  String author() {
    return author;
  }

  List<KeptPart> parts() {
    return parts;
  }

  List<UUID> pictureIds() {
    return pictureIds;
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
