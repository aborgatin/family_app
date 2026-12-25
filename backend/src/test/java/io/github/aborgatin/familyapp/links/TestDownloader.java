package io.github.aborgatin.familyapp.links;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The downloader as the app sees it (#268): no cookies, only its key, asking for jobs and reporting
 * them. The program itself is {@code downloader/}, tested there against a fake app.
 */
record TestDownloader(MockMvc mvc, String key, String ip) {

  static final String JOBS = "/api/downloader/jobs";

  /** The home downloader's page jobs (#317). */
  static final String PAGES = "/api/downloader/pages";

  /** The key a test's app is configured with. */
  static final String KEY = "tests-only-downloader-key-of-32-characters";

  /** The home downloader's (#269), where a test sets one up. */
  static final String HOME_KEY = "tests-only-home-downloader-key-of-32-characters";

  /** The Member of this device asks for the Link's video. */
  static void askFor(Browser device, UUID link) throws Exception {
    device
        .postJson("/api/links/videos/downloads", "{\"linkId\":\"%s\"}".formatted(link))
        .andExpect(status().isNoContent());
  }

  static TestDownloader of(MockMvc mvc) {
    return with(mvc, KEY);
  }

  static TestDownloader atHome(MockMvc mvc) {
    return with(mvc, HOME_KEY);
  }

  static TestDownloader with(MockMvc mvc, String key) {
    return new TestDownloader(mvc, key, Browser.newDeviceIp());
  }

  /** The next job as answered, or {@code null} when there is none. */
  Map<String, Object> take() throws Exception {
    return take(JOBS);
  }

  /** The first step of the next page job as answered, or {@code null} when there is none. */
  Map<String, Object> takePage() throws Exception {
    return take(PAGES);
  }

  private Map<String, Object> take(String jobs) throws Exception {
    MockHttpServletResponse answer =
        send(MockMvcRequestBuilders.post(jobs)).andReturn().getResponse();
    if (answer.getStatus() == HttpStatus.NO_CONTENT.value()) {
      return null;
    }
    if (answer.getStatus() != HttpStatus.OK.value()) {
      throw new AssertionError("Taking a job answered " + answer.getStatus());
    }
    return JsonPath.read(answer.getContentAsString(), "$");
  }

  /** The id of the next job, which there must be. */
  String takeId() throws Exception {
    Map<String, Object> job = take();
    if (job == null) {
      throw new AssertionError("There is no job");
    }
    return (String) job.get("id");
  }

  /** Says that it is still at the job and, with {@code video}, that a video is being downloaded. */
  ResultActions going(String jobId, boolean video) throws Exception {
    return send(
        MockMvcRequestBuilders.post(JOBS + "/" + jobId + "/going")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"video\":" + video + "}"));
  }

  ResultActions result(String jobId, String result) throws Exception {
    return send(
        MockMvcRequestBuilders.post(JOBS + "/" + jobId + "/result")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"result\":\"" + result + "\"}"));
  }

  ResultActions upload(String jobId, byte[] file) throws Exception {
    return send(
        MockMvcRequestBuilders.post(JOBS + "/" + jobId + "/video")
            .contentType("video/mp4")
            .content(file));
  }

  /** Says what the address of this step of a page job answered. */
  ResultActions answerPage(Map<String, Object> step, HomeComputer.Answer answer) throws Exception {
    MockHttpServletRequestBuilder request =
        MockMvcRequestBuilders.post(PAGES + "/" + step.get("id") + "/" + step.get("step"))
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header("Site-Answer", answer.said())
            .header("Site-Address", answer.address())
            .content(answer.body());
    if (answer.contentType() != null) {
      request.header("Site-Content-Type", answer.contentType());
    }
    return send(request);
  }

  /** Takes the next job, which there must be, and brings its video, which the app keeps. */
  void bringNext(byte[] file) throws Exception {
    upload(takeId(), file).andExpect(status().isNoContent());
  }

  ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
    return KeyedCalls.send(mvc, key, ip, request);
  }
}
