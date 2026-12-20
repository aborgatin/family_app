package io.github.aborgatin.familyapp.lists;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * An Item as a Member who sees its List reads it ({@link Lists#contents}, {@link
 * Lists#openDueBetween}, {@link Lists#search}): its List, name (the text), Category ({@code null}
 * for the Unnamed category), Description, Due date (day and time, as written), Assignee, Repeat
 * ({@code DAILY}, {@code WEEKLY}, {@code MONTHLY}, {@code YEARLY} or {@code null}), and Done with
 * who marked it and when ({@code null} while open).
 */
public record SeenItem(
    UUID id,
    UUID listId,
    String name,
    @Nullable UUID categoryId,
    @Nullable String description,
    @Nullable LocalDate dueDate,
    @Nullable LocalTime dueTime,
    @Nullable UUID assigneeId,
    @Nullable String repeat,
    boolean done,
    @Nullable UUID doneById,
    @Nullable Instant doneAt) {}
