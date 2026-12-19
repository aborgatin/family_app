package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The {@code area_rating} table of the sync push and pull (spec #151 "Rating and the wheel", ticket
 * #156): a Member's 1–10 for one of their Life areas in the current or the previous month. One live
 * rating per Life area and month: a new one replaces it.
 */
@Service
class AreaRatingService implements SyncableTable {

  private final AreaRatingRepository ratings;
  private final LifeAreaRepository areas;
  private final Clock clock;

  AreaRatingService(AreaRatingRepository ratings, LifeAreaRepository areas, Clock clock) {
    this.ratings = ratings;
    this.areas = areas;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "area_rating";
  }

  /**
   * An upsert of an unknown id creates the pusher's rating ({@code lifeAreaId}, {@code month} and
   * {@code value} required), soft-deleting the live rating of that Life area and month another
   * device wrote; of a known one changes its {@code value} (the Life area and month stay). A delete
   * soft-deletes it. Delete wins. The value is a whole number from 1 to 10 ({@code
   * area_rating.value_out_of_range}); the month, written {@code YYYY-MM}, the current or the
   * previous one ({@code area_rating.month_out_of_range}), also for a change or a delete. A rating
   * of a deleted Life area is ignored; of another Member's, or of none, {@code goals.not_found}, as
   * is any operation on another Member's rating.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<AreaRating> existing = ratings.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("areaRatingId", operation.id());
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<AreaRating> existing) {
    FieldErrors errors = new FieldErrors();
    UUID lifeAreaId = null;
    YearMonth month = null;
    if (existing.isEmpty()) {
      lifeAreaId = errors.requiredUuid("lifeAreaId", operation.text("lifeAreaId"));
      month = errors.requiredParsed("month", operation.text("month"), YearMonth::parse);
    }
    Double value = operation.number("value");
    if ((existing.isEmpty() || operation.has("value")) && value == null) {
      errors.add("value", FieldErrors.REQUIRED);
    }
    errors.throwIfAny();
    if (existing.isEmpty()) {
      UUID areaId = lifeAreaId;
      LifeArea area =
          areas
              .findById(areaId)
              .filter(found -> found.owner().visibleTo(operation.memberId()))
              .orElseThrow(() -> Owner.notFound("lifeAreaId", areaId));
      if (area.deleted()) {
        return Outcome.IGNORED;
      }
    }
    if (value != null) {
      checkValue(value);
    }
    if (existing.isPresent()) {
      AreaRating rating = existing.get();
      checkMonth(YearMonth.parse(rating.month()));
      if (value != null) {
        rating.rate(value.intValue());
      }
      ratings.saveAndFlush(rating);
      return Outcome.APPLIED;
    }
    checkMonth(month);
    // Saving again replaces: another device's rating of the same month goes.
    ratings
        .findByLifeAreaIdAndMonthAndDeletedFalse(lifeAreaId, month.toString())
        .ifPresent(this::markDeleted);
    ratings.saveAndFlush(
        new AreaRating(
            operation.id(),
            new Owner(operation.memberId()),
            lifeAreaId,
            month.toString(),
            value.intValue()));
    return Outcome.APPLIED;
  }

  private Outcome delete(AreaRating rating) {
    checkMonth(YearMonth.parse(rating.month()));
    markDeleted(rating);
    return Outcome.APPLIED;
  }

  /**
   * Soft-deletes the Life area's ratings, of every month: called by {@code LifeAreaService} when it
   * deletes the Life area, in the same push.
   */
  void deleteRatingsOf(UUID lifeAreaId) {
    ratings.findByLifeAreaIdAndDeletedFalse(lifeAreaId).forEach(this::markDeleted);
  }

  private void markDeleted(AreaRating rating) {
    rating.markDeleted();
    ratings.saveAndFlush(rating);
  }

  private static void checkValue(double value) {
    if (value != Math.rint(value) || value < 1 || value > 10) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "area_rating.value_out_of_range");
    }
  }

  /**
   * The current or the previous month, in the installation's time zone with a day's leeway either
   * way: a Member a day behind may still rate the month before last on the 1st, and a Member a day
   * ahead the next month on the last day.
   */
  private void checkMonth(YearMonth month) {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
    YearMonth behind = YearMonth.from(today.minusDays(1));
    YearMonth ahead = YearMonth.from(today.plusDays(1));
    boolean allowed =
        Stream.of(behind, behind.minusMonths(1), ahead, ahead.minusMonths(1))
            .anyMatch(month::equals);
    if (!allowed) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "area_rating.month_out_of_range");
    }
  }

  /** Only the Member's own ratings: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        ratings.findByVersionGreaterThan(version).stream()
            .filter(rating -> rating.owner().visibleTo(memberId))
            .toList(),
        (rating, fields) -> {
          fields.put("memberId", rating.owner().memberId());
          fields.put("lifeAreaId", rating.lifeAreaId());
          fields.put("month", rating.month());
          fields.put("value", rating.value());
        });
  }
}
