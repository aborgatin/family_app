package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.link;
import static io.github.aborgatin.familyapp.LinkOperations.linksShown;
import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.LessonOperations;
import io.github.aborgatin.familyapp.MedicalOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The push payload contract (ticket #114): for each example the service worker's tests read, {@code
 * web/src/serviceWorker/fixtures/*.json} (the build copies them to {@code push/fixtures/} on the
 * test classpath), what Members do makes the server send exactly that JSON. An example without a
 * scenario here fails. Members act through the sync push, their Assistant through {@link Writes};
 * pushes are observed on the fake gateway.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({
  PostgresTestcontainer.class,
  TestClock.Config.class,
  FakePushGateway.Config.class,
  AnnouncementsTest.Catalog.class
})
class PushPayloadExamplesTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  /** The ids in the examples' urls. */
  static final UUID LIST = UUID.fromString("11111111-1111-4111-8111-111111111111");

  static final UUID ITEM = UUID.fromString("22222222-2222-4222-8222-222222222222");
  static final UUID CHILD = UUID.fromString("33333333-3333-4333-8333-333333333333");
  static final UUID ILLNESS = UUID.fromString("44444444-4444-4444-8444-444444444444");
  static final UUID IDEA = UUID.fromString("55555555-5555-4555-8555-555555555555");

  static final UUID FOLDER = UUID.fromString("66666666-6666-4666-8666-666666666666");

  static final UUID COURSE = UUID.fromString("77777777-7777-4777-8777-777777777777");

  static final UUID MEDICINE = UUID.randomUUID();

  static final LocalDate TODAY = LocalDate.of(2026, 11, 15);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;
  @Autowired Writes writes;

  Browser anna;
  Browser boris;
  UUID annaId;
  UUID borisId;

  @BeforeEach
  void annaAndBorisHaveTheSwitchOnAndAPhoneEach() throws Exception {
    FreshInstallation.reset(jdbc);
    AnnouncementsTest.Catalog.ENTRIES.clear();
    gateway.reset();
    clock.set(LocalDateTime.of(2026, 11, 15, 8, 0).atZone(clock.getZone()).toInstant());
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = UUID.fromString(SyncRequests.memberId(anna));
    borisId = UUID.fromString(SyncRequests.memberId(boris));
    for (Browser device : new Browser[] {anna, boris}) {
      PushDevices.switchNotifications(device, true);
    }
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    step.run(); // an existing installation: a step has run before
  }

  @ParameterizedTest
  @MethodSource("examples")
  void theServerSendsExactlyTheExample(String name) throws Exception {
    String recipient = act(name);

    gateway.awaitPush(push -> push.endpoint().equals(recipient));
    assertThat(gateway.pushes())
        .filteredOn(push -> push.endpoint().equals(recipient))
        .extracting(FakePushGateway.Push::payloadJson)
        .containsExactly(example(name));
  }

  /** Does what makes the server send the example, its only push to the phone this returns. */
  private String act(String name) throws Exception {
    return switch (name) {
      case "notificationOneItem" -> {
        shoppingList();
        pushApplied(boris, add(ITEM, LIST, "Молоко"));
        yield sendBatchToAnna();
      }
      case "notificationThreeItems" -> {
        shoppingList();
        addAsBoris("Молоко", "Хлеб", "Сыр");
        yield sendBatchToAnna();
      }
      case "notificationMoreItemsThanNames" -> {
        shoppingList();
        addAsBoris("Молоко", "Хлеб", "Сыр", "Масло", "Яйца", "Чай", "Сахар");
        yield sendBatchToAnna();
      }
      case "notificationWishes" -> {
        pushApplied(anna, list(LIST, "Мечты", "WISH", "SHARED"));
        addAsBoris("Книга", "Лампа", "Плед", "Кружка", "Пазл");
        yield sendBatchToAnna();
      }
      case "notificationThroughAssistant" -> {
        shoppingList();
        writes.push(
            borisId,
            "Claude",
            List.of(BatchesTest.addition(LIST, "Молоко"), BatchesTest.addition(LIST, "Хлеб")));
        yield sendBatchToAnna();
      }
      case "notificationAssignedItem" -> {
        todoList();
        pushApplied(anna, add(ITEM, LIST, "Купить подарок"));
        pushApplied(boris, BatchesTest.assign(ITEM, annaId));
        yield sendBatchToAnna();
      }
      case "notificationAssignedItems" -> {
        todoList();
        UUID call = UUID.randomUUID();
        pushApplied(anna, add(ITEM, LIST, "Купить подарок"), add(call, LIST, "Позвонить маме"));
        pushApplied(boris, BatchesTest.assign(ITEM, annaId), BatchesTest.assign(call, annaId));
        yield sendBatchToAnna();
      }
      case "notificationAddedAndAssigned" -> {
        todoList();
        addAsBoris("Позвонить маме", "Забрать посылку");
        pushApplied(boris, add(ITEM, LIST, "Купить подарок"), BatchesTest.assign(ITEM, annaId));
        yield sendBatchToAnna();
      }
      case "reminder" -> {
        todoList();
        dueToday("10:00");
        yield runStepForAnna(Duration.ofHours(2));
      }
      case "reminderWithoutTime" -> {
        todoList();
        dueToday(null);
        yield runStepForAnna(Duration.ofHours(1)); // 09:00, the default morning time
      }
      case "monthReminder" -> {
        MonthReminderTest.switchGoals(anna, true);
        pushApplied(
            anna,
            SyncRequests.upsert(
                "life_area", UUID.randomUUID(), "{\"name\":\"Спорт\",\"position\":1}"));
        later(Duration.ofDays(16)); // 1 December, 08:00
        yield runStepForAnna(Duration.ofHours(1));
      }
      case "courseReminder" -> {
        course("childId", child(), "Плавание", ",\"packageSum\":120");
        yield runStepForAnna(Duration.ofHours(1));
      }
      case "courseReminderInDebt" -> {
        course("childId", child(), "Плавание", ",\"packageSum\":120,\"alreadyPaid\":-1");
        yield runStepForAnna(Duration.ofHours(1));
      }
      case "courseReminderOwn" -> {
        course("memberId", annaId, "Керамика", "");
        yield runStepForAnna(Duration.ofHours(1));
      }
      case "announcement" -> {
        AnnouncementsTest.announce(
            "Новое: медицинские карты", "Прививки и визиты к врачу", "/children");
        yield runStepForAnna(Duration.ofMinutes(1));
      }
      case "dose" -> {
        illnessAndMedicine();
        pushApplied(
            anna,
            MedicalOperations.doseOn(
                UUID.randomUUID(), ILLNESS, MEDICINE, TODAY.toString(), "07:30", "5 мл", null));
        yield BORIS_PHONE;
      }
      case "doseThroughAssistant" -> {
        illnessAndMedicine();
        writes.push(
            borisId,
            "Claude",
            List.of(
                Write.upsert(
                    "illness_event",
                    UUID.randomUUID(),
                    Map.of(
                        "illnessId",
                        ILLNESS.toString(),
                        "kind",
                        "MEDICINE_DOSE",
                        "date",
                        TODAY.toString(),
                        "time",
                        "07:30",
                        "medicineId",
                        MEDICINE.toString(),
                        "amount",
                        "5 мл"))));
        yield ANNA_PHONE;
      }
      case "ideaNew" -> {
        IdeaNotificationsTest.developer(boris, true);
        annasIdea();
        yield BORIS_PHONE;
      }
      case "ideaComment" -> {
        // To a participant who isn't the author: Boris joined the Discussion before.
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.comment(IDEA, "Хорошая идея"));
        pushApplied(anna, IdeaNotificationsTest.comment(IDEA, "Давай обсудим"));
        yield BORIS_PHONE;
      }
      case "ideaQuestion" -> {
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.comment(IDEA, "Кому подарки?", true, false));
        yield ANNA_PHONE;
      }
      case "ideaDecline" -> {
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.comment(IDEA, "Уже есть в Списках", false, true));
        yield ANNA_PHONE;
      }
      case "ideaStatusNew" -> {
        annasIdea();
        pushApplied(anna, IdeaNotificationsTest.move(IDEA, "discussing")); // her own: no push
        pushApplied(boris, IdeaNotificationsTest.move(IDEA, "new"));
        yield ANNA_PHONE;
      }
      case "ideaStatusDiscussing" -> {
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.move(IDEA, "discussing"));
        yield ANNA_PHONE;
      }
      case "ideaStatusDone" -> {
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.move(IDEA, "done"));
        yield ANNA_PHONE;
      }
      case "ideaStatusInProgress" -> {
        annasIdea();
        pushApplied(boris, IdeaNotificationsTest.move(IDEA, "in_progress"));
        yield ANNA_PHONE;
      }
      case "ideaThroughAssistant" -> {
        annasIdea();
        writes.push(
            borisId,
            "Claude",
            List.of(Write.upsert("idea", IDEA, Map.of("status", "in_progress"))));
        yield ANNA_PHONE;
      }
      case "linksOne" -> {
        cinemaFolder();
        pushApplied(boris, LinkNotificationsTest.titled(FOLDER, "Дюна", null));
        yield sendBatchToAnna();
      }
      case "linksMoreThanNames" -> {
        cinemaFolder();
        pushApplied(
            boris,
            LinkNotificationsTest.titled(FOLDER, "Дюна", null),
            LinkNotificationsTest.titled(FOLDER, "Посмотреть вместе", null),
            link(UUID.randomUUID(), FOLDER, "https://example.com/film"),
            link(UUID.randomUUID(), FOLDER, "https://example.com/4"),
            link(UUID.randomUUID(), FOLDER, "https://example.com/5"));
        yield sendBatchToAnna();
      }
      case "linksThroughAssistant" -> {
        cinemaFolder();
        writes.push(
            borisId,
            "Claude",
            List.of(
                LinkNotificationsTest.addition(FOLDER, "Дюна"),
                LinkNotificationsTest.addition(FOLDER, "Пустыня")));
        yield sendBatchToAnna();
      }
      default -> throw new IllegalStateException("no scenario sends the example " + name);
    };
  }

  // --- the examples ---

  /** The names of the example files, without {@code .json}. */
  static Stream<String> examples() {
    URL folder = PushPayloadExamplesTest.class.getResource("/push/fixtures");
    if (folder == null) {
      throw new IllegalStateException("no push payload examples on the test classpath");
    }
    try (Stream<Path> files = Files.list(Path.of(folder.toURI()))) {
      return files
          .map(file -> file.getFileName().toString().replaceFirst("\\.json$", ""))
          .sorted()
          .toList()
          .stream();
    } catch (IOException | URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  static JsonNode example(String name) {
    try (InputStream in =
        PushPayloadExamplesTest.class.getResourceAsStream("/push/fixtures/" + name + ".json")) {
      return FakePushGateway.json(new String(in.readAllBytes(), UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // --- helpers ---

  void shoppingList() throws Exception {
    pushApplied(anna, list(LIST, "Продукты", "SHOPPING", "SHARED"));
  }

  void todoList() throws Exception {
    pushApplied(anna, list(LIST, "Дом", "TODO", "SHARED"));
  }

  /** Anna's Shared Folder «Кино», with «Ссылки» turned on for her. */
  void cinemaFolder() throws Exception {
    pushApplied(anna, linksShown(true), folder(FOLDER, "Кино", "SHARED"));
  }

  void addAsBoris(String... names) throws Exception {
    for (String name : names) {
      pushApplied(boris, add(UUID.randomUUID(), LIST, name));
    }
  }

  /**
   * Anna adds the Item, so its Notification goes to Boris alone and Anna gets the Reminder only.
   */
  void dueToday(String time) throws Exception {
    pushApplied(
        anna,
        SyncRequests.upsert(
            "item", ITEM, RemindersTest.dueFields(LIST, "Оплатить свет", TODAY, time)));
  }

  /** The Child Маша with an Illness, and a Medicine. */
  void illnessAndMedicine() throws Exception {
    child();
    pushApplied(
        anna,
        MedicalOperations.illnessOf("childId", CHILD, ILLNESS, "ОРВИ"),
        MedicalOperations.medicine(MEDICINE, "Ибупрофен 20 мг/мл"));
  }

  /** The Child Маша; returns her id. */
  UUID child() throws Exception {
    pushApplied(
        anna, SyncRequests.upsert("child", CHILD, "{\"name\":\"Маша\",\"color\":\"coral\"}"));
    return CHILD;
  }

  /** A Course with its first Lesson today; {@code more} starts with a comma. */
  void course(String personField, UUID person, String name, String more) throws Exception {
    String today = TODAY.toString();
    pushApplied(
        anna,
        LessonOperations.courseWith(personField, person, COURSE, name, today, more),
        LessonOperations.schedule(
            NameBasedId.of(COURSE, today), COURSE, today, TODAY.getDayOfWeek().getValue()));
  }

  void annasIdea() throws Exception {
    pushApplied(anna, IdeaNotificationsTest.idea(IDEA, annaId.toString(), "Подарки"));
  }

  /** The Batch's 2 quiet minutes pass and the step sends it; returns Anna's phone. */
  String sendBatchToAnna() {
    return runStepForAnna(Duration.ofMinutes(2));
  }

  /** Runs the step this much later, which sends Anna the push; returns her phone. */
  String runStepForAnna(Duration afterwards) {
    later(afterwards);
    return ANNA_PHONE;
  }

  /** Moves the clock on and runs the scheduler step, as the schedule would. */
  void later(Duration duration) {
    clock.set(clock.instant().plus(duration));
    step.run();
  }
}
