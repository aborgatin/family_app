package io.github.aborgatin.familyapp.links;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Kept pages as the server stores them, for tests of what comes after a page was read. */
public final class KeptPageRows {

  private static final ObjectMapper json = new ObjectMapper();

  private KeptPageRows() {}

  /** The parts of a Kept page with these posts, as stored and as the pull sends them. */
  static List<Map<String, Object>> posts(String... texts) {
    return Arrays.stream(texts)
        .map(text -> Map.<String, Object>of("kind", "POST", "text", text))
        .toList();
  }

  /** Gives the Link a Kept page of this author's posts, with what the Link says of it. */
  public static void insert(JdbcTemplate jdbc, UUID linkId, String author, List<String> posts) {
    insert(jdbc, linkId, author, posts(posts.toArray(String[]::new)), posts.size());
  }

  /** Gives the Link a kept article of these paragraphs, which has no posts. */
  static void insertArticle(
      JdbcTemplate jdbc, UUID linkId, String author, List<String> paragraphs) {
    List<Map<String, Object>> parts =
        paragraphs.stream()
            .map(text -> Map.<String, Object>of("kind", "PARAGRAPH", "text", text))
            .toList();
    insert(jdbc, linkId, author, parts, 0);
  }

  private static void insert(
      JdbcTemplate jdbc, UUID linkId, String author, List<Map<String, Object>> parts, int posts) {
    try {
      jdbc.update(
          "INSERT INTO kept_page (id, link_id, author, parts) VALUES (?, ?, ?, ?::jsonb)",
          UUID.randomUUID(),
          linkId,
          author,
          json.writeValueAsString(parts));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
    jdbc.update(
        "UPDATE link SET kept_posts = ?, kept_pictures = 0, kept_incomplete = FALSE WHERE id = ?",
        posts,
        linkId);
  }

  /**
   * The page of the Link was asked for before now, and is still to be read: here, or at home in the
   * state {@link PageState#WAITING_FOR_HOME}, where it has all of its time left.
   */
  static void queue(JdbcTemplate jdbc, UUID linkId, String address, PageState state) {
    jdbc.update("UPDATE link SET page_state = ? WHERE id = ?", state.name(), linkId);
    jdbc.update(
        "INSERT INTO pending_kept_page (link_id, address, due_at) VALUES (?, ?, now() - interval '1 year')",
        linkId,
        address);
    if (state == PageState.WAITING_FOR_HOME) {
      jdbc.update(
          """
          UPDATE pending_kept_page SET for_home = TRUE, gives_up_at = now() + interval '10 years'
          WHERE link_id = ?
          """,
          linkId);
    }
  }
}
