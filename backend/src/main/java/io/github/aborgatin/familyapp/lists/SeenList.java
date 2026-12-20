package io.github.aborgatin.familyapp.lists;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A List as one Member sees it ({@link Lists#seenBy}): its name, kind and Visibility, the Child of
 * a Child list and the Goal of a Goal list with its name ({@code null} for other Lists), and how
 * many of its Items are open and Done.
 */
public record SeenList(
    UUID id,
    String name,
    ListKind kind,
    Visibility visibility,
    @Nullable UUID childId,
    @Nullable UUID goalId,
    @Nullable String goalName,
    int open,
    int done) {}
