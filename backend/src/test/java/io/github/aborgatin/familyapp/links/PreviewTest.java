package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import io.github.aborgatin.familyapp.links.preview.FakeInternet;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;

/**
 * What the tests of a Link's preview and of its Kept page share (tickets #263, #308): the app
 * reading made-up sites ({@link FakeInternet}), Anna and Boris with the Shared Folder «Кино»,
 * Anna's Private one, and Links saved and looked at through the sync.
 */
@SpringBootTest(properties = {"links.previews.enabled=true", "links.previews.time-limit=3s"})
@AutoConfigureMockMvc
@Import({
  PostgresTestcontainer.class,
  InMemoryFileStore.Config.class,
  FakeInternet.Config.class,
  TestClock.Config.class,
  PreviewTest.AddedLinks.class
})
abstract class PreviewTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryFileStore files;
  @Autowired FakeInternet internet;
  @Autowired TestClock clock;
  @Autowired AddedLinks added;

  Browser anna;
  Browser boris;
  final UUID cinema = UUID.randomUUID();
  final UUID annasOwn = UUID.randomUUID();
  final UUID film = UUID.randomUUID();

  /** Every {@link LinkAdded} of the app, whichever thread published it. */
  @TestConfiguration(proxyBeanMethods = false)
  static class AddedLinks {

    final List<LinkAdded> events = new CopyOnWriteArrayList<>();

    @EventListener
    void on(LinkAdded event) {
      events.add(event);
    }
  }

  @BeforeEach
  void foldersAndSites() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    internet.reset();
    clock.set(Instant.parse("2026-12-22T10:00:00Z"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    pushApplied(anna, folder(cinema, "Кино", "SHARED"), folder(annasOwn, "Анино", "PRIVATE"));
    added.events.clear();
  }

  /** Saves the Link «film» of Anna's with this address into «Кино». */
  void save(String address) throws Exception {
    pushApplied(anna, link(film, cinema, address));
  }

  /** The field of the Link as a device pulls it. */
  @Nullable
  Object field(UUID link, String name) {
    return field(boris, link, name);
  }

  /** The field of the Link as this device pulls it. */
  @Nullable
  static Object field(Browser device, UUID link, String name) {
    try {
      return SyncRequests.fields(device, "link", link).get(name);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** The Kept page of the Link as the device pulls it; {@code null} without one. */
  @Nullable
  static Map<String, Object> kept(Browser device, UUID link) {
    return keptRow(device, link).map(SyncRequests::fieldsOf).orElse(null);
  }

  /** The id of the Link's Kept page, which there is. */
  static UUID keptPageId(Browser device, UUID link) {
    return UUID.fromString((String) keptRow(device, link).orElseThrow().get("id"));
  }

  private static Optional<Map<String, Object>> keptRow(Browser device, UUID link) {
    try {
      return SyncRequests.changes(device, "kept_page").stream()
          .filter(row -> link.toString().equals(SyncRequests.fieldsOf(row).get("linkId")))
          .findFirst();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** The address of a made-up picture, which the site answers with this file. */
  String at(String name, byte[] file) {
    String address = "http://pictures.example/" + name + ".jpg?e=1";
    internet.answers(address, 200, "image/jpeg", file);
    return address;
  }

  /** The address of a made-up picture of this size: the size tells which one it is. */
  String pictureAt(int width, int height) {
    return at(width + "x" + height, Photos.jpeg(width, height));
  }

  /** The posts of a Kept page, in order. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON objects as Maps.
  static List<Map<String, Object>> parts(Map<String, Object> kept) {
    return (List<Map<String, Object>>) kept.get("parts");
  }

  /** What each post of the Kept page of «film» shows, in order. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON objects as Maps.
  List<List<Map<String, Object>>> media() {
    return parts(kept(boris, film)).stream()
        .map(part -> (List<Map<String, Object>>) part.getOrDefault("media", List.of()))
        .toList();
  }

  /** {@link #media}, each as «PICTURE 300×200». */
  List<List<String>> sizes() {
    return media().stream()
        .map(
            post ->
                post.stream()
                    .map(one -> one.get("kind") + " " + one.get("width") + "×" + one.get("height"))
                    .toList())
        .toList();
  }

  /** The Kept page of «film», once there is one. */
  Map<String, Object> awaitKept() throws Exception {
    LockWaits.waitUntil(() -> kept(boris, film) != null);
    return kept(boris, film);
  }

  /** Waits until the devices get this title of the page of «film». */
  void awaitTitle(String title) throws Exception {
    LockWaits.waitUntil(() -> title.equals(field(film, "pageTitle")));
  }

  /**
   * Waits until every Link saved before now was tried: they are read one at a time, in the order
   * they were saved, so one saved a moment later is read last.
   */
  void previewsRead() throws Exception {
    clock.later(Duration.ofSeconds(1));
    markerRead(anna, internet, cinema);
  }

  /** Saves one more Link into the Folder and waits until its page is read. */
  static void markerRead(Browser device, FakeInternet internet, UUID folder) throws Exception {
    UUID marker = UUID.randomUUID();
    String address = "http://marker.example/" + marker;
    internet.page(address, "<title>Read last</title>");
    pushApplied(device, link(marker, folder, address));
    LockWaits.waitUntil(() -> "Read last".equals(field(device, marker, "pageTitle")));
  }

  /** How getting the Kept page of «film» goes. */
  @Nullable
  Object state() {
    return field(film, "pageState");
  }

  void awaitState(@Nullable String state) throws Exception {
    LockWaits.waitUntil(() -> Objects.equals(state(), state));
  }

  /** The Member of the device asks for the Link's page to be kept, or got again. */
  static void ask(Browser device, UUID link, int status) throws Exception {
    device
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(link))
        .andExpect(status().is(status));
  }

  /** The page of «film» is asked for again, and after the last try getting it has failed. */
  void triedInVainToTheEnd() throws Exception {
    everyTry("SAVING", "FAILED");
    assertThat(kept(boris, film)).isNull();
  }

  /** The server's tries of the page of «film», and what the Link says until the last and after. */
  void everyTry(@Nullable String meanwhile, @Nullable String after) throws Exception {
    pagesRead();
    assertThat(state()).isEqualTo(meanwhile);
    clock.later(Duration.ofMinutes(1));
    pagesRead();
    assertThat(state()).isEqualTo(meanwhile);
    clock.later(Duration.ofHours(1));
    pagesRead();
    assertThat(state()).isEqualTo(after);
  }

  /**
   * «film» has a Kept page of these posts. Its row says so too: a post that is there, whatever is
   * still to be read of it.
   */
  void assertKept(boolean incomplete, String... texts) throws Exception {
    assertThat(kept(boris, film)).containsEntry("parts", KeptPageRows.posts(texts));
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("pageState", null)
        .containsEntry("keptPosts", texts.length)
        .containsEntry("keptIncomplete", incomplete);
  }

  /**
   * Waits until every page due by now was read for its Kept page: they are read one at a time, the
   * longest due first, so one that becomes due now is read last.
   */
  void pagesRead() throws Exception {
    pagesRead(cinema);
  }

  /** {@link #pagesRead()}, told by a Link saved into this Folder. */
  void pagesRead(UUID folder) throws Exception {
    clock.later(Duration.ofSeconds(1));
    markerKept(anna, internet, folder, ++markers);
  }

  /**
   * Saves one more Link, to the post of this number, into the Folder and waits until it is kept.
   */
  static void markerKept(Browser device, FakeInternet internet, UUID folder, int post)
      throws Exception {
    UUID marker = UUID.randomUUID();
    String address = ThreadsPage.address("marker.example", post);
    internet.page(address, ThreadsPage.at("marker.example", post, "Last").html());
    pushApplied(device, link(marker, folder, address));
    LockWaits.waitUntil(() -> field(device, marker, "keptPosts") != null);
  }

  /** {@link #pagesRead()} after an hour, and so on: each time every try is due that is left. */
  void pagesReadHourly(int times) throws Exception {
    for (int i = 0; i < times; i++) {
      clock.later(Duration.ofHours(1));
      pagesRead();
    }
  }

  private int markers = 100;

  /** The status a Member's device gets for the picture. */
  int statusOf(Browser device, Object pictureId) throws Exception {
    return device.get("/api/links/pictures/" + pictureId).andReturn().getResponse().getStatus();
  }
}
