package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Kept videos over a real connection (ticket #267), where the servlet container reads the body: a
 * file over the Documents' 20 MB is taken, encrypted as it arrives and never on the disk; a client
 * that stops halfway leaves nothing; a video that breaks while it plays ends the connection. The
 * rest: {@link LinkVideosTest}.
 */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "links.videos.max-size=30MB")
@Import({PostgresTestcontainer.class, InMemoryLargeFileStore.Config.class})
class LinkVideosOverHttpTest {

  private static final String VIDEOS = "/api/links/videos";
  private static final int MB = 1024 * 1024;
  private static final Path MULTIPART_FOLDER = temporaryFolder();

  @DynamicPropertySource
  static void multipartFolder(DynamicPropertyRegistry registry) {
    registry.add("spring.servlet.multipart.location", MULTIPART_FOLDER::toString);
  }

  @Autowired ConfigurableApplicationContext app;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryLargeFileStore files;

  private HttpDevice anna;
  private final UUID folder = UUID.randomUUID();
  private final UUID video = UUID.randomUUID();

  @BeforeEach
  void annaIsLoggedIn() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    anna = new HttpDevice().at(app);
    anna.send("GET", "/api/auth/session", null);
    anna.send(
        "POST",
        "/api/auth/bootstrap",
        """
        {"email":"anna@example.com","password":"secret123","displayName":"Анна",
         "grammaticalGender":"FEMININE"}
        """);
    anna.send("GET", "/api/auth/session", null);
    anna.send(
        "POST",
        "/api/sync/push",
        """
        {"operations":[{"table":"folder","id":"%s","op":"upsert",
          "fields":{"name":"Кино","visibility":"SHARED"}}]}
        """
            .formatted(folder));
  }

  @AfterEach
  void nothingHooked() {
    files.reset();
  }

  @Test
  void aVideoLargerThanAnyDocumentIsEncryptedAsItArrivesAndNeverWrittenPlain() throws Exception {
    byte[] file = VideoFiles.h264(25 * MB);
    List<Path> written = new CopyOnWriteArrayList<>();
    files.whileWriting(() -> written.addAll(filesIn(MULTIPART_FOLDER)));

    HttpResponse<String> response = upload(file);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    assertThat(written).isEmpty();
    String path = playedAt();
    assertThat(anna.getBytes(path, null).body()).isEqualTo(file);
    HttpResponse<byte[]> end = anna.getBytes(path, "bytes=-2093"); // The moov an iPhone asks for.
    assertThat(end.statusCode()).isEqualTo(206);
    assertThat(end.body()).isEqualTo(Arrays.copyOfRange(file, file.length - 2093, file.length));
    assertThat(end.headers().allValues("Content-Encoding")).isEmpty();
    assertThat(end.headers().allValues("Content-Range"))
        .containsExactly(
            "bytes %d-%d/%d".formatted(file.length - 2093, file.length - 1, file.length));
  }

  /** The client is still sending when the server knows: it must get the answer all the same. */
  @Test
  void aRefusalReachesAClientThatIsStillSending() throws Exception {
    byte[] notAVideo = new byte[25 * MB];

    HttpResponse<String> response = upload(notAVideo);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(415);
    assertThat(JsonPath.<String>read(response.body(), "$.code"))
        .isEqualTo("link.video_unsupported");
    HttpResponse<String> large = upload(VideoFiles.h264(30 * MB));
    assertThat(large.statusCode()).as(large.body()).isEqualTo(413);
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void aClientThatStopsHalfwayLeavesNothing() throws Exception {
    byte[] body = form(VideoFiles.h264(5 * MB));
    AtomicInteger arrived = new AtomicInteger();
    files.whileWriting(arrived::incrementAndGet);
    int port = Integer.parseInt(app.getEnvironment().getProperty("local.server.port"));
    try (Socket phone = new Socket(InetAddress.getLoopbackAddress(), port)) {
      StringBuilder head = new StringBuilder("POST " + VIDEOS + " HTTP/1.1\r\nHost: localhost\r\n");
      anna.writeHeaders()
          .forEach((name, value) -> head.append(name).append(": ").append(value).append("\r\n"));
      head.append("Content-Type: ").append(VideoFiles.FORM).append("\r\n");
      head.append("Content-Length: ").append(body.length).append("\r\n\r\n");
      OutputStream out = phone.getOutputStream();
      out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
      out.write(body, 0, 3 * MB);
      out.flush();
      LockWaits.waitUntil(() -> arrived.get() > 0);
      assertThat(unused()).isEqualTo(1);
    }

    LockWaits.waitUntil(() -> unused() == 0);
    assertThat(files.keys()).isEmpty();
    assertThat(anna.send("GET", "/api/sync/pull?since=0", null).body())
        .doesNotContain(video.toString());
  }

  /** The app sends one; a stranger's could go on for ever, holding a place among the uploads. */
  @Test
  void aSecondFileIsRefusedWithoutBeingRead() throws Exception {
    byte[] two =
        VideoFiles.joined(
            VideoFiles.fields(fields(video)),
            VideoFiles.filePart(VideoFiles.H264),
            VideoFiles.filePart(VideoFiles.H264),
            VideoFiles.end());

    HttpResponse<String> response = send(anna, two);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    LockWaits.waitUntil(() -> unused() == 0);
    assertThat(files.keys()).isEmpty();
  }

  /** Each upload holds memory: a fourth at once is asked to come later, and then taken. */
  @Test
  void onlySoManyUploadsRunAtOnceAndOneMembersLeaveRoomForAnothers() throws Exception {
    HttpDevice boris = boris();
    CountDownLatch go = new CountDownLatch(1);
    CountDownLatch running = new CountDownLatch(KeptVideos.MAX_UPLOADS);
    files.whileWriting(
        () -> {
          running.countDown();
          try {
            go.await(30, TimeUnit.SECONDS); // One too many taken would wait for ever.
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
    List<Thread> uploads = new ArrayList<>();
    List<Integer> answers = new CopyOnWriteArrayList<>();
    for (int i = 0; i < KeptVideos.MAX_UPLOADS; i++) {
      if (i == KeptVideos.MAX_UPLOADS_OF_ONE) {
        LockWaits.waitUntil(() -> running.getCount() == 1);
        HttpResponse<String> annasNext = upload(VideoFiles.H264);
        assertThat(annasNext.statusCode()).isEqualTo(503);
        assertThat(JsonPath.<String>read(annasNext.body(), "$.code")).isEqualTo("link.video_busy");
      }
      HttpDevice device = i < KeptVideos.MAX_UPLOADS_OF_ONE ? anna : boris;
      byte[] body = VideoFiles.form(fields(UUID.randomUUID()), VideoFiles.H264);
      uploads.add(
          Thread.ofVirtual()
              .start(
                  () -> {
                    try {
                      answers.add(send(device, body).statusCode());
                    } catch (IOException | InterruptedException e) {
                      answers.add(0);
                    }
                  }));
    }
    running.await();

    HttpResponse<String> fourth = send(boris, form(VideoFiles.H264));

    assertThat(fourth.statusCode()).isEqualTo(503);
    assertThat(JsonPath.<String>read(fourth.body(), "$.code")).isEqualTo("link.video_busy");
    go.countDown();
    for (Thread upload : uploads) {
      upload.join();
    }
    assertThat(answers).containsExactly(201, 201, 201);
    assertThat(upload(VideoFiles.H264).statusCode()).isEqualTo(201);
  }

  /** At once: a player left waiting would hang until the connection's timeout, a minute. */
  @Test
  @Timeout(20)
  void aVideoThatBreaksWhileItPlaysEndsTheConnection() throws Exception {
    upload(VideoFiles.h264(3 * MB));
    String path = playedAt();
    String key = files.keys().iterator().next();
    byte[] object = files.object(key).orElseThrow();
    object[2 * MB] ^= 1;
    files.replace(key, object);

    assertThatIOException().isThrownBy(() -> anna.getBytes(path, null));

    assertThat(anna.getBytes(path, "bytes=0-1").statusCode()).isEqualTo(206);
  }

  private int unused() {
    return jdbc.queryForObject("SELECT count(*) FROM unused_video", Integer.class);
  }

  /** The address the one video there is plays at. */
  private String playedAt() {
    return VIDEOS + "/" + files.keys().iterator().next().substring("links/".length());
  }

  private HttpResponse<String> upload(byte[] file) throws Exception {
    return send(anna, form(file));
  }

  private byte[] form(byte[] file) {
    return VideoFiles.form(fields(video), file);
  }

  private Map<String, String> fields(UUID linkId) {
    return Map.of("linkId", linkId.toString(), "folderId", folder.toString());
  }

  private HttpDevice boris() throws Exception {
    FreshInstallation.addMember(jdbc, "boris@example.com", "boris-pass", "Борис", "MASCULINE");
    HttpDevice boris = new HttpDevice().at(app);
    boris.send("GET", "/api/auth/session", null);
    boris.send(
        "POST", "/api/auth/login", "{\"email\":\"boris@example.com\",\"password\":\"boris-pass\"}");
    boris.send("GET", "/api/auth/session", null);
    return boris;
  }

  private static HttpResponse<String> send(HttpDevice device, byte[] body)
      throws IOException, InterruptedException {
    return device.send("POST", VIDEOS, VideoFiles.FORM, BodyPublishers.ofByteArray(body));
  }

  private static List<Path> filesIn(Path folder) {
    try (Stream<Path> found = Files.walk(folder)) {
      return found.filter(Files::isRegularFile).toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Path temporaryFolder() {
    try {
      Path folder = Files.createTempDirectory("family-app-videos");
      folder.toFile().deleteOnExit();
      return folder;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
