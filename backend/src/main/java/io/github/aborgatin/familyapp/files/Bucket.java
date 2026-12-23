package io.github.aborgatin.familyapp.files;

import java.net.URI;
import java.util.Objects;
import org.springframework.lang.Nullable;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

/**
 * A bucket of an S3-compatible service and the API token for it. Nullable as bound; the bucket of a
 * {@link StoreSettings} has every value.
 *
 * @param endpoint the service's S3 API URL, without the bucket (R2: {@code https://<account
 *     id>.r2.cloudflarestorage.com})
 * @param name the bucket's name
 */
record Bucket(
    @Nullable String endpoint,
    @Nullable String name,
    @Nullable String accessKeyId,
    @Nullable String secretAccessKey) {

  /**
   * A client for the bucket, every value set: path-style addressing and region {@code auto}, as
   * Cloudflare R2 needs. Nothing is sent until its first call.
   */
  S3ClientBuilder client() {
    return S3Client.builder()
        .endpointOverride(URI.create(Objects.requireNonNull(endpoint)))
        .region(Region.of("auto"))
        .forcePathStyle(true)
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(
                    Objects.requireNonNull(accessKeyId), Objects.requireNonNull(secretAccessKey))))
        .httpClientBuilder(UrlConnectionHttpClient.builder());
  }

  /** The bucket and its endpoint, for the log; never the keys. */
  @Override
  public String toString() {
    return name + " at " + endpoint;
  }
}
