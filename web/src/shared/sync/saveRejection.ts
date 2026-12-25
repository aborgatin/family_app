import { useSyncExternalStore } from 'react';
import type { ErrorMessage } from '@/shared/api';

/*
 * «Не удалось сохранить» after the server rejected an Outbox operation (spec #3 "Rejected
 * operation"): shown once, app-wide, wherever the Member is when the push answers, whether or not
 * the screen that made the change is still open. The engine records the rejection here; the
 * Member's next change or `dismiss()` hides it.
 */

/**
 * Rejection code → i18n key (I3). The keys read «Не удалось сохранить: …» with the reason; any
 * other code (`validation.failed`, an unknown one) shows plain «Не удалось сохранить».
 */
const REJECTION_KEYS = {
  'list.not_found': 'sync.rejected.listNotFound',
  'list.owner_only': 'sync.rejected.listOwnerOnly',
  'list.kind_immutable': 'sync.rejected.listKindImmutable',
  'list.wish_shared_only': 'sync.rejected.listWishSharedOnly',
  'list.child_not_shopping': 'sync.rejected.listChildNotShopping',
  'list.child_shared_only': 'sync.rejected.listChildSharedOnly',
  'list.child_immutable': 'sync.rejected.listChildImmutable',
  'list.child_not_found': 'sync.rejected.listChildNotFound',
  // A Goal list (#158) is made by the app with its Goal, a Private Todo list that never changes
  // Goal: never offered otherwise, but each its own reason, like a Child list's. Its Goal deleted
  // meanwhile makes the server ignore the create, not reject it.
  'list.goal_todo_only': 'sync.rejected.listGoalTodoOnly',
  'list.goal_private_only': 'sync.rejected.listGoalPrivateOnly',
  'list.goal_immutable': 'sync.rejected.listGoalImmutable',
  'list.goal_not_found': 'sync.rejected.listGoalNotFound',
  // The item screen offers no «Повтор» in a Goal list; one chosen on an older app version.
  'goal_list.repeat_not_allowed': 'sync.rejected.goalListRepeatNotAllowed',
  // «Скрыть» on a Shopping or Wish list: never offered, but its own reason (ticket #93).
  'list.hide_done_not_todo': 'sync.rejected.listHideDoneNotTodo',
  // Keep bought in place on a Todo or Wish list: never offered, but its own reason (ticket #147).
  'list.keep_bought_not_shopping': 'sync.rejected.listKeepBoughtNotShopping',
  // A List icon this app offers that the server doesn't know: from an app newer than the server
  // (ticket #212); the choice offers only the fixed sets otherwise.
  'list.icon_invalid': 'sync.rejected.listIconInvalid',
  'list.icon_color_invalid': 'sync.rejected.listIconColorInvalid',
  'child_field.value_type_immutable': 'sync.rejected.childFieldValueTypeImmutable',
  'sync.read_only': 'sync.rejected.readOnly',
  // A todo field (a Due date, an Assignee, a Repeat) on a shopping or wish Item is never
  // offered, so its message names no field; a time without a Due date happens
  // when the other Member removes the Due date while this one sets the time.
  'item.list_not_todo': 'sync.rejected.itemListNotTodo',
  'item.due_time_without_due_date': 'sync.rejected.itemDueTimeWithoutDueDate',
  // The same for a Repeat: the other Member removed the Due date while this one chose it.
  'item.repeat_without_due_date': 'sync.rejected.itemRepeatWithoutDueDate',
  // An Assignee chosen while the Owner was making the List Private on another device, and one
  // who is no longer a Member.
  'item.assignee_on_private_list': 'sync.rejected.itemAssigneeOnPrivateList',
  'item.assignee_not_found': 'sync.rejected.itemAssigneeNotFound',
  // «Без уведомлений» set while the Owner was making the List Private on another device.
  'mute.private_list': 'sync.rejected.mutePrivateList',
  // Not something the Member can cause from the app (another List's Category, a Category on a Todo
  // list): plain «Не удалось сохранить».
  'category.list_not_shopping': 'sync.saveRejected',
  'item.category_not_found': 'sync.saveRejected',
  // A Child field value for a Child or a Child field the server never had: the Outbox sends them
  // first, so the app never causes it.
  'child.not_found': 'sync.saveRejected',
  'child_field.not_found': 'sync.saveRejected',
  // Another Member's Mute: the pull never brings one, so the app never sends it.
  'mute.not_found': 'sync.saveRejected',
  // Another Member's Pin: the pull never brings one, so the app never sends it.
  'pin.not_found': 'sync.saveRejected',
  // Another Member's Module choice: the pull never brings one, so the app never sends it.
  'module_choice.not_found': 'sync.saveRejected',
  // A row on another Member's Medical card: the pull never brings one, so the app sends none.
  'medical.not_found': 'sync.rejected.medicalNotFound',
  // A row of another Member's «Цели и сферы»: the pull never brings one, so the app sends none.
  'goals.not_found': 'sync.saveRejected',
  // A rating outside 1–10 is never offered; one for a month that is no longer the current or the
  // previous one happens when the review stayed open across the turn of a month.
  'area_rating.value_out_of_range': 'sync.rejected.areaRatingValueOutOfRange',
  'area_rating.month_out_of_range': 'sync.rejected.areaRatingMonthOutOfRange',
  // The «Новая цель» sheet checks the target against the start, and offers this year and next by
  // the device's date; these come from another device's change or a year turned meanwhile.
  'goal.target_equals_start': 'sync.rejected.goalTargetEqualsStart',
  'goal.year_out_of_range': 'sync.rejected.goalYearOutOfRange',
  // The app never sends another Progress kind for a Goal.
  'goal.progress_kind_immutable': 'sync.rejected.goalProgressKindImmutable',
  // «Новая цель» needs a Habit for «По привычке»; this comes from a Habit another device deleted
  // meanwhile.
  'goal.habit_required': 'sync.rejected.goalHabitRequired',
  // «Новая привычка» offers only the allowed times per period; these come from another device's
  // change of the period meanwhile, and from a day checked in that the server's date says is still
  // to come.
  'habit.target_out_of_range': 'sync.rejected.habitTargetOutOfRange',
  'check_in.day_out_of_range': 'sync.rejected.checkInDayOutOfRange',
  // A Medicine renamed like one the other Member added meanwhile (the app checks its own list; a
  // new one with a taken name is kept deleted instead, so its doses stay).
  'medicine.duplicate': 'sync.rejected.medicineDuplicate',
  // A dose or Temperature into a Condition: never offered (they go to Illnesses only), but its own
  // reason, like `list.hide_done_not_todo`.
  'illness.condition_takes_notes_only': 'sync.rejected.conditionTakesNotesOnly',
  // The Idea screen offers fixing and deleting only to the author while the Idea is «Новая», and
  // the sheet sends only a non-blank title within the limits: these come from another device's
  // change meanwhile (the status moved on) or from an older app.
  'idea.not_author': 'sync.rejected.ideaNotAuthor',
  'idea.not_new': 'sync.rejected.ideaNotNew',
  'idea.title_blank': 'sync.rejected.ideaTitleBlank',
  'idea.too_long': 'sync.rejected.ideaTooLong',
  // The status steps never offer «Не будем» (declining goes through a reason, #192): from an older
  // app or another client.
  'idea.decline_needs_reason': 'sync.rejected.ideaDeclineNeedsReason',
  // A Folder deleted or made Private, or a Link moved there, on another device meanwhile (#262).
  'folder.not_found': 'sync.rejected.folderNotFound',
  'folder.owner_only': 'sync.rejected.folderOwnerOnly',
  // From an app newer than the server, as a List's.
  'folder.icon_invalid': 'sync.rejected.listIconInvalid',
  'folder.icon_color_invalid': 'sync.rejected.listIconColorInvalid',
  // The app checks the address and offers no such move: from an older app or a Folder made Private
  // meanwhile.
  'link.address_invalid': 'sync.rejected.linkAddressInvalid',
  'link.creator_only_to_private': 'sync.rejected.linkCreatorOnlyToPrivate',
  // The Link's screen has no address to edit: from an older app, also one that was offline (#280).
  'link.address_immutable': 'sync.rejected.linkAddressImmutable',
  // «Удалить видео» isn't offered on a Link without an address: from an older app or another client.
  'link.video_only': 'sync.rejected.linkVideoOnly',
  // Another Member's Pin: the pull never brings one, so the app never sends it.
  'folder_pin.not_found': 'sync.saveRejected',
  // «Без уведомлений» picked while the Owner was making the Folder Private on another device (#264).
  'folder_mute.private_folder': 'sync.rejected.folderMutePrivateFolder',
  // Another Member's Mute: the pull never brings one, so the app never sends it.
  'folder_mute.not_found': 'sync.saveRejected',
  // The Composer offers «Вопрос к автору» only to other Members: from another client.
  'idea.question_from_author': 'sync.rejected.ideaQuestionFromAuthor',
  // Another Member's own Course: the pull never brings one, so the app never sends it.
  'lessons.not_found': 'sync.saveRejected',
  // «Перерыв» offers a new one only while there is none: from another device meanwhile (#337).
  'course_break.exists': 'sync.rejected.courseBreakExists',
  // From an app newer than the server, as a List's.
  'course.icon_invalid': 'sync.rejected.listIconInvalid',
  'course.icon_color_invalid': 'sync.rejected.listIconColorInvalid',
} as const satisfies Readonly<Record<string, ErrorMessage['key']>>;

export function rejectionMessage(code: string): ErrorMessage {
  const key: ErrorMessage['key'] =
    (REJECTION_KEYS as Readonly<Record<string, ErrorMessage['key']>>)[code] ?? 'sync.saveRejected';
  return { key, values: {} };
}

let shown: ErrorMessage | undefined;
const listeners = new Set<() => void>();

function set(message: ErrorMessage | undefined) {
  if (message === shown) return;
  shown = message;
  listeners.forEach((listener) => {
    listener();
  });
}

/** Called by the engine for a rejected operation; several in one push show the last one. */
export function saveRejected(code: string): void {
  set(rejectionMessage(code));
}

/** Hides the message (the Member's next change, or closing it). */
export function dismissSaveRejection(): void {
  set(undefined);
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/**
 * The rejection to show now (`undefined`: none) and `dismiss`, for the one app-level place that
 * shows it.
 */
export function useSaveRejection(): { message: ErrorMessage | undefined; dismiss: () => void } {
  const message = useSyncExternalStore(subscribe, () => shown);
  return { message, dismiss: dismissSaveRejection };
}
