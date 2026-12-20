package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;

/**
 * The months an Area rating or a Monthly review may be written for: the current or the previous
 * month (spec #151 "Server validation").
 */
final class ReviewableMonth {

  private ReviewableMonth() {}

  /**
   * Rejects {@code month} with {@code area_rating.month_out_of_range} unless it is the current or
   * the previous month in the installation's time zone with a day's leeway either way: a Member a
   * day behind may still write the month before last on the 1st, and a Member a day ahead the next
   * month on the last day.
   */
  static void check(YearMonth month, Clock clock) {
    LocalDate today = InstallationDay.today(clock);
    YearMonth behind = YearMonth.from(today.minusDays(1));
    YearMonth ahead = YearMonth.from(today.plusDays(1));
    boolean allowed =
        Stream.of(behind, behind.minusMonths(1), ahead, ahead.minusMonths(1))
            .anyMatch(month::equals);
    if (!allowed) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "area_rating.month_out_of_range");
    }
  }
}
