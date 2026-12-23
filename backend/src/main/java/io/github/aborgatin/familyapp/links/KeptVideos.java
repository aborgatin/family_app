package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.files.LargeEncryptedFiles;
import io.github.aborgatin.familyapp.files.LargeEncryptedFiles.Stored;
import io.github.aborgatin.familyapp.links.video.CheckedVideo;
import io.github.aborgatin.familyapp.sync.SyncLock;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

/**
 * The Kept videos of Links (spec #235, ticket #267, ADR-0015): storing one, wherever its file comes
 * from, and reading one. No transaction or lock is open while a file arrives, which can take long:
 * what the video is for is checked before, and again under the lock once it is stored. A file that
 * is refused or breaks off, and one whose Link is gone by then, leave nothing.
 */
@Service
public class KeptVideos {

  private static final Logger log = LoggerFactory.getLogger(KeptVideos.class);

  /** Uploads at once: each holds some 20 MB, the store's part twice and two chunks. */
  static final int MAX_UPLOADS = 3;

  /** Of them one Member's, their phones' too: however slow, they never keep out the others. */
  static final int MAX_UPLOADS_OF_ONE = MAX_UPLOADS - 1;

  /** How long one upload may take: the largest file in a fifth of it over a slow line. */
  static final Duration UPLOAD_LIMIT = Duration.ofHours(3);

  /** What finishing an upload after its last byte takes at most. */
  private static final Duration FINISHING = Duration.ofHours(1);

  private final LinkService linkService;
  private final LinkRepository links;
  private final FolderRepository folders;
  private final UnusedVideos unused;
  private final LargeEncryptedFiles files;
  private final SyncLock lock;
  private final TransactionTemplate transaction;
  private final Clock clock;
  private final long maxBytes;

  /** Whose uploads are running, each Member as many times as they have some. */
  private final List<UUID> uploading = new ArrayList<>();

  KeptVideos(
      LinkService linkService,
      LinkRepository links,
      FolderRepository folders,
      UnusedVideos unused,
      LargeEncryptedFiles files,
      SyncLock lock,
      TransactionTemplate transaction,
      Clock clock,
      @Value("${links.videos.max-size}") DataSize maxSize) {
    this.linkService = linkService;
    this.links = links;
    this.folders = folders;
    this.unused = unused;
    this.files = files;
    this.lock = lock;
    this.transaction = transaction;
    this.clock = clock;
    this.maxBytes = maxSize.toBytes();
  }

  /** The largest file taken, in bytes. */
  public long maxBytes() {
    return maxBytes;
  }

  /**
   * Whether the Member can save a video as this Link now; {@code false} when an earlier try has
   * saved it already. Throws what {@link #saveAsLink} would.
   */
  public boolean canSaveAsLink(UUID memberId, NewVideoLink link) {
    return Boolean.TRUE.equals(
        transaction.execute(status -> linkService.canSaveVideo(link, memberId)));
  }

  /**
   * Saves the file as a new Link without an address, the Member's own. {@code link} is asked once
   * the file has arrived, inside the transaction and under the lock.
   */
  public void saveAsLink(UUID memberId, InputStream file, Supplier<NewVideoLink> link)
      throws IOException {
    store(memberId, file, video -> linkService.saveVideo(link.get(), memberId, video));
  }

  /** Puts the file on a Link the Member sees that has no video. */
  void addTo(UUID linkId, UUID memberId, InputStream file) throws IOException {
    transaction.executeWithoutResult(status -> linkService.withoutVideo(linkId, memberId));
    store(
        memberId,
        file,
        video -> {
          linkService.addVideo(linkId, memberId, video);
          return true;
        });
  }

  /**
   * The one way a video comes into the app: checks and encrypts the file as it arrives, then has
   * {@code use} give it to a Link, in a transaction under the lock. When {@code use} doesn't want
   * it ({@code false}) or anything fails, the video is deleted. {@code link.video_busy} when too
   * many files arrive already, of this Member's or of all.
   */
  void store(UUID memberId, InputStream file, Predicate<KeptVideo> use) throws IOException {
    begin(memberId);
    try {
      UUID videoId = UUID.randomUUID();
      Instant deadline = clock.instant().plus(UPLOAD_LIMIT);
      unused.uploading(videoId, deadline.plus(FINISHING));
      boolean used = false;
      try {
        CheckedVideo checked = new CheckedVideo(file, maxBytes, clock, deadline);
        Stored stored = files.put(KeptVideo.objectKey(videoId), checked);
        KeptVideo video =
            new KeptVideo(videoId, stored.size(), stored.chunkSize(), checked.contentType());
        used =
            Boolean.TRUE.equals(
                transaction.execute(
                    status -> {
                      lock.lock();
                      if (!use.test(video)) {
                        return false;
                      }
                      unused.used(videoId);
                      return true;
                    }));
      } finally {
        if (!used) {
          unused.add(videoId);
        }
      }
    } finally {
      end(memberId);
    }
  }

  private void begin(UUID memberId) {
    synchronized (uploading) {
      if (uploading.size() == MAX_UPLOADS
          || Collections.frequency(uploading, memberId) == MAX_UPLOADS_OF_ONE) {
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "link.video_busy");
      }
      uploading.add(memberId);
    }
  }

  private void end(UUID memberId) {
    synchronized (uploading) {
      uploading.remove(memberId);
    }
  }

  /** The video, when the Member sees its Link; {@code link.video_not_found} otherwise. */
  KeptVideo visible(UUID videoId, UUID memberId) {
    return links
        .findByVideoId(videoId)
        .filter(
            link ->
                folders
                    .findById(link.folderId())
                    .filter(folder -> folder.visibleTo(memberId))
                    .isPresent())
        .map(Link::video)
        .orElseThrow(() -> notFound(videoId));
  }

  /**
   * The video's bytes from {@code from}, {@code length} of them, fetched as they are read; {@code
   * link.video_not_found} when the store has lost or changed the first of them.
   */
  InputStream read(KeptVideo video, long from, long length) {
    try {
      Optional<InputStream> bytes =
          files.open(KeptVideo.objectKey(video.id()), video.stored(), from, length);
      return bytes.orElseThrow(() -> notFound(video.id()));
    } catch (IOException e) {
      log.warn("The video {} can't be read", video.id(), e);
      throw notFound(video.id());
    }
  }

  private static ApiException notFound(UUID videoId) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "link.video_not_found", Map.of("videoId", videoId.toString()));
  }
}
