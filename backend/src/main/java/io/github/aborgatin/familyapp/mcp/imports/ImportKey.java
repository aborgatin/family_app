package io.github.aborgatin.familyapp.mcp.imports;

import java.util.UUID;

/**
 * Which Assistant import: a Member's, through one Assistant (its code), with one {@code importId}.
 * Another Member's or Assistant's import with the same id is another import.
 */
public record ImportKey(UUID memberId, String assistant, String importId) {}
