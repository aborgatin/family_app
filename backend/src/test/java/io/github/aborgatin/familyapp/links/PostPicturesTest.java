package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.folderVisibility;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.move;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.ThreadsPage.picture;
import static io.github.aborgatin.familyapp.links.ThreadsPage.video;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The pictures of a Link's Kept page (spec #305, ticket #310): got with the Threads post, kept
 * encrypted in the Documents' store, served to who sees the Link, and gone with the Kept page.
 */
class PostPicturesTest extends PreviewTest {

  static final String POST = ThreadsPage.address("olga.hike", 1);

  /** The address of a made-up picture, which the site answers with this file. */
  String at(String name, byte[] file) {
    String address = "http://pictures.example/" + name + ".jpg?e=1";
    internet.answers(address, 200, "image/jpeg", file);
    return address;
  }

  /** A picture of this size: the size tells which one it is. */
  String sized(int width, int height) {
    return picture(at(width + "x" + height, Photos.jpeg(width, height)));
  }

  void saved(ThreadsPage page) throws Exception {
    internet.page(POST, page.html());
    save(POST);
    LockWaits.waitUntil(() -> kept(boris, film) != null);
  }

  /** What each post of «film» shows, in order. */
  @SuppressWarnings("unchecked")
  List<List<Map<String, Object>>> media() {
    return ((List<Map<String, Object>>) kept(boris, film).get("parts"))
        .stream()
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

  List<String> pictureIds() {
    return media().stream()
        .flatMap(List::stream)
        .map(one -> (String) one.get("pictureId"))
        .toList();
  }

  static MockHttpServletResponse get(Browser device, String pictureId) throws Exception {
    return device.get("/api/links/kept-pages/pictures/" + pictureId).andReturn().getResponse();
  }

  Set<String> stored() {
    return files.keys();
  }

  void awaitStored(List<String> pictureIds) throws Exception {
    Set<String> keys = Set.copyOf(pictureIds.stream().map(id -> "post-pictures/" + id).toList());
    LockWaits.waitUntil(() -> stored().equals(keys));
  }

  @Test
  void everyPictureIsKeptInOrderWithItsPost() throws Exception {
    saved(
        ThreadsPage.of("olga.hike", "Аптечка", "1/ Пластыри", "2/ Градусник")
            .shows(1, sized(300, 200), sized(200, 300), sized(100, 100))
            .shows(3, sized(400, 100)));

    assertThat(sizes())
        .containsExactly(
            List.of("PICTURE 300×200", "PICTURE 200×300", "PICTURE 100×100"),
            List.of(),
            List.of("PICTURE 400×100"));
    assertThat(media().get(0).get(0)).containsOnlyKeys("kind", "pictureId", "width", "height");
    assertThat(field(film, "keptPosts")).isEqualTo(3);
    assertThat(field(film, "keptPictures")).isEqualTo(4);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    for (Map<String, Object> one : media().get(0)) {
      BufferedImage served =
          Photos.read(get(boris, (String) one.get("pictureId")).getContentAsByteArray());
      assertThat(served.getWidth()).isEqualTo(one.get("width"));
      assertThat(served.getHeight()).isEqualTo(one.get("height"));
    }
  }

  @Test
  void aThreadSavedFromItsMiddleHasThePicturesOfEveryPost() throws Exception {
    String[] texts = {"Аптечка", "1/ Пластыри", "2/ Градусник"};
    internet.page(
        POST,
        ThreadsPage.within("olga.hike", 1, texts)
            .shows(1, sized(300, 200))
            .shows(2, sized(200, 300))
            .shows(3, sized(400, 100))
            .html());
    String middle = ThreadsPage.address("olga.hike", 2);
    internet.page(middle, ThreadsPage.within("olga.hike", 2, texts).html());

    save(middle);
    LockWaits.waitUntil(() -> kept(boris, film) != null);

    assertThat(sizes())
        .containsExactly(
            List.of("PICTURE 300×200"), List.of("PICTURE 200×300"), List.of("PICTURE 400×100"));
  }

  @Test
  void aPostWithoutTextKeepsItsPictures() throws Exception {
    saved(ThreadsPage.of("olga.hike", "").shows(1, sized(300, 200), sized(200, 300)));

    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200", "PICTURE 200×300"));
    assertThat(field(film, "keptPictures")).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource({"2000,1000,1600,800", "1000,2400,667,1600", "1600,1200,1600,1200", "120,80,120,80"})
  void aPictureIsMadeAtMost1600PixelsLongAndNeverLarger(
      int width, int height, int madeWidth, int madeHeight) throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(width, height)));

    assertThat(sizes()).containsExactly(List.of("PICTURE " + madeWidth + "×" + madeHeight));
    BufferedImage served = Photos.read(get(boris, pictureIds().get(0)).getContentAsByteArray());
    assertThat(served.getWidth()).isEqualTo(madeWidth);
  }

  @Test
  void aPictureIsStoredEncryptedAndServedAsAJpegNoCacheKeeps() throws Exception {
    byte[] png = Photos.plainPng(60, 40);
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, picture(at("a", png))));
    String id = pictureIds().get(0);

    assertThat(stored()).containsExactly("post-pictures/" + id);
    MockHttpServletResponse served = get(boris, id);
    assertThat(served.getStatus()).isEqualTo(200);
    assertThat(served.getContentType()).isEqualTo("image/jpeg");
    assertThat(served.getHeaders("Cache-Control")).containsExactly("no-store");
    assertThat(served.getHeaders("Content-Disposition"))
        .containsExactly("attachment; filename=\"picture.jpg\"");
    assertThat(served.getContentAsByteArray()).startsWith(0xFF, 0xD8, 0xFF);
    byte[] object = files.object("post-pictures/" + id).orElseThrow();
    assertThat(new String(served.getContentAsByteArray(), StandardCharsets.ISO_8859_1))
        .contains("JFIF");
    assertThat(new String(object, StandardCharsets.ISO_8859_1)).doesNotContain("JFIF");
  }

  @Test
  void aPictureIsAskedForByTheAppsOwnNameWithoutALogin() throws Exception {
    List<Map<String, List<String>>> asked = new CopyOnWriteArrayList<>();
    String address = "http://pictures.example/a.jpg?e=1";
    byte[] file = Photos.jpeg(30, 20);
    internet.handles(
        address,
        exchange -> {
          asked.add(Map.copyOf(exchange.getRequestHeaders()));
          exchange.sendResponseHeaders(200, file.length);
          exchange.getResponseBody().write(file);
        });

    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, picture(address)));

    assertThat(asked).hasSize(1);
    assertThat(asked.get(0))
        .containsEntry("User-agent", List.of("FamilyAppLinkPreview/1.0"))
        .containsOnlyKeys("Accept", "Accept-language", "User-agent", "Host", "Connection");
  }

  static Stream<Arguments> notPictures() {
    return Stream.of(
        Arguments.of("no picture", 404, new byte[0]),
        Arguments.of("trouble at the site", 503, new byte[0]),
        Arguments.of("something else", 200, "<html>".getBytes(StandardCharsets.UTF_8)),
        Arguments.of("too many pixels", 200, Photos.plainPng(4000, 3200)),
        Arguments.of("too long a side", 200, Photos.plainPng(20_001, 1)),
        Arguments.of("drawn over and over", 200, Photos.jpegOfScans(100, 100, 201)),
        Arguments.of("too many bytes", 200, new byte[5 * 1024 * 1024 + 1]));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("notPictures")
  void onePictureThatCanNotBeGotLeavesTheOthersAndAnIncompletePage(
      String what, int status, byte[] answer) throws Exception {
    internet.answers("http://pictures.example/no.jpg?e=1", status, "image/jpeg", answer);

    saved(
        ThreadsPage.of("olga.hike", "Раз", "Два")
            .shows(1, sized(300, 200), picture("http://pictures.example/no.jpg?e=1"), sized(30, 20))
            .shows(2, sized(100, 100)));

    assertThat(sizes())
        .containsExactly(List.of("PICTURE 300×200", "PICTURE 30×20"), List.of("PICTURE 100×100"));
    assertThat(field(film, "keptPictures")).isEqualTo(3);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    assertThat(stored()).hasSize(3);
  }

  @Test
  void aPictureInsideTheServersNetworkIsNotAskedFor() throws Exception {
    internet.resolves("inside.example", "10.0.0.5");
    internet.answers("http://inside.example/a.jpg", 200, "image/jpeg", Photos.jpeg(30, 20));

    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, picture("http://inside.example/a.jpg")));

    assertThat(sizes()).containsExactly(List.of());
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    assertThat(internet.connections()).noneMatch(address -> address.startsWith("10."));
  }

  @ParameterizedTest
  @CsvSource({"40,100,false", "41,100,true"})
  void aPageKeepsUpToAHundredPictures(int ofTheSecond, int kept, boolean incomplete)
      throws Exception {
    String tiny = sized(8, 8);

    saved(
        ThreadsPage.of("olga.hike", "Раз", "Два", "Три")
            .shows(1, IntStream.range(0, 60).mapToObj(i -> tiny).toArray(String[]::new))
            .shows(2, IntStream.range(0, ofTheSecond).mapToObj(i -> tiny).toArray(String[]::new)));

    assertThat(media().stream().map(List::size)).containsExactly(60, kept - 60, 0);
    assertThat(field(film, "keptPosts")).isEqualTo(3);
    assertThat(field(film, "keptPictures")).isEqualTo(kept);
    assertThat(field(film, "keptIncomplete")).isEqualTo(incomplete);
  }

  @Test
  void aVideoKeepsItsPlaceWithItsCoverAndIsNoPicture() throws Exception {
    saved(
        ThreadsPage.of("olga.hike", "Раз", "Два")
            .shows(1, sized(300, 200), video(at("cover", Photos.jpeg(90, 160))), sized(100, 100))
            .shows(2, video(at("second", Photos.jpeg(160, 90)))));

    assertThat(sizes())
        .containsExactly(
            List.of("PICTURE 300×200", "VIDEO 90×160", "PICTURE 100×100"), List.of("VIDEO 160×90"));
    assertThat(get(boris, pictureIds().get(1)).getStatus()).isEqualTo(200);
    assertThat(field(film, "keptPictures")).isEqualTo(2);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
  }

  @Test
  void aVideoWhoseCoverCanNotBeGotKeepsItsPlace() throws Exception {
    saved(
        ThreadsPage.of("olga.hike", "Раз", "Два")
            .shows(1, video("http://pictures.example/gone.jpg?e=1"), sized(300, 200))
            .shows(2, ThreadsPage.videoAlone()));

    assertThat(sizes())
        .containsExactly(List.of("VIDEO null×null", "PICTURE 300×200"), List.of("VIDEO null×null"));
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  @Test
  void aPictureIsServedOnlyToWhoSeesItsLink() throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200)));
    String id = pictureIds().get(0);
    assertThat(get(boris, id).getStatus()).isEqualTo(200);

    pushApplied(anna, move(film, annasOwn));
    assertThat(get(boris, id).getStatus()).isEqualTo(404);
    assertThat(get(boris, id).getContentAsString()).contains("link.picture_not_found");
    assertThat(get(anna, id).getStatus()).isEqualTo(200);

    pushApplied(anna, move(film, cinema), folderVisibility(cinema, "PRIVATE"));
    assertThat(get(boris, id).getStatus()).isEqualTo(404);
    assertThat(get(anna, id).getStatus()).isEqualTo(200);
    assertThat(get(anna, UUID.randomUUID().toString()).getStatus()).isEqualTo(404);
    assertThat(get(new Browser(mvc), id).getStatus()).isEqualTo(401);
  }

  @ParameterizedTest
  @ValueSource(strings = {"link", "folder", "kept_page"})
  void thePicturesGoWithTheLinkItsFolderAndTheKeptPage(String deleted) throws Exception {
    UUID own = UUID.randomUUID();
    String other = ThreadsPage.address("olga.hike", 5);
    internet.page(other, ThreadsPage.at("olga.hike", 5, "Другой").shows(5, sized(50, 40)).html());
    pushApplied(anna, link(own, annasOwn, other));
    LockWaits.waitUntil(() -> kept(anna, own) != null);
    Set<String> others = stored();
    saved(
        ThreadsPage.of("olga.hike", "Раз", "Два").shows(1, sized(300, 200)).shows(2, sized(9, 9)));
    String id = pictureIds().get(0);
    assertThat(stored()).hasSize(3);

    UUID target =
        switch (deleted) {
          case "link" -> film;
          case "folder" -> cinema;
          default -> keptPageId(anna, film);
        };
    pushApplied(anna, SyncRequests.delete(deleted, target));

    assertThat(get(anna, id).getStatus()).isEqualTo(404);
    LockWaits.waitUntil(() -> stored().equals(others));
    assertThat(others).hasSize(1);
  }

  @Test
  void aDeleteTheStoreRefusedIsTriedAgainLater() throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200)));
    files.failDeletes();
    pushApplied(anna, SyncRequests.delete("link", film));
    LockWaits.waitUntil(() -> putOff() == 1);
    Set<String> left = stored();
    assertThat(left).hasSize(1);
    files.allowDeletes();

    clock.later(Duration.ofHours(1));
    // Any later clean-up takes it along; here one that another post starts.
    UUID other = UUID.randomUUID();
    String address = ThreadsPage.address("olga.hike", 5);
    internet.page(address, ThreadsPage.at("olga.hike", 5, "Другой").shows(5, sized(50, 40)).html());
    pushApplied(anna, link(other, cinema, address));
    LockWaits.waitUntil(() -> kept(boris, other) != null);
    pushApplied(anna, SyncRequests.delete("link", other));

    LockWaits.waitUntil(() -> stored().isEmpty());
  }

  /** How many pictures are to be deleted later, not now. */
  private int putOff() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM unused_post_picture WHERE due_at > ?",
        Integer.class,
        Timestamp.from(clock.instant()));
  }

  @Test
  void aLinkDeletedWhileItsPicturesAreReadLeavesNone() throws Exception {
    CountDownLatch asked = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    String slow = at("slow", Photos.jpeg(30, 20));
    internet.held(slow, asked, answer);
    internet.page(
        POST, ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200), picture(slow)).html());
    save(POST);
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();
    assertThat(stored()).hasSize(1);

    // Nothing holds up the push meanwhile.
    pushApplied(anna, SyncRequests.delete("link", film));
    assertThat(stored()).hasSize(1);
    answer.countDown();

    LockWaits.waitUntil(() -> stored().isEmpty());
    assertThat(kept(anna, film)).isNull();
  }

  @Test
  void aStoreThatFailsHasThePageReadAgainLaterAndLeavesNothing() throws Exception {
    List<Integer> puts = new CopyOnWriteArrayList<>();
    files.whilePutting(
        () -> {
          puts.add(1);
          if (puts.size() == 2) {
            throw new IllegalStateException("The store is unavailable");
          }
        });
    internet.page(
        POST, ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200), sized(30, 20)).html());
    save(POST);
    LockWaits.waitUntil(() -> puts.size() == 2 && stored().isEmpty());
    assertThat(field(film, "pageState")).isEqualTo("SAVING");

    clock.later(Duration.ofMinutes(1));
    pagesRead();

    assertThat(sizes()).containsExactly(List.of("PICTURE 300×200", "PICTURE 30×20"));
    awaitStored(pictureIds());
  }

  /** A Member asks for the page of «film» again, and it is read. */
  void askAgain() throws Exception {
    boris
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isNoContent());
    pagesRead();
  }

  @Test
  void aKeptPageGotAgainHasItsNewPicturesAndTheOldOnesGo() throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200), sized(200, 300)));
    List<String> old = pictureIds();
    awaitStored(old);
    internet.page(POST, ThreadsPage.of("olga.hike", "Раз").shows(1, sized(100, 100)).html());

    askAgain();

    assertThat(sizes()).containsExactly(List.of("PICTURE 100×100"));
    awaitStored(pictureIds());
    assertThat(get(boris, old.get(0)).getStatus()).isEqualTo(404);
  }

  @Test
  void aKeptPageGotAgainWithoutOneOfItsPicturesDoesNotReplaceTheCompleteOne() throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200)));
    List<String> old = pictureIds();
    internet.page(
        POST,
        ThreadsPage.of("olga.hike", "Раз")
            .shows(1, sized(100, 100), sized(9, 9), picture("http://pictures.example/no.jpg?e=1"))
            .html());

    askAgain();

    assertThat(pictureIds()).isEqualTo(old);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    assertThat(field(film, "pageState")).isEqualTo("FAILED");
    awaitStored(old);
  }

  @Test
  void aKeptPageDeletedWhileItsPicturesAreGotAgainLeavesNone() throws Exception {
    saved(ThreadsPage.of("olga.hike", "Раз").shows(1, sized(300, 200)));
    UUID page = keptPageId(boris, film);
    CountDownLatch asked = new CountDownLatch(1);
    CountDownLatch answer = new CountDownLatch(1);
    String slow = at("slow", Photos.jpeg(30, 20));
    internet.held(slow, asked, answer);
    internet.page(
        POST, ThreadsPage.of("olga.hike", "Раз").shows(1, sized(100, 100), picture(slow)).html());
    boris
        .postJson("/api/links/kept-pages", "{\"linkId\":\"%s\"}".formatted(film))
        .andExpect(status().isNoContent());
    assertThat(asked.await(10, TimeUnit.SECONDS)).isTrue();

    pushApplied(anna, SyncRequests.delete("kept_page", page));
    answer.countDown();

    LockWaits.waitUntil(() -> stored().isEmpty());
    assertThat(kept(anna, film)).isNull();
  }

  /** The page of this post of a thread of 18: it has at most 15 of those above. */
  static ThreadsPage ofLong(int number) {
    return ThreadsPage.within("olga.hike", number, KeptPagesTest.numbered(18));
  }

  /** «film», saved at the last post of that thread: kept from the 3rd on, whose page isn't got. */
  void savedInPart(ThreadsPage last) throws Exception {
    internet.answers(ThreadsPage.address("olga.hike", 3), 503, "text/html", new byte[0]);
    String address = ThreadsPage.address("olga.hike", 18);
    internet.page(address, last.html());
    save(address);
    LockWaits.waitUntil(() -> kept(boris, film) != null);
    assertThat(media()).hasSize(16);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
  }

  /** The page of «film» is read again, and gives this. */
  void readAgain(ThreadsPage last) throws Exception {
    internet.page(ThreadsPage.address("olga.hike", 18), last.html());
    clock.later(Duration.ofMinutes(1));
    pagesRead();
  }

  @Test
  void aThreadKeptInPartAndThenWholeShowsAllItsPicturesAndLeavesNoneOfTheOld() throws Exception {
    ThreadsPage last = ofLong(18).shows(3, sized(300, 200)).shows(18, sized(200, 300), sized(9, 9));
    savedInPart(last);
    assertThat(sizes().get(0)).containsExactly("PICTURE 300×200");
    assertThat(sizes().get(15)).containsExactly("PICTURE 200×300", "PICTURE 9×9");
    List<String> old = pictureIds();
    awaitStored(old);
    internet.page(ThreadsPage.address("olga.hike", 3), ofLong(3).html());
    internet.page(
        POST,
        ofLong(1)
            .shows(1, sized(100, 100))
            .shows(3, sized(300, 200))
            .shows(18, sized(200, 300), sized(9, 9))
            .html());

    readAgain(last);

    assertThat(sizes()).hasSize(18);
    assertThat(sizes().get(0)).containsExactly("PICTURE 100×100");
    assertThat(sizes().get(2)).containsExactly("PICTURE 300×200");
    assertThat(sizes().get(17)).containsExactly("PICTURE 200×300", "PICTURE 9×9");
    assertThat(field(film, "keptPosts")).isEqualTo(18);
    assertThat(field(film, "keptPictures")).isEqualTo(4);
    assertThat(field(film, "keptIncomplete")).isEqualTo(false);
    awaitStored(pictureIds());
    for (String id : pictureIds()) {
      assertThat(get(boris, id).getStatus()).isEqualTo(200);
    }
    for (String id : old) {
      assertThat(get(boris, id).getStatus()).isEqualTo(404);
    }
  }

  @Test
  void aLaterTryThatFindsAsManyPostsAndMorePicturesReplacesWhatWasFound() throws Exception {
    String late = "http://pictures.example/late.jpg?e=1";
    ThreadsPage last = ofLong(18).shows(18, sized(300, 200), picture(late));
    savedInPart(last);
    assertThat(sizes().get(15)).containsExactly("PICTURE 300×200");
    internet.answers(late, 200, "image/jpeg", Photos.jpeg(30, 20));

    readAgain(last);

    assertThat(sizes().get(15)).containsExactly("PICTURE 300×200", "PICTURE 30×20");
    assertThat(field(film, "keptPictures")).isEqualTo(2);
    assertThat(field(film, "keptIncomplete")).isEqualTo(true);
    awaitStored(pictureIds());
  }

  @ParameterizedTest
  @ValueSource(strings = {"as much", "more pictures of fewer posts"})
  void aLaterTryThatFindsNoMoreLeavesWhatWasFoundAndNoPicturesOfItsOwn(String found)
      throws Exception {
    ThreadsPage last = ofLong(18).shows(18, sized(300, 200));
    savedInPart(last);
    List<String> old = pictureIds();

    String again = sized(30, 20);
    readAgain(
        found.equals("as much")
            ? ofLong(18).shows(18, again)
            : ofLong(18).withoutThoseAbove().shows(18, again, again));

    assertThat(internet.requests("http://pictures.example/30x20.jpg?e=1")).isPositive();
    assertThat(pictureIds()).isEqualTo(old);
    assertThat(field(film, "keptPosts")).isEqualTo(16);
    assertThat(field(film, "keptPictures")).isEqualTo(1);
    awaitStored(old);
    assertThat(get(boris, old.get(0)).getStatus()).isEqualTo(200);
  }
}
