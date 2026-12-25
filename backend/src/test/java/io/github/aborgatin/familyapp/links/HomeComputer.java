package io.github.aborgatin.familyapp.links;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.lang.Nullable;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The computer at home as the app sees it (#317): the home downloader asking for page jobs, and
 * what each address answers there, which may be another thing than it answers the server.
 */
final class HomeComputer {

  /** What the program says of an address: {@code said} is a status, or why there is none. */
  @SuppressWarnings("ArrayRecordComponent") // Handed over, never compared.
  record Answer(String said, String address, @Nullable String contentType, byte[] body) {}

  final TestDownloader downloader;

  /** The addresses the app had it get, in order. */
  final List<String> asked = new ArrayList<>();

  private final Map<String, Answer> answers = new HashMap<>();

  HomeComputer(MockMvc mvc) {
    this.downloader = TestDownloader.atHome(mvc);
  }

  void gives(String address, String html) {
    gives(address, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
  }

  void gives(String address, String contentType, byte[] body) {
    answers.put(address, new Answer("200", address, contentType, body));
  }

  /** The address leads to another, which answers with this page. */
  void leads(String address, String to, String html) {
    answers.put(address, new Answer("200", to, "text/html", html.getBytes(StandardCharsets.UTF_8)));
  }

  /**
   * The address has nothing: {@code said} is a status, {@code REFUSED} or {@code NO_CONNECTION}.
   */
  void says(String address, String said) {
    answers.put(address, new Answer(said, address, null, new byte[0]));
  }

  Answer answerTo(Map<String, Object> step) {
    String address = (String) step.get("address");
    if (address == null) { // Only to go on.
      return new Answer("REFUSED", "", null, new byte[0]);
    }
    asked.add(address);
    return answers.getOrDefault(address, new Answer("404", address, null, new byte[0]));
  }

  /** Does the next page job, which there must be, to its end; how it ended, as the app says. */
  String finishNext() throws Exception {
    Map<String, Object> step = downloader.takePage();
    assertThat(step).as("a page job").isNotNull();
    return finish(step);
  }

  /** Goes on with the job from this step to its end. */
  String finish(Map<String, Object> step) throws Exception {
    Map<String, Object> next = step;
    for (int i = 0; i < 300; i++) {
      Map<String, Object> said = answer(next, answerTo(next));
      if (said.get("result") != null) {
        assertThat(said.get("next")).isNull();
        return (String) said.get("result");
      }
      next = next(said);
    }
    throw new AssertionError("The job never ends");
  }

  /** Answers one step; what the app said to it. */
  Map<String, Object> answer(Map<String, Object> step, Answer answer) throws Exception {
    MockHttpServletResponse response =
        downloader.answerPage(step, answer).andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(200);
    return JsonPath.read(response.getContentAsString(), "$");
  }

  @SuppressWarnings("unchecked") // JsonPath returns the JSON objects as Maps.
  static Map<String, Object> next(Map<String, Object> said) {
    return (Map<String, Object>) said.get("next");
  }
}
