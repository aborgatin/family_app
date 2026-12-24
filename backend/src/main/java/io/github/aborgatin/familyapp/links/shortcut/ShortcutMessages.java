package io.github.aborgatin.familyapp.links.shortcut;

import io.github.aborgatin.familyapp.error.ApiError;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.links.SeenFolder;
import io.github.aborgatin.familyapp.lists.Visibility;
import java.util.List;
import java.util.Map;

/**
 * The short Russian texts the iOS Shortcut «В Семью» shows as they are (spec #235, ticket #266): it
 * can't map codes itself, so each of its answers carries one (CODING_STANDARDS I1's exceptions).
 * Its own error codes are declared here; the web app never gets them.
 */
final class ShortcutMessages {

  /** No key, a wrong one, or a revoked one. */
  static final String KEY_INVALID = "shortcut_key.invalid";

  static final String RATE_LIMITED = "shortcut.rate_limited";
  static final String NO_FOLDERS = "shortcut.no_folders";
  static final String FOLDER_GONE = "shortcut.folder_gone";
  static final String SEVERAL_ADDRESSES = "shortcut.several_addresses";

  static final String CHOOSE_FOLDER = "Куда сохранить?";

  private static final String OTHER = "Не получилось. Попробуйте ещё раз.";

  private static final Map<String, String> TEXTS =
      Map.ofEntries(
          Map.entry(
              KEY_INVALID, "Ключ не подходит или отозван. Создайте новый в настройках «Семьи»."),
          Map.entry(RATE_LIMITED, "Слишком много запросов. Подождите минуту и попробуйте ещё раз."),
          Map.entry(
              NO_FOLDERS,
              "В «Ссылках» пока нет папок. Создайте папку в «Семье» и попробуйте ещё раз."),
          Map.entry(FOLDER_GONE, "Не сохранено: такой папки больше нет. Попробуйте ещё раз."),
          Map.entry(SEVERAL_ADDRESSES, "Не сохранено: здесь несколько адресов, а нужен один."),
          Map.entry("link.address_invalid", "Не сохранено: здесь нет адреса сайта."),
          Map.entry("link.video_unsupported", "Не сохранено: подойдёт только видео MP4 или MOV."),
          Map.entry("link.video_too_large", "Не сохранено: видео слишком большое."),
          Map.entry(
              "link.video_busy",
              "Сейчас загружаются другие видео. Попробуйте через несколько минут."));

  /** What {@code validation.failed} can be about: a text over its limit, or no video. */
  private static final Map<String, String> FIELDS =
      Map.of(
          "note",
          "Не сохранено: заметка слишком длинная.",
          "address",
          "Не сохранено: адрес слишком длинный.",
          "file",
          "Не сохранено: здесь нет видео.");

  private ShortcutMessages() {}

  static String saved(String folder) {
    return "Сохранено в «" + folder + "»";
  }

  /** A Folder's name with its Visibility, to tell it from another of the same name. */
  static String withVisibility(SeenFolder folder) {
    return folder.name() + (folder.visibility() == Visibility.PRIVATE ? " · личная" : " · общая");
  }

  /** The text of an error; a general one for a code the Shortcut can do nothing about. */
  static String of(ApiError error) {
    if (error.params().get("errors") instanceof List<?> errors
        && !errors.isEmpty()
        && errors.get(0) instanceof Map<?, ?> first
        && (FieldErrors.TOO_LONG.equals(first.get("code")) || "file".equals(first.get("field")))) {
      return FIELDS.getOrDefault(String.valueOf(first.get("field")), OTHER);
    }
    return TEXTS.getOrDefault(error.code(), OTHER);
  }
}
