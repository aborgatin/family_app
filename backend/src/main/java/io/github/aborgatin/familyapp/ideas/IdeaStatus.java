package io.github.aborgatin.familyapp.ideas;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.Locale;

/**
 * The Idea status (GLOSSARY): «Новая», «Обсуждаем», «В работе», «Готово» or «Не будем». On the wire
 * and in the {@code idea.status} column it is the lowercase name, {@code in_progress} for {@link
 * #IN_PROGRESS}.
 */
public enum IdeaStatus {
  /** Every Idea starts here; only while it is here does its author change or delete it. */
  NEW,
  DISCUSSING,
  IN_PROGRESS,
  DONE,
  /** Set only by a comment that declines the Idea (ticket #192), never pushed as a status. */
  DECLINED;

  /** The lowercase name the app and the database use. */
  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** The status named {@code wire}; an {@link IllegalArgumentException} for any other text. */
  static IdeaStatus ofWire(String wire) {
    return Arrays.stream(values())
        .filter(status -> status.wire().equals(wire))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Not an Idea status: " + wire));
  }

  /** Stores the status as its {@link #wire()} name. */
  @Converter
  static class Column implements AttributeConverter<IdeaStatus, String> {

    @Override
    public String convertToDatabaseColumn(IdeaStatus status) {
      return status.wire();
    }

    @Override
    public IdeaStatus convertToEntityAttribute(String wire) {
      return ofWire(wire);
    }
  }
}
