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
    try {
      String parts = json.writeValueAsString(posts(posts.toArray(String[]::new)));
      jdbc.update(
          "INSERT INTO kept_page (id, link_id, author, parts) VALUES (?, ?, ?, ?::jsonb)",
          UUID.randomUUID(),
          linkId,
          author,
          parts);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
    jdbc.update(
        "UPDATE link SET kept_posts = ?, kept_pictures = 0, kept_incomplete = FALSE WHERE id = ?",
        posts.size(),
        linkId);
  }
}
