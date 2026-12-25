package io.github.aborgatin.familyapp.family;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Children for the other packages and modules: whether a Child exists, for rows that are about a
 * Child (a Child list, a Child field value), its name, for a push that names it, and every Child's
 * name (an Assistant's {@code whoami}), and every Child with their Child profile (an Assistant's
 * {@code get_family}). The Children themselves are written by the push and read by the pull.
 */
@Component
public class Children {

  private final JdbcTemplate jdbc;
  private final Clock clock;

  Children(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Whether a Child with this id was ever created, a deleted one included. */
  public boolean known(UUID id) {
    return count("SELECT count(*) FROM child WHERE id = ?", id) > 0;
  }

  /** Whether the Child with this id is there: created and not deleted. */
  public boolean present(UUID id) {
    return count("SELECT count(*) FROM child WHERE id = ? AND NOT deleted", id) > 0;
  }

  /**
   * Whether a new sync row for {@code person} ({@link Person#of}) is to be stored deleted and
   * {@code ignored}, because its Child was deleted meanwhile: delete wins, and what was pushed with
   * the row is then ignored too. Throws {@code notSeen} when {@code viewer} can't see what is the
   * person's, and {@link #notFound} when the Child was never created.
   */
  public boolean deletedMeanwhile(Person person, UUID viewer, Supplier<ApiException> notSeen) {
    if (!person.visibleTo(viewer)) {
      throw notSeen.get();
    }
    UUID childId = person.childId();
    if (childId == null) {
      return false;
    }
    if (!known(childId)) {
      throw notFound(childId);
    }
    return !present(childId);
  }

  /** The name of the Child with this id while it is there (created and not deleted). */
  public Optional<String> name(UUID id) {
    return jdbc
        .queryForList("SELECT name FROM child WHERE id = ? AND NOT deleted", String.class, id)
        .stream()
        .findFirst();
  }

  /** The Child fields that are there, by id, in their order: their names. */
  public Map<UUID, String> fieldNames() {
    Map<UUID, String> names = new LinkedHashMap<>();
    jdbc.query(
        "SELECT id, name FROM child_field WHERE NOT deleted ORDER BY position, id",
        row -> {
          names.put(row.getObject("id", UUID.class), row.getString("name"));
        });
    return names;
  }

  /** The names of the Children that are there, in alphabetical order. */
  public List<String> names() {
    return jdbc.queryForList(
        "SELECT name FROM child WHERE NOT deleted ORDER BY name, id", String.class);
  }

  /**
   * The Children that are there, in alphabetical order, each with their age today (the
   * installation's day) and their Child profile (the latest value of each Child field that is
   * there, the latest being the one with the highest Version, as on the Child page).
   */
  public List<ChildOverview> overview() {
    LocalDate today = InstallationTime.today(clock);
    List<ProfileRow> values =
        jdbc.query(
            """
            SELECT DISTINCT ON (v.child_id, v.child_field_id)
                   v.child_id, f.id AS field_id, f.name, v.value
            FROM child_field_value v
            JOIN child_field f ON f.id = v.child_field_id AND NOT f.deleted
            WHERE NOT v.deleted
            ORDER BY v.child_id, v.child_field_id, v.version DESC
            """,
            (row, n) ->
                new ProfileRow(
                    row.getObject("child_id", UUID.class),
                    new ChildOverview.ProfileValue(
                        row.getObject("field_id", UUID.class),
                        row.getString("name"),
                        row.getString("value"))));
    List<UUID> fieldOrder =
        jdbc.queryForList(
            "SELECT id FROM child_field WHERE NOT deleted ORDER BY position, id", UUID.class);
    return jdbc.query(
        "SELECT id, name, birthday, color, avatar FROM child WHERE NOT deleted ORDER BY name, id",
        (row, n) -> {
          UUID id = row.getObject("id", UUID.class);
          LocalDate birthday = row.getObject("birthday", LocalDate.class);
          return new ChildOverview(
              id,
              row.getString("name"),
              birthday,
              birthday == null ? null : Period.between(birthday, today).getYears(),
              row.getString("color"),
              row.getString("avatar"),
              values.stream()
                  .filter(value -> value.childId().equals(id) && !value.value().value().isEmpty())
                  .map(ProfileRow::value)
                  .sorted(Comparator.comparingInt(value -> fieldOrder.indexOf(value.fieldId())))
                  .toList());
        });
  }

  private record ProfileRow(UUID childId, ChildOverview.ProfileValue value) {}

  /** The rejection of a row about a Child that was never created: {@code child.not_found}. */
  public static ApiException notFound(UUID id) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "child.not_found", Map.of("childId", id.toString()));
  }

  private int count(String sql, UUID id) {
    Integer count = jdbc.queryForObject(sql, Integer.class, id);
    return count == null ? 0 : count;
  }
}
