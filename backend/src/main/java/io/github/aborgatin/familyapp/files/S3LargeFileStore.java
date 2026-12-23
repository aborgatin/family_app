package io.github.aborgatin.familyapp.files;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * The large files of production (ADR-0015): a bucket of their own in Cloudflare R2, written by
 * multipart uploads of {@link #PART_BYTES} parts and read by ranged {@code GET}s. R2 wants every
 * part but the last to have the same size, so each is filled before it is sent: that one part is
 * all that is held of the object.
 */
final class S3LargeFileStore implements LargeFileStore, AutoCloseable {

  /** At least 5 MiB (S3's rule); 10,000 parts at most make 80 GB. */
  static final int PART_BYTES = 8 * 1024 * 1024;

  private static final Logger log = LoggerFactory.getLogger(S3LargeFileStore.class);
  private static final int RANGE_NOT_SATISFIABLE = 416;

  private final S3Client s3;
  private final String bucket;

  /** A store in the bucket, whose every value is set. */
  S3LargeFileStore(Bucket bucket) {
    this.bucket = Objects.requireNonNull(bucket.name());
    // GCM checks every byte already, and R2 doesn't take every checksum the SDK adds to parts.
    this.s3 =
        bucket
            .client()
            .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
            .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
            .build();
  }

  @Override
  public Writing write(String key) {
    return new MultipartUpload(
        key, s3.createMultipartUpload(request -> request.bucket(bucket).key(key)).uploadId());
  }

  @Override
  public Optional<byte[]> read(String key, long from, int length) {
    try {
      return Optional.of(
          s3.getObjectAsBytes(
                  request ->
                      request
                          .bucket(bucket)
                          .key(key)
                          .range("bytes=" + from + "-" + (from + length - 1)))
              .asByteArray());
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    } catch (S3Exception e) {
      if (e.statusCode() == RANGE_NOT_SATISFIABLE) {
        return Optional.of(new byte[0]);
      }
      throw e;
    }
  }

  @Override
  public void delete(String key) {
    s3
        .listMultipartUploadsPaginator(request -> request.bucket(bucket).prefix(key))
        .uploads()
        .stream()
        .filter(upload -> upload.key().equals(key))
        .forEach(upload -> abort(key, upload.uploadId()));
    s3.deleteObject(request -> request.bucket(bucket).key(key));
  }

  @Override
  public void close() {
    s3.close();
  }

  private void abort(String key, String uploadId) {
    s3.abortMultipartUpload(request -> request.bucket(bucket).key(key).uploadId(uploadId));
  }

  private final class MultipartUpload implements Writing {

    private final String key;
    private final String uploadId;
    private final List<CompletedPart> parts = new ArrayList<>();
    private final byte[] part = new byte[PART_BYTES];
    private int filled;
    private boolean finished;

    MultipartUpload(String key, String uploadId) {
      this.key = key;
      this.uploadId = uploadId;
    }

    @Override
    public void write(byte[] bytes) {
      int taken = 0;
      while (taken < bytes.length) {
        if (filled == PART_BYTES) {
          sendPart();
        }
        int fits = Math.min(bytes.length - taken, PART_BYTES - filled);
        System.arraycopy(bytes, taken, part, filled, fits);
        filled += fits;
        taken += fits;
      }
    }

    @Override
    public void finish() {
      sendPart();
      s3.completeMultipartUpload(
          request ->
              request
                  .bucket(bucket)
                  .key(key)
                  .uploadId(uploadId)
                  .multipartUpload(upload -> upload.parts(parts)));
      finished = true;
    }

    @Override
    public void close() {
      if (finished) {
        return;
      }
      try {
        abort(key, uploadId);
      } catch (AwsServiceException e) {
        log.warn("Could not abort the upload of {}; its parts go with a later delete", key, e);
      }
    }

    private void sendPart() {
      int number = parts.size() + 1;
      byte[] sent = part;
      if (filled < PART_BYTES) {
        sent = Arrays.copyOf(part, filled);
      }
      RequestBody body = RequestBody.fromBytes(sent);
      String tag =
          s3.uploadPart(
                  request -> request.bucket(bucket).key(key).uploadId(uploadId).partNumber(number),
                  body)
              .eTag();
      parts.add(CompletedPart.builder().partNumber(number).eTag(tag).build());
      filled = 0;
    }
  }
}
