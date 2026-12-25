package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code course_payment} table of the sync push and pull (spec #330, ticket #334): the Payments
 * of a Course.
 */
@Service
class CoursePaymentService extends CourseTable<CoursePayment> {

  private final Clock clock;

  CoursePaymentService(CoursePaymentRepository payments, VisibleCourses courses, Clock clock) {
    super(payments, courses);
    this.clock = clock;
  }

  @Override
  public String name() {
    return "course_payment";
  }

  /**
   * An upsert of an unknown id records a Payment of the Course it names, by the pushing Member and
   * the Assistant they wrote through, whatever it says of them: {@code lessons} (1–100) and {@code
   * paidDay} are required, {@code sum} (above 0, up to 1 000 000 with two decimals) is optional,
   * {@code currency} is the Package's unless said. An upsert of a known one changes the fields it
   * carries. The day is from a year ago to today, with a day's leeway for a device in another time
   * zone; the day a Payment already has is always kept, however old. Delete wins.
   */
  @Override
  Outcome apply(Operation operation, Course course, Optional<CoursePayment> existing) {
    return Outcome.deleteWins(
        operation, existing, (upsert, payment) -> upsert(upsert, course, payment), this::delete);
  }

  private Outcome upsert(Operation operation, Course course, Optional<CoursePayment> existing) {
    FieldErrors errors = new FieldErrors();
    CoursePayment.Details details =
        details(operation, course, existing.map(CoursePayment::details).orElse(null), errors);
    errors.throwIfAny();
    CoursePayment payment =
        existing.orElseGet(
            () ->
                new CoursePayment(
                    operation.id(), course.id(), operation.memberId(), operation.via()));
    payment.change(details);
    return save(payment);
  }

  /** Only to be used when {@code errors} has none; {@code kept} is {@code null} for a new one. */
  @Nullable
  private CoursePayment.Details details(
      Operation operation,
      Course course,
      @Nullable CoursePayment.Details kept,
      FieldErrors errors) {
    boolean isNew = kept == null;
    Integer lessons =
        isNew || operation.has("lessons")
            ? LessonFields.wholeNumber("lessons", operation, 1, errors)
            : Integer.valueOf(kept.lessons());
    BigDecimal sum =
        isNew || operation.has("sum") ? LessonFields.sum("sum", operation, errors) : kept.sum();
    Course.Currency currency;
    if (operation.has("currency")) {
      currency =
          errors.requiredChoice("currency", operation.text("currency"), Course.Currency.values());
    } else {
      currency = isNew ? course.details().packageCurrency() : kept.currency();
    }
    LocalDate paidDay =
        isNew || operation.has("paidDay")
            ? paidDay(operation, isNew ? null : kept.paidDay(), errors)
            : kept.paidDay();
    return lessons == null ? null : new CoursePayment.Details(lessons, sum, currency, paidDay);
  }

  @Nullable
  private LocalDate paidDay(Operation operation, @Nullable LocalDate kept, FieldErrors errors) {
    LocalDate day = errors.requiredParsed("paidDay", operation.text("paidDay"), LocalDate::parse);
    if (day == null || day.equals(kept)) {
      return day;
    }
    LocalDate today = InstallationTime.today(clock);
    if (day.isAfter(today.plusDays(1)) || day.isBefore(today.minusYears(1).minusDays(1))) {
      errors.add("paidDay", FieldErrors.VALUE_INVALID);
    }
    return day;
  }

  @Override
  void putFields(CoursePayment payment, Map<String, Object> fields) {
    CoursePayment.Details details = payment.details();
    fields.put("lessons", details.lessons());
    fields.put("sum", details.sum());
    fields.put("currency", details.currency().name());
    fields.put("paidDay", details.paidDay().toString());
    fields.put("recordedById", payment.recordedById());
    fields.put("via", payment.via());
  }
}
