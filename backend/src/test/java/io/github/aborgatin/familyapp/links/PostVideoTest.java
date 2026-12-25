package io.github.aborgatin.familyapp.links;

import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static io.github.aborgatin.familyapp.links.ThreadsPage.picture;
import static io.github.aborgatin.familyapp.links.ThreadsPage.video;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.LockWaits;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.files.InMemoryLargeFileStore;
import io.github.aborgatin.familyapp.recipes.Photos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * The video of a Threads post (spec #305, ticket #314): the first of the thread becomes the Link's
 * Kept video, which the app gets itself. There is a Downloader too, which never hears of it.
 */
@Import(InMemoryLargeFileStore.Config.class)
@TestPropertySource(
    properties = {
      "links.videos.max-size=5MB",
      "links.downloader.server-key=" + TestDownloader.KEY,
      "links.downloader.home-key=" + TestDownloader.HOME_KEY,
    })
class PostVideoTest extends PreviewTest {

  static final String POST = ThreadsPage.address("olga.hike", 1);
  static final String FILE = "http://video.example/first.mp4?e=1";

  @Autowired InMemoryLargeFileStore videos;

  @BeforeEach
  void noVideos() {
    videos.reset();
    internet.answers("http://pictures.example/a.jpg?e=1", 200, "image/jpeg", Photos.jpeg(90, 160));
  }

  /** What a post shows: a video with this file at the site. */
  String videoAt(String address, byte[] file) {
    internet.answers(address, 200, "video/mp4", file);
    return video("http://pictures.example/a.jpg?e=1", address);
  }

  static String aPicture() {
    return picture("http://pictures.example/a.jpg?e=1");
  }

  void save(ThreadsPage page) throws Exception {
    internet.page(POST, page.html());
    save(POST);
  }

  String awaitVideo() throws Exception {
    LockWaits.waitUntil(() -> field(film, "videoId") != null);
    return (String) field(film, "videoId");
  }

  void assertPlays(String videoId, byte[] file) throws Exception {
    boris
        .get("/api/links/videos/" + videoId)
        .andExpect(status().isOk())
        .andExpect(content().bytes(file));
  }

  /** Where in the thread the Link's video is, as «post/media», from 1. */
  @SuppressWarnings("unchecked")
  List<String> places() {
    List<Map<String, Object>> parts = (List<Map<String, Object>>) kept(boris, film).get("parts");
    return java.util.stream.IntStream.range(0, parts.size())
        .boxed()
        .flatMap(
            post -> {
              List<Map<String, Object>> media =
                  (List<Map<String, Object>>) parts.get(post).getOrDefault("media", List.of());
              return java.util.stream.IntStream.range(0, media.size())
                  .filter(place -> Boolean.TRUE.equals(media.get(place).get("linkVideo")))
                  .mapToObj(place -> (post + 1) + "/" + (place + 1));
            })
        .toList();
  }

  @Test
  void theFirstVideoOfTheThreadBecomesTheLinksKeptVideo() throws Exception {
    save(
        ThreadsPage.of("olga.hike", "Аптечка", "1/ Пластыри", "2/ Градусник")
            .shows(2, aPicture(), videoAt(FILE, VideoFiles.H264))
            .shows(3, videoAt("http://video.example/second.mp4?e=1", VideoFiles.HEVC)));

    String videoId = awaitVideo();

    assertPlays(videoId, VideoFiles.H264);
    assertThat(SyncRequests.fields(boris, "link", film))
        .containsEntry("videoSize", VideoFiles.H264.length)
        .containsEntry("videoState", null)
        .containsEntry("keptPosts", 3);
    assertThat(places()).containsExactly("2/2");
    assertThat(videos.keys()).containsExactly("links/" + videoId);
    assertThat(internet.requests("http://video.example/second.mp4?e=1")).isZero();
    assertThat(added.events).hasSize(1);
  }

  @Test
  void noDownloaderIsGivenALinkToThreads() throws Exception {
    save(ThreadsPage.of("olga.hike", "Раз"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "https://www.threads.net/@olga.hike"));
    pushApplied(anna, link(UUID.randomUUID(), cinema, "http://threads.com/t/abc"));

    assertThat(TestDownloader.of(mvc).take()).isNull();
  }
}
