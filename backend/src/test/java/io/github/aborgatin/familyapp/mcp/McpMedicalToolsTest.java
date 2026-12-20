package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.MedicalOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.medical.InMemoryFileStore;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Medical read tools (spec #167 "Tools" Medical read; ticket #178) through the MCP Java SDK's
 * client: shown and run only with the {@code medical} scope, each Member's Assistant seeing their
 * own card and the Children's, never the other Member's.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryFileStore.Config.class})
class McpMedicalToolsTest {

  static final List<String> MEDICAL_TOOLS =
      List.of("get_medical_history", "list_documents", "get_document");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired InMemoryFileStore files;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final UUID masha = UUID.randomUUID();
  McpClients clients;

  @BeforeEach
  void annaAndBorisWithMasha() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"teal\"}"));
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void theMedicalToolsAreListedOnlyWithTheMedicalScope() throws Exception {
    assertThat(names(withMedical(anna).listTools().tools())).containsAll(MEDICAL_TOOLS);
    assertThat(names(withoutMedical(anna).listTools().tools()))
        .contains("whoami")
        .doesNotContainAnyElementsOf(MEDICAL_TOOLS);
  }

  @Test
  void withoutTheMedicalScopeEachMedicalToolIsScopeRequired() throws Exception {
    McpSyncClient client = withoutMedical(anna);

    for (String tool : MEDICAL_TOOLS) {
      String answer =
          error(client, tool, Map.of("person", "me", "documentId", UUID.randomUUID().toString()));
      assertThat(JsonPath.<String>read(answer, "$.code")).isEqualTo("medical.scope_required");
      assertThat(JsonPath.<String>read(answer, "$.message"))
          .isEqualTo(
              "Доступ к медкартам не выдан. Попросите Взрослого отключить ассистента в Настройках"
                  + " и подключить снова, включив «Медкарты»");
    }
  }

  @Test
  void whoamiNamesTheMedicalPermissionsOfTheConnection() throws Exception {
    assertThat(
            JsonPath.<List<String>>read(
                call(withMedical(anna), "whoami", Map.of()), "$.medicalPermissions"))
        .containsExactly("read");
    assertThat(
            JsonPath.<List<String>>read(
                call(withoutMedical(boris), "whoami", Map.of()), "$.medicalPermissions"))
        .isEmpty();
  }

  @Test
  void getMedicalHistoryGivesTheCardsIllnessesConditionsAndEvents() throws Exception {
    UUID otitis = UUID.randomUUID();
    UUID cold = UUID.randomUUID();
    UUID vision = UUID.randomUUID();
    UUID ibuprofen = UUID.randomUUID();
    UUID dose = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.medicine(ibuprofen, "Ибупрофен 20 мг/мл"),
        MedicalOperations.illnessOf("childId", masha, cold, "Простуда"),
        MedicalOperations.temperature(UUID.randomUUID(), cold, "2026-10-01", null, 37.4),
        MedicalOperations.illnessOf("childId", masha, otitis, "Отит"),
        MedicalOperations.dose(dose, otitis, ibuprofen, "5 мл", 38.5),
        MedicalOperations.temperature(UUID.randomUUID(), otitis, "2026-12-03", "08:00", 37.2),
        SyncRequests.upsert(
            "illness",
            vision,
            "{\"childId\":\"%s\",\"kind\":\"CONDITION\",\"name\":\"Зрение\"}".formatted(masha)),
        SyncRequests.upsert(
            "illness_event",
            UUID.randomUUID(),
            "{\"illnessId\":\"%s\",\"kind\":\"NOTE\",\"date\":\"2026-11-20\",".formatted(vision)
                + "\"title\":\"Сходили к окулисту\",\"description\":\"-0,5\"}"),
        SyncRequests.upsert("illness", cold, "{\"ended\":true}"));

    String history =
        call(withMedical(boris), "get_medical_history", Map.of("person", masha.toString()));

    assertThat(JsonPath.<List<String>>read(history, "$.illnesses[*].name"))
        .containsExactly("Отит", "Простуда");
    assertThat(JsonPath.<List<Boolean>>read(history, "$.illnesses[*].ended"))
        .containsExactly(false, true);
    assertThat(JsonPath.<String>read(history, "$.illnesses[0].url"))
        .isEqualTo("https://localhost/children/" + masha + "/medical/illnesses/" + otitis);
    assertThat(JsonPath.<Map<String, Object>>read(history, "$.illnesses[0].events[0]"))
        .containsEntry("id", dose.toString())
        .containsEntry("kind", "medicine_dose")
        .containsEntry("date", "2026-12-02")
        .containsEntry("time", "22:00")
        .containsEntry("medicine", Map.of("id", ibuprofen.toString(), "name", "Ибупрофен 20 мг/мл"))
        .containsEntry("amount", "5 мл")
        .containsEntry("temperature", 38.5);
    assertThat(JsonPath.<Map<String, Object>>read(history, "$.illnesses[0].events[1]"))
        .containsEntry("kind", "temperature")
        .containsEntry("time", "08:00")
        .containsEntry("temperature", 37.2);
    assertThat(JsonPath.<Map<String, Object>>read(history, "$.conditions[0]"))
        .containsEntry("name", "Зрение")
        .containsEntry("ended", false);
    assertThat(JsonPath.<Map<String, Object>>read(history, "$.conditions[0].events[0]"))
        .containsEntry("kind", "note")
        .containsEntry("date", "2026-11-20")
        .containsEntry("time", null)
        .containsEntry("title", "Сходили к окулисту")
        .containsEntry("description", "-0,5");
    assertThat(JsonPath.<List<String>>read(history, "$.medicines[*].name"))
        .containsExactly("Ибупрофен 20 мг/мл");
    assertThat(JsonPath.<String>read(history, "$.url"))
        .isEqualTo("https://localhost/children/" + masha + "/medical");
  }

  @Test
  void eachMemberSeesTheirOwnCardAndAnotherMembersIsNotFound() throws Exception {
    String borisId = SyncRequests.memberId(boris);
    UUID flu = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, MedicalOperations.illnessOf("memberId", SyncRequests.memberId(anna), flu, "Грипп"));
    SyncRequests.pushApplied(
        boris, MedicalOperations.illnessOf("memberId", borisId, UUID.randomUUID(), "Ангина"));
    UUID borisDocument = upload(boris, "memberId", borisId, scannedPdf(1), null);
    McpSyncClient annas = withMedical(anna);

    String own = call(annas, "get_medical_history", Map.of("person", "me"));
    assertThat(JsonPath.<List<String>>read(own, "$.illnesses[*].name")).containsExactly("Грипп");
    assertThat(JsonPath.<String>read(own, "$.illnesses[0].url"))
        .isEqualTo("https://localhost/medical/illnesses/" + flu);
    assertThat(
            JsonPath.<List<String>>read(
                call(withMedical(boris), "get_medical_history", Map.of("person", "me")),
                "$.illnesses[*].name"))
        .containsExactly("Ангина");
    for (String tool : List.of("get_medical_history", "list_documents")) {
      assertThat(JsonPath.<String>read(error(annas, tool, Map.of("person", borisId)), "$.code"))
          .isEqualTo("medical.not_found");
    }
    assertThat(
            JsonPath.<String>read(
                error(annas, "get_document", Map.of("documentId", borisDocument.toString())),
                "$.code"))
        .isEqualTo("medical.not_found");
  }

  @Test
  void listDocumentsGivesTheCardsDocumentsWithTheirEvent() throws Exception {
    UUID otitis = UUID.randomUUID();
    UUID note = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.illnessOf("childId", masha, otitis, "Отит"),
        SyncRequests.upsert(
            "illness_event",
            note,
            "{\"illnessId\":\"%s\",\"kind\":\"NOTE\",\"date\":\"2026-12-04\",\"title\":\"ЛОР\"}"
                .formatted(otitis)));
    UUID report = upload(anna, "childId", masha.toString(), textPdf(), note);
    UUID photo = upload(anna, "childId", masha.toString(), png(400, 300), null);

    String documents =
        call(withMedical(anna), "list_documents", Map.of("person", masha.toString()));

    assertThat(JsonPath.<List<String>>read(documents, "$.documents[*].id"))
        .containsExactlyInAnyOrder(report.toString(), photo.toString());
    Map<String, Object> pdf =
        JsonPath.<List<Map<String, Object>>>read(
                documents, "$.documents[?(@.id == '" + report + "')]")
            .get(0);
    assertThat(pdf)
        .containsEntry("title", "Анализ")
        .containsEntry("date", "2026-12-02")
        .containsEntry("type", "pdf")
        .containsEntry(
            "url", "https://localhost/children/" + masha + "/medical/documents/" + report)
        .containsEntry(
            "event",
            Map.of(
                "id",
                note.toString(),
                "kind",
                "note",
                "date",
                "2026-12-04",
                "illness",
                Map.of("id", otitis.toString(), "name", "Отит")));
  }

  @Test
  void aPdfWithATextLayerIsReadAsText() throws Exception {
    UUID id = upload(anna, "childId", masha.toString(), textPdf(), null);

    McpSchema.CallToolResult result = document(withMedical(anna), id, null);

    assertThat(result.content()).hasSize(3).allMatch(McpSchema.TextContent.class::isInstance);
    String head = McpClients.text(result);
    assertThat(JsonPath.<String>read(head, "$.title")).isEqualTo("Анализ");
    assertThat(JsonPath.<Integer>read(head, "$.pageCount")).isEqualTo(2);
    assertThat(JsonPath.<List<String>>read(head, "$.pages[*].as")).containsExactly("text", "text");
    assertThat(((McpSchema.TextContent) result.content().get(1)).text())
        .startsWith("Page 1:")
        .contains("Hemoglobin 128 g/L");
    assertThat(((McpSchema.TextContent) result.content().get(2)).text())
        .startsWith("Page 2:")
        .contains("Leukocytes 6.1");
  }

  @Test
  void aScannedPdfIsReadAsPageImagesAtMostTenACall() throws Exception {
    UUID id = upload(anna, "memberId", SyncRequests.memberId(anna), scannedPdf(12), null);
    McpSyncClient client = withMedical(anna);

    McpSchema.CallToolResult first = document(client, id, null);

    assertThat(first.content()).hasSize(11);
    assertThat(first.content().subList(1, 11))
        .allSatisfy(
            content -> {
              assertThat(content).isInstanceOf(McpSchema.ImageContent.class);
              McpSchema.ImageContent image = (McpSchema.ImageContent) content;
              assertThat(image.mimeType()).isEqualTo("image/jpeg");
              BufferedImage page = decoded(image);
              assertThat(Math.max(page.getWidth(), page.getHeight())).isEqualTo(1500);
            });
    String head = McpClients.text(first);
    assertThat(JsonPath.<Integer>read(head, "$.pageCount")).isEqualTo(12);
    assertThat(JsonPath.<List<Integer>>read(head, "$.pages[*].page"))
        .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    assertThat(JsonPath.<List<String>>read(head, "$.pages[*].as")).containsOnly("image");

    assertThat(JsonPath.<Boolean>read(head, "$.truncated")).isTrue();
    assertThat(JsonPath.<List<Integer>>read(head, "$.notShown")).containsExactly(11, 12);

    McpSchema.CallToolResult rest = document(client, id, List.of(11, 12));
    assertThat(rest.content()).hasSize(3);
    assertThat(JsonPath.<List<Integer>>read(McpClients.text(rest), "$.pages[*].page"))
        .containsExactly(11, 12);
    assertThat(JsonPath.<Boolean>read(McpClients.text(rest), "$.truncated")).isFalse();

    assertThat(JsonPath.<String>read(McpClients.text(document(client, id, List.of(13))), "$.code"))
        .isEqualTo("validation.failed");
    String eleven =
        McpClients.text(document(client, id, List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)));
    assertThat(JsonPath.<List<Integer>>read(eleven, "$.notShown")).containsExactly(11);
  }

  @Test
  void aPdfsWholeTextLayerComesInOneCallWhateverItsPageCount() throws Exception {
    List<String> lines =
        IntStream.rangeClosed(1, 14)
            .mapToObj(page -> "Blood test: Hemoglobin 128 g/L, page " + page)
            .toList();
    UUID id = upload(anna, "childId", masha.toString(), textPdf(lines), null);

    McpSchema.CallToolResult result = document(withMedical(anna), id, null);

    assertThat(result.content()).hasSize(15).allMatch(McpSchema.TextContent.class::isInstance);
    String head = McpClients.text(result);
    assertThat(JsonPath.<Integer>read(head, "$.pageCount")).isEqualTo(14);
    assertThat(JsonPath.<List<Integer>>read(head, "$.pages[*].page"))
        .containsExactlyElementsOf(IntStream.rangeClosed(1, 14).boxed().toList());
    assertThat(JsonPath.<Boolean>read(head, "$.truncated")).isFalse();
    assertThat(((McpSchema.TextContent) result.content().get(14)).text())
        .startsWith("Page 14:")
        .contains("Hemoglobin 128 g/L, page 14");
  }

  @Test
  void aHugeTextIsCutAtACharacterCapAndTheRestReadWithPages() throws Exception {
    // 40 pages of 50 lines of 70 characters: 140,000 characters, over the 100,000 a call.
    String line = "x".repeat(60) + " 0123456";
    List<String> pages = IntStream.rangeClosed(1, 40).mapToObj(page -> line).toList();
    UUID id = upload(anna, "childId", masha.toString(), textPdf(pages, 50), null);
    McpSyncClient client = withMedical(anna);

    McpSchema.CallToolResult first = document(client, id, null);

    String head = McpClients.text(first);
    assertThat(JsonPath.<Boolean>read(head, "$.truncated")).isTrue();
    List<Integer> shown = JsonPath.read(head, "$.pages[*].page");
    List<Integer> notShown = JsonPath.read(head, "$.notShown");
    assertThat(shown).isNotEmpty().startsWith(1);
    assertThat(notShown).isNotEmpty().endsWith(40);
    assertThat(shown.size() + notShown.size()).isEqualTo(40);
    assertThat(
            first.content().subList(1, first.content().size()).stream()
                .mapToInt(content -> ((McpSchema.TextContent) content).text().length())
                .sum())
        .isLessThanOrEqualTo(100_000);
    assertThat(JsonPath.<String>read(head, "$.note")).contains("pages");

    String rest = McpClients.text(document(client, id, notShown));
    assertThat(JsonPath.<List<Integer>>read(rest, "$.pages[*].page"))
        .containsExactlyElementsOf(notShown);
    assertThat(JsonPath.<Boolean>read(rest, "$.truncated")).isFalse();
  }

  @Test
  void aPhotoIsReadAsAnImageScaledToTheLongEdge() throws Exception {
    byte[] small = png(400, 300);
    UUID smallId = upload(anna, "childId", masha.toString(), small, null);
    UUID largeId = upload(anna, "childId", masha.toString(), png(3000, 2000), null);
    McpSyncClient client = withMedical(anna);

    McpSchema.CallToolResult asIs = document(client, smallId, null);
    assertThat(asIs.content()).hasSize(2);
    McpSchema.ImageContent image = (McpSchema.ImageContent) asIs.content().get(1);
    assertThat(image.mimeType()).isEqualTo("image/png");
    assertThat(Base64.getDecoder().decode(image.data())).isEqualTo(small);

    McpSchema.ImageContent scaled =
        (McpSchema.ImageContent) document(client, largeId, null).content().get(1);
    BufferedImage large = decoded(scaled);
    assertThat(large.getWidth()).isEqualTo(1500);
    assertThat(large.getHeight()).isEqualTo(1000);
  }

  /** Calls {@code get_document}, with {@code pages} when not {@code null}. */
  private static McpSchema.CallToolResult document(
      McpSyncClient client, UUID id, List<Integer> pages) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("documentId", id.toString());
    if (pages != null) {
      arguments.put("pages", pages);
    }
    return client.callTool(new McpSchema.CallToolRequest("get_document", arguments));
  }

  /**
   * Uploads a Document «Анализ» of 2 December 2026 to the card ({@code personField} {@code
   * memberId} or {@code childId}), on the Illness event when given; returns its id.
   */
  private static UUID upload(
      Browser member, String personField, String person, byte[] file, UUID illnessEventId)
      throws Exception {
    UUID id = UUID.randomUUID();
    Map<String, String> form = new HashMap<>();
    form.put("id", id.toString());
    form.put(personField, person);
    form.put("title", "Анализ");
    form.put("date", "2026-12-02");
    if (illnessEventId != null) {
      form.put("illnessEventId", illnessEventId.toString());
    }
    member
        .postMultipart("/api/documents", form, new MockMultipartFile("file", "file", "", file))
        .andExpect(status().isCreated());
    return id;
  }

  /** A two-page PDF with a text layer. */
  static byte[] textPdf() throws IOException {
    return textPdf(List.of("Blood test: Hemoglobin 128 g/L", "Blood test: Leukocytes 6.1"));
  }

  /** A PDF with a text layer: a page of each line. */
  static byte[] textPdf(List<String> pages) throws IOException {
    return textPdf(pages, 1);
  }

  /** A PDF with a text layer: a page of each line, written {@code times} times down the page. */
  static byte[] textPdf(List<String> pages, int times) throws IOException {
    try (PDDocument pdf = new PDDocument()) {
      for (String line : pages) {
        PDPage page = new PDPage(PDRectangle.A4);
        pdf.addPage(page);
        try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
          content.beginText();
          content.setFont(new PDType1Font(Standard14Fonts.FontName.COURIER), 7);
          content.setLeading(9);
          content.newLineAtOffset(36, 780);
          for (int i = 0; i < times; i++) {
            content.showText(line);
            content.newLine();
          }
          content.endText();
        }
      }
      return saved(pdf);
    }
  }

  /** A PDF of A4 pages that are only images, as a scanner makes them. */
  static byte[] scannedPdf(int pages) throws IOException {
    try (PDDocument pdf = new PDDocument()) {
      BufferedImage scan = new BufferedImage(200, 283, BufferedImage.TYPE_INT_RGB);
      Graphics2D graphics = scan.createGraphics();
      graphics.setColor(Color.WHITE);
      graphics.fillRect(0, 0, 200, 283);
      graphics.setColor(Color.BLACK);
      graphics.fillRect(20, 20, 160, 10);
      graphics.dispose();
      PDImageXObject image = LosslessFactory.createFromImage(pdf, scan);
      for (int i = 0; i < pages; i++) {
        PDPage page = new PDPage(PDRectangle.A4);
        pdf.addPage(page);
        try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
          content.drawImage(image, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
        }
      }
      return saved(pdf);
    }
  }

  static byte[] png(int width, int height) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  private static byte[] saved(PDDocument pdf) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    pdf.save(out);
    return out.toByteArray();
  }

  private static BufferedImage decoded(McpSchema.ImageContent image) throws IOException {
    return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(image.data())));
  }

  /** claude.ai connected by the Member, who turned «Медкарты» «Чтение» on. */
  McpSyncClient withMedical(Browser member) throws Exception {
    return clients.connected(
        member, "family medical offline_access", "family", "medical", "offline_access");
  }

  /** claude.ai asking for {@code medical}, connected by the Member with «Чтение» left off. */
  McpSyncClient withoutMedical(Browser member) throws Exception {
    return clients.connected(member, "family medical offline_access", "family", "offline_access");
  }

  private static List<String> names(List<McpSchema.Tool> tools) {
    return tools.stream().map(McpSchema.Tool::name).toList();
  }
}
