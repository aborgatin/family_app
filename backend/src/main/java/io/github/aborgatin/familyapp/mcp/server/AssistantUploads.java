package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Members;
import io.github.aborgatin.familyapp.mcp.imports.ImportKey;
import io.github.aborgatin.familyapp.mcp.oauth.AssistantsIssuer;
import io.github.aborgatin.familyapp.mcp.oauth.CallingAssistant;
import io.github.aborgatin.familyapp.mcp.server.AssistantWrites.Target;
import io.github.aborgatin.familyapp.medical.DocumentUploads;
import io.github.aborgatin.familyapp.medical.MedicalCards;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An Assistant's Document upload in two steps (spec #167 "Upload in two steps"; ticket #180): no
 * base64, since a model can't send a file's bytes in a tool call. {@code start_upload} checks the
 * file the Assistant means to send and answers a one-time URL, valid {@link #VALID_FOR}, bound to
 * the Member, the Assistant, the card and the {@code importId}; the Assistant then sends the file
 * with an HTTP PUT ({@code curl -T}) to it ({@link UploadController}), which stores it by the app's
 * own upload ({@link DocumentUploads}: encrypted, in the file store) and answers the {@code
 * documentId}, for {@code add_note}.
 *
 * <p>The URL's secret is a random token in its path; only its SHA-256 is kept. The first PUT uses
 * it up, whatever comes of it: a used or expired URL is {@code assistant_upload.gone} ({@code
 * 410}), and so is one whose Assistant was disconnected, or whose Member reset their password,
 * before it was used ({@code oauth.ConnectionsEnd} deletes it). The module's daily job deletes
 * expired ones ({@link #prune}).
 */
@Component
public class AssistantUploads {

  /** How long an upload URL is valid. */
  static final Duration VALID_FOR = Duration.ofMinutes(10);

  /** The path of the upload URLs, before the token. */
  static final String PATH = "/api/assistants/uploads/";

  private static final int TOKEN_BYTES = 32;
  private static final int MAX_FILE_NAME = 255;

  private final Members members;
  private final Children children;
  private final MedicalCards cards;
  private final DocumentUploads documents;
  private final AssistantWrites writes;
  private final AssistantsIssuer issuer;
  private final AppUrls urls;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transaction;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  AssistantUploads(
      Members members,
      Children children,
      MedicalCards cards,
      DocumentUploads documents,
      AssistantWrites writes,
      AssistantsIssuer issuer,
      AppUrls urls,
      JdbcTemplate jdbc,
      TransactionTemplate transaction,
      Clock clock) {
    this.members = members;
    this.children = children;
    this.cards = cards;
    this.documents = documents;
    this.writes = writes;
    this.issuer = issuer;
    this.urls = urls;
    this.jdbc = jdbc;
    this.transaction = transaction;
    this.clock = clock;
  }

  /**
   * {@code start_upload(person, fileName, mimeType, size, importId?)}: a PDF, JPEG or PNG ({@code
   * document.unsupported_type} else) of at most the app's 20 MB ({@code document.too_large} else)
   * for a card the Member sees. Answers the {@code uploadUrl} and when it expires.
   */
  @Transactional
  Map<String, Object> start(ToolArguments arguments) {
    UUID childId = arguments.person("person");
    String fileName = arguments.requiredText("fileName");
    if (fileName.length() > MAX_FILE_NAME) {
      throw ToolArguments.failed("fileName", FieldErrors.VALUE_INVALID, Map.of());
    }
    String mimeType = arguments.requiredText("mimeType").toLowerCase(Locale.ROOT);
    long size = arguments.requiredNumber("size").longValue();
    if (size < 1) {
      throw ToolArguments.failed("size", FieldErrors.VALUE_INVALID, Map.of());
    }
    String importId = arguments.importId("importId");
    UUID memberId = members.current().id();
    cards.history(memberId, childId); // the card is one the Member sees
    if (!DocumentUploads.ASSISTANT_TYPES.contains(mimeType)) {
      throw new ApiException(
          HttpStatus.UNSUPPORTED_MEDIA_TYPE,
          ToolErrors.DOCUMENT_UNSUPPORTED_TYPE,
          Map.of("mimeType", mimeType));
    }
    if (size > documents.maxSize()) {
      throw new ApiException(
          HttpStatus.PAYLOAD_TOO_LARGE,
          ToolErrors.DOCUMENT_TOO_LARGE,
          Map.of("maxSize", documents.maxSize()));
    }
    byte[] secret = new byte[TOKEN_BYTES];
    random.nextBytes(secret);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    Instant expiresAt = clock.instant().plus(VALID_FOR);
    jdbc.update(
        """
        INSERT INTO assistant_upload (token_hash, member_id, assistant, import_id, child_id,
          file_name, mime_type, declared_size, expires_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        hash(token),
        memberId,
        CallingAssistant.current().code(),
        importId,
        childId,
        fileName,
        mimeType,
        size,
        Timestamp.from(expiresAt));
    Map<String, Object> answer = new LinkedHashMap<>();
    answer.put("uploadUrl", issuer.url() + PATH + token);
    answer.put("method", "PUT");
    answer.put("expiresAt", expiresAt.toString());
    answer.put("maxSize", size);
    answer.put("importId", importId);
    return answer;
  }

  /**
   * Deletes the Member's upload URLs not used yet, of one Assistant (its code, {@code CLAUDE};
   * {@code null}: of every Assistant), so a PUT to one is {@code 410}: its connection ended ({@code
   * oauth.ConnectionsEnd}). Needs the caller's transaction.
   */
  public void forgetUnused(UUID memberId, @Nullable String assistant) {
    if (assistant == null) {
      jdbc.update("DELETE FROM assistant_upload WHERE member_id = ? AND used_at IS NULL", memberId);
    } else {
      jdbc.update(
          "DELETE FROM assistant_upload WHERE member_id = ? AND assistant = ? AND used_at IS NULL",
          memberId,
          assistant);
    }
  }

  /**
   * Deletes the upload URLs past their expiry by the app's clock, used or not; the module's daily
   * job calls it.
   */
  @Transactional
  public int prune() {
    return jdbc.update(
        "DELETE FROM assistant_upload WHERE expires_at <= ?", Timestamp.from(clock.instant()));
  }

  /** What {@code start_upload} bound an upload URL to. */
  private record Started(
      UUID memberId,
      String assistant,
      @Nullable String importId,
      @Nullable UUID childId,
      String fileName,
      long declaredSize) {}

  /** A Document an upload stored: its id, title and app screen. */
  record Stored(UUID documentId, String title, String url) {}

  /**
   * The PUT of an upload URL: uses the URL up ({@code assistant_upload.gone} when it is used,
   * expired or unknown), reads at most the declared size ({@code document.too_large} beyond it, or
   * beyond 20 MB), and stores the file as a Document on the card, dated today, titled after the
   * file's name without its extension; in an import, the Document is one of its records and the
   * import's log row counts it, else it is a log row of its own.
   */
  Stored receive(String token, InputStream body) {
    Started started =
        transaction.execute(status -> useUp(token).orElseThrow(AssistantUploads::gone));
    long limit = Math.min(started.declaredSize(), documents.maxSize());
    byte[] file = read(body, limit);
    String title = titleOf(started.fileName());
    UUID id = UUID.randomUUID();
    DocumentUploads.Uploaded uploaded =
        documents.upload(
            started.memberId(),
            started.childId(),
            id,
            title,
            InstallationTime.now(clock).toLocalDate(),
            file);
    String url = urls.document(started.childId(), id);
    transaction.executeWithoutResult(status -> logged(token, started, uploaded, title, url));
    return new Stored(id, title, url);
  }

  /** The upload URL's binding, now used; empty when it is used, expired or unknown. */
  private Optional<Started> useUp(String token) {
    Timestamp now = Timestamp.from(clock.instant());
    return jdbc
        .query(
            """
            UPDATE assistant_upload SET used_at = ?
            WHERE token_hash = ? AND used_at IS NULL AND expires_at > ?
            RETURNING member_id, assistant, import_id, child_id, file_name, declared_size
            """,
            (row, index) ->
                new Started(
                    row.getObject("member_id", UUID.class),
                    row.getString("assistant"),
                    row.getString("import_id"),
                    row.getObject("child_id", UUID.class),
                    row.getString("file_name"),
                    row.getLong("declared_size")),
            now,
            hash(token),
            now)
        .stream()
        .findFirst();
  }

  private void logged(
      String token, Started started, DocumentUploads.Uploaded uploaded, String title, String url) {
    jdbc.update(
        "UPDATE assistant_upload SET document_id = ? WHERE token_hash = ?",
        uploaded.id(),
        hash(token));
    if (started.importId() != null) {
      writes.logImport(
          new ImportKey(started.memberId(), started.assistant(), started.importId()),
          List.of(MedicalRecordKind.DOCUMENT.imported(uploaded.id(), uploaded.version())),
          "start_upload",
          Summaries::imported,
          url);
    } else {
      writes.log(
          started.memberId(),
          started.assistant(),
          "start_upload",
          Summaries.uploaded(title, childName(started.childId())),
          Target.document(uploaded.id()),
          url);
    }
  }

  @Nullable
  private String childName(@Nullable UUID childId) {
    return childId == null ? null : children.name(childId).orElse(null);
  }

  /**
   * The body, at most {@code limit} bytes: one more is {@code document.too_large}, whatever the
   * request's {@code Content-Length} said.
   */
  private static byte[] read(InputStream body, long limit) {
    try {
      byte[] file = body.readNBytes((int) limit + 1);
      if (file.length > limit) {
        throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ToolErrors.DOCUMENT_TOO_LARGE);
      }
      return file;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** A file's name without its extension, as the web app titles a Document («Анализ крови»). */
  static String titleOf(String fileName) {
    int dot = fileName.lastIndexOf('.');
    return dot > 0 ? fileName.substring(0, dot) : fileName;
  }

  private static ApiException gone() {
    return new ApiException(HttpStatus.GONE, ToolErrors.UPLOAD_GONE);
  }

  private static byte[] hash(String token) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
