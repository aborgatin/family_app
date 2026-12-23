package io.github.aborgatin.familyapp.recipes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.files.InMemoryFileStore;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.zip.CRC32;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * A Recipe's cover (spec #218, ticket #253, ADR-0016): uploaded to {@code POST
 * /api/recipes/{id}/cover}, read from {@code GET /api/recipes/covers/{coverId}}, named and removed
 * through the {@code recipe} table of the push and pull. Pictures go to the in-memory file store.
 * Anna's phone and Boris's phone; every test starts with Anna's Recipe «Борщ».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, InMemoryFileStore.Config.class})
class RecipeCoversTest {

  static final String RECIPE = "recipe";
  static final String PLACE = "52.5200N 13.4050E";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired InMemoryFileStore files;
  @Autowired HikariDataSource pool;

  Browser anna;
  Browser boris;
  final UUID borsch = UUID.randomUUID();

  @BeforeEach
  void annaHasARecipe() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(anna, SyncRequests.upsert(RECIPE, borsch, "{\"name\":\"Борщ\"}"));
  }

  ResultActions upload(Browser device, UUID recipe, byte[] file) throws Exception {
    return device.postMultipart(
        "/api/recipes/" + recipe + "/cover",
        Map.of(),
        new MockMultipartFile("file", "IMG_0001", "application/octet-stream", file));
  }

  /** Uploads the file as the cover of «Борщ»; the cover's id. */
  String cover(byte[] file) throws Exception {
    String answer =
        upload(anna, borsch, file)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(answer, "$.coverId");
  }

  MockHttpServletResponse read(Browser device, String coverId) throws Exception {
    return device.get("/api/recipes/covers/" + coverId).andReturn().getResponse();
  }

  int statusOf(String coverId) {
    try {
      return read(boris, coverId).getStatus();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  /** The picture devices get once the file was uploaded as the cover. */
  BufferedImage shown(byte[] file) throws Exception {
    return Photos.read(read(boris, cover(file)).getContentAsByteArray());
  }

  Object coverIdOnDevices() throws Exception {
    return SyncRequests.fields(boris, RECIPE, borsch).get("coverId");
  }

  @Test
  void anUploadedCoverArrivesWithTheRecipeAndBothMembersReadThePicture() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));

    assertThat(coverIdOnDevices()).isEqualTo(coverId);
    for (Browser member : new Browser[] {anna, boris}) {
      MockHttpServletResponse response = read(member, coverId);
      assertThat(response.getStatus()).isEqualTo(200);
      assertThat(response.getHeaders("Content-Type")).containsExactly("image/jpeg");
      assertThat(response.getHeaders("Cache-Control")).containsExactly("no-store");
      assertThat(response.getHeaders("X-Content-Type-Options")).containsExactly("nosniff");
      assertThat(response.getHeaders("Content-Disposition"))
          .containsExactly("attachment; filename=\"cover.jpg\"");
      BufferedImage picture = Photos.read(response.getContentAsByteArray());
      assertThat(picture.getWidth()).isEqualTo(60);
      assertThat(picture.getHeight()).isEqualTo(40);
      assertThat(Photos.quartersOf(picture)).containsExactly("red", "green", "blue", "white");
    }
  }

  @Test
  void onlyTheResizedPictureIsStoredEncryptedUnderAPrefixOfItsOwn() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));

    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
    byte[] stored = files.object("recipe-covers/" + coverId).orElseThrow();
    byte[] picture = read(anna, coverId).getContentAsByteArray();
    assertThat(new String(stored, StandardCharsets.ISO_8859_1))
        .doesNotContain("JFIF")
        .doesNotContain(new String(picture, 0, 40, StandardCharsets.ISO_8859_1));
  }

  @Test
  void aLargePhotoIsMadeSmallKeepingItsShape() throws Exception {
    BufferedImage picture = shown(Photos.jpeg(4000, 3000));

    assertThat(picture.getWidth()).isEqualTo(1280);
    assertThat(picture.getHeight()).isEqualTo(960);
    assertThat(Photos.quartersOf(picture)).containsExactly("red", "green", "blue", "white");
  }

  @Test
  void evenThePictureHardestToMakeSmallIsAFewHundredKilobytes() throws Exception {
    byte[] file = Photos.noise(2000, 2000);
    assertThat(file.length).isGreaterThan(1024 * 1024);

    assertThat(read(anna, cover(file)).getContentAsByteArray().length)
        .isLessThanOrEqualTo(400 * 1024);
  }

  /** Each way a camera can be held (EXIF orientation), and the quarters the right way up. */
  @ParameterizedTest
  @CsvSource({
    "1, red, green, blue, white",
    "2, green, red, white, blue",
    "3, white, blue, green, red",
    "4, blue, white, red, green",
    "5, red, blue, green, white",
    "6, blue, red, white, green",
    "7, white, green, blue, red",
    "8, green, white, red, blue"
  })
  void aPhotoIsTheRightWayUpHoweverTheCameraWasHeld(
      int orientation, String topLeft, String topRight, String bottomLeft, String bottomRight)
      throws Exception {
    BufferedImage picture = shown(Photos.withExif(Photos.jpeg(60, 40), orientation, PLACE));

    assertThat(Photos.quartersOf(picture))
        .containsExactly(topLeft, topRight, bottomLeft, bottomRight);
    assertThat(picture.getWidth()).isEqualTo(orientation < 5 ? 60 : 40);
  }

  @Test
  void aPngIsTurnedTheRightWayUpToo() throws Exception {
    byte[] png = Photos.encoded(Photos.quarters(60, 40, BufferedImage.TYPE_INT_RGB), "png");

    BufferedImage picture = shown(Photos.withChunk(png, "eXIf", Photos.exif(6, PLACE)));

    assertThat(Photos.quartersOf(picture)).containsExactly("blue", "red", "white", "green");
  }

  /** Unpacked, the text would take more memory than the server has. */
  @Test
  void anEnormousTextInsideASmallPngIsNeverUnpacked() throws Exception {
    byte[] png = Photos.encoded(Photos.quarters(60, 40, BufferedImage.TYPE_INT_RGB), "png");

    BufferedImage picture = shown(Photos.withChunk(png, "zTXt", Photos.enormousText()));

    assertThat(Photos.quartersOf(picture)).containsExactly("red", "green", "blue", "white");
  }

  @Test
  void aPhotosMetadataIsNotKept() throws Exception {
    byte[] photo = Photos.withExif(Photos.jpeg(60, 40), 6, PLACE);
    assertThat(new String(photo, StandardCharsets.ISO_8859_1)).contains("Exif", PLACE);

    byte[] picture = read(anna, cover(photo)).getContentAsByteArray();

    assertThat(new String(picture, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", PLACE);
  }

  @Test
  void aPngIsTakenWithWhiteWhereItIsTransparent() throws Exception {
    BufferedImage transparent = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
    transparent.setRGB(0, 0, 0xFFFF0000);

    BufferedImage picture = shown(Photos.encoded(transparent, "png"));

    assertThat(Photos.quartersOf(picture)).containsOnly("white");
  }

  static List<byte[]> notPictures() {
    byte[] photo = Photos.jpeg(400, 300);
    return List.of(
        "Борщ: свёкла, капуста".getBytes(StandardCharsets.UTF_8),
        "%PDF-1.7".getBytes(StandardCharsets.US_ASCII),
        Photos.encoded(Photos.quarters(60, 40, BufferedImage.TYPE_INT_RGB), "gif"),
        "\0\0\0\u0018ftypheic\0\0\0\0mif1heic".getBytes(StandardCharsets.US_ASCII),
        Arrays.copyOf(photo, 200),
        new byte[0]);
  }

  @Test
  void aFileThatIsNoSupportedPictureIsRefusedAndTheCoverStays() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));

    for (byte[] file : notPictures()) {
      upload(anna, borsch, file)
          .andExpect(status().isUnsupportedMediaType())
          .andExpect(jsonPath("$.code").value("recipe.cover_unsupported_type"));
    }

    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
    assertThat(coverIdOnDevices()).isEqualTo(coverId);
  }

  @Test
  void aFileOver20MbIsTooLarge() throws Exception {
    upload(anna, borsch, Arrays.copyOf(Photos.jpeg(60, 40), 20 * 1024 * 1024 + 1))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("recipe.cover_too_large"));

    assertThat(files.keys()).isEmpty();
  }

  @Test
  void aSmallFileOfAnEnormousPictureIsTooLarge() throws Exception {
    byte[] png = Photos.encoded(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png");
    // The header (IHDR) says 30,000 by 30,000 pixels.
    ByteBuffer header = ByteBuffer.wrap(png).putInt(16, 30_000).putInt(20, 30_000);
    CRC32 crc = new CRC32();
    crc.update(png, 12, 17);
    header.putInt(29, (int) crc.getValue());

    upload(anna, borsch, png)
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("recipe.cover_too_large"));
  }

  /** A PNG is read by whole rows, so a wide enough one takes over a gigabyte of memory. */
  @Test
  void aSmallFileOfAnEndlesslyWidePictureIsTooLarge() throws Exception {
    upload(anna, borsch, Photos.plainPng(1_000_000, 60))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("recipe.cover_too_large"));
  }

  /** At 60 megapixels, 20 KB of such scans keep the reader busy for minutes. */
  @Test
  void aPhotoDrawnOverAndOverIsTooLarge() throws Exception {
    upload(anna, borsch, Photos.jpegOfScans(2000, 2000, 2000))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("recipe.cover_too_large"));
  }

  /** A phone's widest panorama, and the widest a JPEG can be written here. */
  @ParameterizedTest
  @CsvSource({"16382, 3600", "65500, 300"})
  void aPanoramaIsTaken(int width, int height) throws Exception {
    byte[] panorama =
        Photos.encoded(Photos.quarters(width, height, BufferedImage.TYPE_3BYTE_BGR), "jpeg");

    assertThat(shown(panorama).getWidth()).isEqualTo(1280);
  }

  /**
   * A phone's "motion photo" is a JPEG with a video after it, where the bytes that would start a
   * scan come up by chance; a thumbnail in the metadata has some too.
   */
  @Test
  void aProgressivePhotoIsTakenWhateverElseIsInItsFile() throws Exception {
    byte[] photo = Photos.progressive(4000, 3000);
    byte[] likeScans = Photos.startsOfScans(1000);

    for (byte[] file :
        List.of(
            photo,
            Photos.withSegment(photo, 0xE1, likeScans),
            ByteBuffer.allocate(photo.length + likeScans.length)
                .put(photo)
                .put(likeScans)
                .array())) {
      assertThat(Photos.quartersOf(shown(file))).containsExactly("red", "green", "blue", "white");
    }
  }

  /**
   * A marker no picture has hides no scans behind the length it claims: production's reader, the
   * JDK's own libjpeg, goes on right after it. (Homebrew's JDK refuses such a file.)
   */
  @ParameterizedTest
  @ValueSource(ints = {0x02, 0xDE, 0xDF, 0xF0, 0xFD})
  void scansHiddenFromACountAreFound(int marker) throws Exception {
    byte[] trap = Photos.jpegOfScans(2000, 2000, 2000);
    // Before the second scan, with a "length" over all the others.
    int second = trap.length - 2 - 10 * 1999;
    byte[] hidden =
        ByteBuffer.allocate(trap.length + 4)
            .put(trap, 0, second)
            .putInt(0xFF00FFFF | marker << 16)
            .put(trap, second, trap.length - second)
            .array();

    upload(anna, borsch, hidden)
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.code").value("recipe.cover_too_large"));
  }

  @Test
  void anUploadWithoutAFileIsRefused() throws Exception {
    anna.postForm("/api/recipes/" + borsch + "/cover", Map.of())
        .andExpect(status().isUnsupportedMediaType());
    anna.postMultipart(
            "/api/recipes/" + borsch + "/cover",
            Map.of(),
            new MockMultipartFile("other", "a.jpg", "image/jpeg", Photos.jpeg(4, 4)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("validation.failed"))
        .andExpect(jsonPath("$.params.errors[0].field").value("file"))
        .andExpect(jsonPath("$.params.errors[0].code").value("required"));
  }

  /** The three ways a cover stops being a Recipe's. */
  enum Gone {
    REPLACED,
    REMOVED,
    RECIPE_DELETED
  }

  @ParameterizedTest
  @EnumSource
  void aCoverNoLongerARecipesIsDeletedOnceThatIsCommitted(Gone how) throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));
    List<Integer> readMeanwhile = new ArrayList<>();
    // A request of its own, on its own connection, sees only what is committed.
    files.whileDeleting(
        () -> readMeanwhile.add(CompletableFuture.supplyAsync(() -> statusOf(coverId)).join()));

    List<String> left =
        switch (how) {
          case REPLACED -> List.of("recipe-covers/" + cover(Photos.jpeg(40, 60)));
          case REMOVED -> {
            SyncRequests.pushApplied(
                boris, SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":null}"));
            yield List.of();
          }
          case RECIPE_DELETED -> {
            SyncRequests.pushApplied(boris, SyncRequests.delete(RECIPE, borsch));
            yield List.of();
          }
        };

    assertThat(files.keys()).containsExactlyElementsOf(left);
    assertThat(readMeanwhile).containsExactly(404);
    anna.get("/api/recipes/covers/" + coverId)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("recipe.cover_not_found"))
        .andExpect(jsonPath("$.params.coverId").value(coverId));
  }

  @Test
  void aRemovedCoverIsGoneFromTheRecipeOnEveryDevice() throws Exception {
    cover(Photos.jpeg(60, 40));

    SyncRequests.pushApplied(anna, SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":null}"));

    assertThat(SyncRequests.fields(boris, RECIPE, borsch)).containsEntry("coverId", null);
  }

  @Test
  void aRejectedRemovalKeepsTheCover() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));

    SyncRequests.push(
            anna, SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":null,\"minutes\":-1}"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"));

    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
    assertThat(read(anna, coverId).getStatus()).isEqualTo(200);
  }

  @Test
  void otherChangesLeaveTheCoverAlone() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(RECIPE, borsch, "{\"minutes\":90}"),
        SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":\"" + coverId + "\"}"));

    assertThat(coverIdOnDevices()).isEqualTo(coverId);
    assertThat(files.keys()).hasSize(1);
  }

  @Test
  void aStoreThatFailsToDeleteDoesNotFailTheRemoval() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));
    files.failDeletes();

    SyncRequests.pushApplied(anna, SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":null}"));

    assertThat(coverIdOnDevices()).isNull();
    assertThat(read(anna, coverId).getStatus()).isEqualTo(404);
  }

  @Test
  void aPushCannotNameACoverItself() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));
    UUID other = UUID.randomUUID();

    SyncRequests.push(
            anna,
            SyncRequests.upsert(RECIPE, borsch, "{\"coverId\":\"" + UUID.randomUUID() + "\"}"),
            SyncRequests.upsert(RECIPE, other, "{\"name\":\"Щи\",\"coverId\":\"" + coverId + "\"}"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[0].field").value("coverId"))
        .andExpect(jsonPath("$.results[0].params.errors[0].code").value("value.invalid"))
        .andExpect(jsonPath("$.results[1].code").value("validation.failed"));

    assertThat(coverIdOnDevices()).isEqualTo(coverId);
  }

  @Test
  void aCoverOfNoRecipeIsRefused() throws Exception {
    SyncRequests.pushApplied(anna, SyncRequests.delete(RECIPE, borsch));

    for (UUID recipe : new UUID[] {borsch, UUID.randomUUID()}) {
      upload(anna, recipe, Photos.jpeg(60, 40))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("recipe.not_found"))
          .andExpect(jsonPath("$.params.recipeId").value(recipe.toString()));
    }

    assertThat(files.keys()).isEmpty();
  }

  @Test
  void aRecipeDeletedDuringTheUploadLeavesNoFileBehind() throws Exception {
    files.whilePutting(() -> jdbc.update("UPDATE recipe SET deleted = TRUE"));

    upload(anna, borsch, Photos.jpeg(60, 40))
        .andExpect(jsonPath("$.code").value("recipe.not_found"));

    assertThat(files.keys()).isEmpty();
  }

  @Test
  void ofTwoUploadsAtOnceOnlyTheLastCoverIsLeft() throws Exception {
    List<String> other = new ArrayList<>();
    files.whilePutting(
        () -> {
          files.whilePutting(() -> {});
          try {
            other.add(cover(Photos.jpeg(40, 60)));
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        });

    String coverId = cover(Photos.jpeg(60, 40));

    assertThat(other).hasSize(1).doesNotContain(coverId);
    assertThat(coverIdOnDevices()).isEqualTo(coverId);
    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
  }

  /** The new cover is committed when the check of whether the old one can go fails. */
  @Test
  void aFailureAfterTheCommitDoesNotTakeTheNewPictureAway() throws Exception {
    cover(Photos.jpeg(60, 40));
    // Runs as the transaction commits: from then on this connection finds no table.
    jdbc.execute(
        "CREATE FUNCTION lose_tables() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN"
            + " PERFORM set_config('search_path', 'nowhere', false); RETURN NULL; END $$");
    try {
      jdbc.execute(
          "CREATE CONSTRAINT TRIGGER lose_tables AFTER UPDATE ON recipe"
              + " DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION lose_tables()");
      assertThatThrownBy(() -> upload(anna, borsch, Photos.jpeg(40, 60)))
          .hasStackTraceContaining("does not exist");
    } finally {
      pool.getHikariPoolMXBean().softEvictConnections();
      jdbc.execute("DROP FUNCTION lose_tables() CASCADE");
    }

    MockHttpServletResponse kept = read(boris, String.valueOf(coverIdOnDevices()));
    assertThat(kept.getStatus()).isEqualTo(200);
    assertThat(Photos.read(kept.getContentAsByteArray()).getWidth()).isEqualTo(40);
  }

  @Test
  void aChangeMadeDuringTheUploadStays() throws Exception {
    files.whilePutting(() -> jdbc.update("UPDATE recipe SET name = 'Борщ со сметаной'"));

    String coverId = cover(Photos.jpeg(60, 40));

    assertThat(SyncRequests.fields(boris, RECIPE, borsch))
        .containsEntry("name", "Борщ со сметаной")
        .containsEntry("coverId", coverId);
  }

  @Test
  void aCoverWhosePictureTheStoreLostIsNotFound() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));
    files.lose("recipe-covers/" + coverId);

    anna.get("/api/recipes/covers/" + coverId)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("recipe.cover_not_found"));
  }

  @Test
  void withoutASessionACoverIsNeitherReadNorChanged() throws Exception {
    String coverId = cover(Photos.jpeg(60, 40));
    Browser stranger = new Browser(mvc);
    stranger.openApp();

    stranger
        .get("/api/recipes/covers/" + coverId)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("auth.required"));
    upload(stranger, borsch, Photos.jpeg(60, 40)).andExpect(status().isUnauthorized());

    assertThat(files.keys()).containsExactly("recipe-covers/" + coverId);
  }
}
