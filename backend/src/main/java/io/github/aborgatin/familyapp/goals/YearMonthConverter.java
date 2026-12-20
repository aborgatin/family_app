package io.github.aborgatin.familyapp.goals;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.YearMonth;
import org.springframework.lang.Nullable;

/**
 * A calendar month stored as its {@code YYYY-MM} text (the {@code month} of {@code area_rating} and
 * {@code monthly_review}), so entities and repositories use {@link YearMonth}.
 */
@Converter
class YearMonthConverter implements AttributeConverter<YearMonth, String> {

  @Override
  @Nullable
  public String convertToDatabaseColumn(@Nullable YearMonth month) {
    return month == null ? null : month.toString();
  }

  @Override
  @Nullable
  public YearMonth convertToEntityAttribute(@Nullable String month) {
    return month == null ? null : YearMonth.parse(month);
  }
}
