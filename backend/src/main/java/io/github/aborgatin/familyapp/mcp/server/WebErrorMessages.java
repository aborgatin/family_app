package io.github.aborgatin.familyapp.mcp.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The web app's Russian message of an error code, for a tool error (spec #167 "Tools"). Read from
 * the web's own files, which the build copies to {@code web-errors/} on the classpath, as it copies
 * the Child color palette: the code → i18n key maps ({@code ERROR_KEYS} in {@code
 * shared/api/errorMessages.ts}, then {@code REJECTION_KEYS} in {@code
 * shared/sync/saveRejection.ts}) and the keys' texts in {@code ru.errors.json}. A code the web
 * shows only by its generic text ({@code errors.generic}, {@code sync.saveRejected}) has none here.
 * {@code {{name}}} in a text is filled with the param {@code name}; a text whose param is missing
 * is not used.
 */
final class WebErrorMessages {

  private static final String FOLDER = "/web-errors/";

  /** The maps' files, in the order a code is looked up. */
  private static final List<String> MAPS = List.of("errorMessages.ts", "saveRejection.ts");

  /** The generic texts: they say nothing of the code. */
  private static final Set<String> GENERIC = Set.of("errors.generic", "sync.saveRejected");

  /**
   * A map entry {@code 'list.owner_only': 'sync.rejected.listOwnerOnly',}, also wrapped onto the
   * next line by Prettier: the same pattern as {@code scripts/check-error-codes.sh}.
   */
  private static final Pattern ENTRY =
      Pattern.compile(
          "^[ \\t]*'([a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+)':\\s*'([A-Za-z0-9_.]+)',?[ \\t]*$",
          Pattern.MULTILINE);

  private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*(\\w+)\\s*}}");

  private final Map<String, String> texts = new HashMap<>();

  /** From {@code ru.errors.json} and the maps' sources, the first map's codes first. */
  WebErrorMessages(ObjectMapper json, String errorTexts, List<String> maps) {
    JsonNode ru;
    try {
      ru = json.readTree(errorTexts);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    for (String map : maps) {
      Matcher entry = ENTRY.matcher(map);
      while (entry.find()) {
        String key = entry.group(2);
        if (texts.containsKey(entry.group(1)) || GENERIC.contains(key)) {
          continue;
        }
        JsonNode text = ru.at("/" + key.replace('.', '/'));
        if (text.isTextual()) {
          texts.put(entry.group(1), text.asText());
        }
      }
    }
  }

  /** The web's files as the build copied them. */
  static WebErrorMessages fromClasspath(ObjectMapper json) {
    return new WebErrorMessages(
        json, read("ru.errors.json"), MAPS.stream().map(WebErrorMessages::read).toList());
  }

  /** The web's message of the code with its params filled in; empty when it has none. */
  Optional<String> message(String code, Map<String, ?> params) {
    String text = texts.get(code);
    if (text == null) {
      return Optional.empty();
    }
    Matcher placeholder = PLACEHOLDER.matcher(text);
    StringBuilder filled = new StringBuilder();
    while (placeholder.find()) {
      Object value = params.get(placeholder.group(1));
      if (value == null) {
        return Optional.empty();
      }
      placeholder.appendReplacement(filled, Matcher.quoteReplacement(value.toString()));
    }
    placeholder.appendTail(filled);
    return Optional.of(filled.toString());
  }

  private static String read(String file) {
    try (InputStream in = WebErrorMessages.class.getResourceAsStream(FOLDER + file)) {
      if (in == null) {
        throw new IllegalStateException("the build copies " + FOLDER + file + " from web/");
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
