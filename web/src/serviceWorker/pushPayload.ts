// The push payload contract (spec #104 "Payload: codes, not texts"): the server sends codes and
// parameters, never texts, and the service worker builds the Russian text from the ru i18n file.
// The one deliberate exception is an Announcement (spec #120): hand-written text with nothing to
// compose, sent as finished text so any worker that knows the type shows it as written. A dose
// Notification (spec #128) names the Member and the Child, never the Medicine or the amount. An
// Idea Notification (spec #189) carries the Idea's title and a comment's text, cut by the server.
// The contract's single source is `fixtures/*.json`, which this worker's tests and the backend's
// (`PushPayloadExamplesTest`) both read; frontend.md "PWA" documents it.

import { isMonth } from '@/shared/dates';
import { CURRENCIES, type Currency } from '@/shared/numbers';

/** The List kinds and Grammatical genders a payload names, as the backend writes them. */
const LIST_KINDS = ['SHOPPING', 'TODO', 'WISH'] as const;
const GRAMMATICAL_GENDERS = ['MASCULINE', 'FEMININE'] as const;
/** What happened to an Idea, and the statuses a status change names. */
const IDEA_EVENTS = ['new', 'comment', 'question', 'decline', 'status'] as const;
const IDEA_STATUSES = ['new', 'discussing', 'in_progress', 'done'] as const;

/** A Notification: one Batch of changes by one Member to one List, for one recipient. */
export interface NotificationPayload {
  type: 'notification';
  /** The acting Member's name. */
  actorName: string;
  /**
   * The acting Member's Grammatical gender; the server always sends it. `null` is still read (the
   * neutral wording), defensively.
   */
  actorGrammaticalGender: (typeof GRAMMATICAL_GENDERS)[number] | null;
  listName: string;
  listKind: (typeof LIST_KINDS)[number];
  /** The first three added Items' names (fewer when fewer were added), in the order added. */
  itemNames: string[];
  /** How many Items were added, in all. */
  addedCount: number;
  /** How many Items were assigned to the recipient. */
  assignedCount: number;
  /** The assigned Item's name when exactly one was assigned, else `null`. */
  assignedItemName: string | null;
  /**
   * The Assistant the changes came through («Claude», spec #167); absent for changes made in the
   * app. A worker older than the field ignores it and writes the Notification without it.
   */
  via?: string;
  /** The screen a tap opens: the List's, `/lists/:id`. */
  url: string;
}

/** A Reminder: a todo item's Due date has come. */
export interface ReminderPayload {
  type: 'reminder';
  itemName: string;
  listName: string;
  /** The Due date, `YYYY-MM-DD`. */
  dueDate: string;
  /** The Due date's time, `HH:mm`, or `null` without one. */
  dueTime: string | null;
  /** The screen a tap opens: `/lists/:id/items/:itemId`. */
  url: string;
}

/**
 * An Announcement («Что нового», spec #120): an entry of the server's catalog, its title and body
 * shown exactly as written (the exception to "codes, not texts").
 */
export interface AnnouncementPayload {
  type: 'announcement';
  title: string;
  body: string;
  /** The screen a tap opens; the server sends `/` when the entry names none. */
  url: string;
}

/**
 * A dose Notification (spec #128): another Member logged a Medicine dose on a Child's Medical card.
 * It names no Medicine and no amount, so a lock screen shows nothing medical.
 */
export interface DosePayload {
  type: 'dose';
  /** The Member who logged the dose. */
  actorName: string;
  /** As in a Notification: always sent; `null` is still read (the neutral wording). */
  actorGrammaticalGender: (typeof GRAMMATICAL_GENDERS)[number] | null;
  childName: string;
  /**
   * The Assistant the dose was logged through («Claude», ticket #179); absent for a dose logged in
   * the app. A worker older than the field ignores it.
   */
  via?: string;
  /** The screen a tap opens: the Illness, `/children/:id/medical/illnesses/:illnessId`. */
  url: string;
}

/**
 * The month Reminder (spec #151): on the 1st, the month just ended has no Area rating yet. The
 * worker writes «Пора оценить ноябрь» from the month.
 */
export interface MonthReminderPayload {
  type: 'monthReminder';
  /** The month to rate, `YYYY-MM`. */
  month: string;
  /** The screen a tap opens: that month's review, `/goals/reviews/YYYY-MM`. */
  url: string;
}

/**
 * The Reminder of a Course due a Payment (spec #330, ticket #339): in the morning of a Lesson's
 * day, to both Members for a Child's Course, to the Member alone for their own.
 */
export interface CourseReminderPayload {
  type: 'courseReminder';
  courseName: string;
  /** Whose Course it is; `null` for the recipient's own. */
  childName: string | null;
  /** The Lesson's day, `YYYY-MM-DD`. */
  day: string;
  /** Paid Lessons left on that morning; below zero is a debt. */
  left: number;
  /** How many Lessons are usually paid for at once. */
  packageLessons: number;
  /** What they cost, or `null` when the Course doesn't say. */
  packageSum: number | null;
  packageCurrency: Currency;
  /** The screen a tap opens: the Course's, `/lessons/:courseId`. */
  url: string;
}

/**
 * An Idea Notification (spec #189 "Notifications"): another Member proposed an Idea (to a Member
 * with the New Ideas switch on), commented in a Discussion the recipient takes part in, asked them
 * a question or declined their Idea, or moved their Idea to another status.
 */
export type IdeaPayload = IdeaPayloadFields &
  (
    | { event: 'new' }
    | {
        event: 'comment' | 'question' | 'decline';
        /** The comment, the question or the reason; cut by the server at 120 characters with «…». */
        text: string;
      }
    | {
        event: 'status';
        /** The status moved to. */
        status: (typeof IDEA_STATUSES)[number];
      }
  );

/** What every Idea Notification carries, whatever its `event`. */
interface IdeaPayloadFields {
  type: 'idea';
  /** The Member who acted. */
  actorName: string;
  /** As in a Notification: always sent; `null` is still read (the neutral wording). */
  actorGrammaticalGender: (typeof GRAMMATICAL_GENDERS)[number] | null;
  ideaTitle: string;
  /** The Assistant the change came through («Claude»); absent for a change made in the app. */
  via?: string;
  /** The screen a tap opens: the Idea's, `/ideas/:id`. */
  url: string;
}

/**
 * A Notification about Links (spec #235, ticket #264): one Batch of Links a Member added to one
 * Shared Folder.
 */
export interface LinksPayload {
  type: 'links';
  /** The Member who added them. */
  actorName: string;
  /** As in a Notification: always sent; `null` is still read (the neutral wording). */
  actorGrammaticalGender: (typeof GRAMMATICAL_GENDERS)[number] | null;
  folderName: string;
  /**
   * What the first three Links' rows are called (title, else note, else address), in the order
   * added; each cut by the server at 120 characters with «…».
   */
  linkNames: string[];
  /** How many Links were added, in all. */
  addedCount: number;
  /** The Assistant they came through («Claude»); absent for Links added in the app. */
  via?: string;
  /** The screen a tap opens: the Folder's, `/links/folders/:folderId`. */
  url: string;
}

export type PushPayload =
  | NotificationPayload
  | ReminderPayload
  | AnnouncementPayload
  | DosePayload
  | MonthReminderPayload
  | CourseReminderPayload
  | IdeaPayload
  | LinksPayload;

/** The payload in the push data (JSON text), or `undefined` when it isn't one this worker reads. */
export function parsePushPayload(data: string | undefined): PushPayload | undefined {
  if (data === undefined) return undefined;
  let value: unknown;
  try {
    value = JSON.parse(data);
  } catch {
    return undefined;
  }
  return isNotification(value) ||
    isReminder(value) ||
    isAnnouncement(value) ||
    isDose(value) ||
    isMonthReminder(value) ||
    isCourseReminder(value) ||
    isIdea(value) ||
    isLinks(value)
    ? value
    : undefined;
}

type Fields = Record<string, unknown>;

const isFields = (value: unknown): value is Fields => typeof value === 'object' && value !== null;
const isString = (value: unknown) => typeof value === 'string';
const isStringOrNull = (value: unknown) => value === null || isString(value);
const isCount = (value: unknown) => Number.isInteger(value) && (value as number) >= 0;
const isOneOf = (choices: readonly unknown[], value: unknown) => choices.includes(value);

function isNotification(value: unknown): value is NotificationPayload {
  return (
    isFields(value) &&
    value.type === 'notification' &&
    [value.url, value.actorName, value.listName].every(isString) &&
    [value.addedCount, value.assignedCount].every(isCount) &&
    isStringOrNull(value.assignedItemName) &&
    (value.via === undefined || isString(value.via)) &&
    (value.actorGrammaticalGender === null ||
      isOneOf(GRAMMATICAL_GENDERS, value.actorGrammaticalGender)) &&
    isOneOf(LIST_KINDS, value.listKind) &&
    Array.isArray(value.itemNames) &&
    value.itemNames.every(isString)
  );
}

function isReminder(value: unknown): value is ReminderPayload {
  return (
    isFields(value) &&
    value.type === 'reminder' &&
    [value.url, value.itemName, value.listName, value.dueDate].every(isString) &&
    isStringOrNull(value.dueTime)
  );
}

function isDose(value: unknown): value is DosePayload {
  return (
    isFields(value) &&
    value.type === 'dose' &&
    [value.actorName, value.childName, value.url].every(isString) &&
    (value.via === undefined || isString(value.via)) &&
    (value.actorGrammaticalGender === null ||
      isOneOf(GRAMMATICAL_GENDERS, value.actorGrammaticalGender))
  );
}

function isIdea(value: unknown): value is IdeaPayload {
  if (
    !isFields(value) ||
    value.type !== 'idea' ||
    ![value.actorName, value.ideaTitle, value.url].every(isString) ||
    !(value.via === undefined || isString(value.via)) ||
    !(
      value.actorGrammaticalGender === null ||
      isOneOf(GRAMMATICAL_GENDERS, value.actorGrammaticalGender)
    ) ||
    !isOneOf(IDEA_EVENTS, value.event)
  ) {
    return false;
  }
  switch (value.event) {
    case 'new':
      return true;
    case 'status':
      return isOneOf(IDEA_STATUSES, value.status);
    default:
      return isString(value.text);
  }
}

function isLinks(value: unknown): value is LinksPayload {
  return (
    isFields(value) &&
    value.type === 'links' &&
    [value.actorName, value.folderName, value.url].every(isString) &&
    isCount(value.addedCount) &&
    (value.via === undefined || isString(value.via)) &&
    (value.actorGrammaticalGender === null ||
      isOneOf(GRAMMATICAL_GENDERS, value.actorGrammaticalGender)) &&
    Array.isArray(value.linkNames) &&
    value.linkNames.every(isString)
  );
}

function isMonthReminder(value: unknown): value is MonthReminderPayload {
  return (
    isFields(value) &&
    value.type === 'monthReminder' &&
    isString(value.url) &&
    isString(value.month) &&
    isMonth(value.month)
  );
}

function isCourseReminder(value: unknown): value is CourseReminderPayload {
  return (
    isFields(value) &&
    value.type === 'courseReminder' &&
    [value.courseName, value.day, value.url].every(isString) &&
    isStringOrNull(value.childName) &&
    Number.isInteger(value.left) &&
    isCount(value.packageLessons) &&
    (value.packageSum === null || typeof value.packageSum === 'number') &&
    isOneOf(CURRENCIES, value.packageCurrency)
  );
}

function isAnnouncement(value: unknown): value is AnnouncementPayload {
  return (
    isFields(value) &&
    value.type === 'announcement' &&
    [value.title, value.body, value.url].every(isString)
  );
}
