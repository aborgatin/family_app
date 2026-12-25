package io.github.aborgatin.familyapp.mcp.server;

import io.github.aborgatin.familyapp.mcp.oauth.AssistantsIssuer;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The web app's screens a tool's answer links to ({@code url}, spec #167 "Tools"), on the origin
 * Assistants reach the app at. The paths are the web app's routes ({@code web/src/app/routes.tsx}).
 */
@Component
class AppUrls {

  private final String origin;

  AppUrls(AssistantsIssuer issuer) {
    this.origin = issuer.url();
  }

  String child(UUID childId) {
    return origin + "/children/" + childId;
  }

  String list(UUID listId) {
    return origin + "/lists/" + listId;
  }

  String goal(UUID goalId) {
    return origin + "/goals/" + goalId;
  }

  /** The Habits screen, where a Habit's Check-ins are. */
  String habits() {
    return origin + "/goals/habits";
  }

  /** The Monthly review of the month ({@code YYYY-MM}). */
  String review(YearMonth month) {
    return origin + "/goals/reviews/" + month;
  }

  /** A Medical card: the Member's own ({@code /medical}) for {@code null}, else the Child's. */
  String medicalCard(@Nullable UUID childId) {
    return origin + (childId == null ? "" : "/children/" + childId) + "/medical";
  }

  String illness(@Nullable UUID childId, UUID illnessId) {
    return medicalCard(childId) + "/illnesses/" + illnessId;
  }

  /** The card's «Документы». */
  String documents(@Nullable UUID childId) {
    return medicalCard(childId) + "/documents";
  }

  String document(@Nullable UUID childId, UUID documentId) {
    return documents(childId) + "/" + documentId;
  }

  String idea(UUID ideaId) {
    return origin + "/ideas/" + ideaId;
  }

  String folder(UUID folderId) {
    return origin + "/links/folders/" + folderId;
  }

  String link(UUID linkId) {
    return origin + "/links/" + linkId;
  }

  /** The Recipes «Рецепты». */
  String recipes() {
    return origin + "/recipes";
  }

  String recipe(UUID recipeId) {
    return recipes() + "/" + recipeId;
  }

  /** The screen of a Course in «Занятия». */
  String course(UUID courseId) {
    return origin + "/lessons/" + courseId;
  }

  String item(UUID listId, UUID itemId) {
    return list(listId) + "/items/" + itemId;
  }
}
