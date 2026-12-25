import { createInstance } from 'i18next';
import { dayText, daysFromToday, localDay, monthName, shortDay } from '@/shared/dates';
import ru from '@/shared/i18n/locales/ru.json';
import { formatMoney } from '@/shared/numbers';
import {
  parsePushPayload,
  type CourseReminderPayload,
  type DosePayload,
  type IdeaPayload,
  type LinksPayload,
  type NotificationPayload,
  type PushPayload,
  type ReminderPayload,
} from './pushPayload';

// The text a push shows, built from the payload's codes and parameters with the app's ru i18n
// file and its plurals and gendered verbs (spec #104 "UI and Copy"); an Announcement's text comes
// as written (spec #120). Pure: no worker globals, so it is tested without a worker.

// The worker's own i18next instance: the app's `@/shared/i18n` also loads react-i18next.
const i18n = createInstance();
void i18n.init({
  lng: 'ru',
  fallbackLng: 'ru',
  resources: { ru: { translation: ru } },
  initAsync: false,
  interpolation: { escapeValue: false },
});
const t = i18n.t;

/** What a push shows and where a tap on it goes. */
export interface PushMessage {
  title: string;
  body: string;
  url: string;
}

/**
 * What to show for a push's data (JSON text), at the device's `now`. Data that can't be read still
 * gives a notification, «Семья» opening `/`: iOS revokes the subscription of a worker that shows
 * none.
 */
export function readPushMessage(data: string | undefined, now: Date): PushMessage {
  const payload = parsePushPayload(data);
  return payload === undefined
    ? { title: t('app.name'), body: '', url: '/' }
    : pushMessage(payload, now);
}

/** The title, body and URL of the notification shown for `payload`, at the device's `now`. */
function pushMessage(payload: PushPayload, now: Date): PushMessage {
  switch (payload.type) {
    case 'notification':
      return { title: payload.listName, body: notificationBody(payload), url: payload.url };
    case 'reminder':
      return { title: payload.itemName, body: reminderBody(payload, now), url: payload.url };
    case 'announcement':
      return { title: payload.title, body: payload.body, url: payload.url };
    case 'dose':
      return { title: t('medical.title'), body: doseBody(payload), url: payload.url };
    case 'monthReminder':
      return {
        title: t('goals.review.open'),
        body: t('push.monthReminder', { month: monthName(payload.month) }),
        url: payload.url,
      };
    case 'courseReminder':
      return courseReminderMessage(payload, now);
    case 'idea':
      return ideaMessage(payload);
    case 'links':
      return linksMessage(payload);
  }
}

/**
 * «Даша добавила 3 ссылки в «Кино»» / «Дюна, Пустыня, Афиша», «ссылку» for one; with more than the
 * server named, the names end with «…».
 */
function linksMessage(payload: LinksPayload): PushMessage {
  const { addedCount: count, linkNames } = payload;
  const names = linkNames.join(', ');
  return {
    title: t('push.links.added', {
      actor: actorOf(payload),
      links: count === 1 ? t('push.links.one') : t('push.links.count', { count }),
      folder: payload.folderName,
      context: payload.actorGrammaticalGender?.toLowerCase(),
    }),
    body: count > linkNames.length ? t('push.links.more', { names }) : names,
    url: payload.url,
  };
}

/**
 * «Анна предложила идею» / the title; «Борис написал в «Подарки»» / the comment; «… спрашивает
 * про «…»» / the question; «… отказался от «…»» / the reason; «… перевёл идею в «В работе»» / the
 * title. Verbs by the actor's Grammatical gender; through an Assistant, «Борис через Claude…».
 */
function ideaMessage(payload: IdeaPayload): PushMessage {
  const params = {
    actor: actorOf(payload),
    idea: payload.ideaTitle,
    context: payload.actorGrammaticalGender?.toLowerCase(),
  };
  const url = payload.url;
  switch (payload.event) {
    case 'new':
      return { title: t('push.idea.new', params), body: payload.ideaTitle, url };
    case 'status': {
      const status = t(`ideas.status.${payload.status}`);
      return { title: t('push.idea.status', { ...params, status }), body: payload.ideaTitle, url };
    }
    default:
      return { title: t(`push.idea.${payload.event}`, params), body: payload.text, url };
  }
}

/**
 * «Даша записала приём лекарства: Миша»; «записал» for a masculine Member; through an Assistant,
 * «Даша через Claude записала…».
 */
function doseBody(payload: DosePayload): string {
  return t('push.dose', {
    actor: actorOf(payload),
    child: payload.childName,
    context: payload.actorGrammaticalGender?.toLowerCase(),
  });
}

/** The acting Member's name, with the Assistant after it when the change came through one. */
function actorOf(payload: NotificationPayload | DosePayload | IdeaPayload | LinksPayload): string {
  return payload.via === undefined
    ? payload.actorName
    : t('push.via', { actor: payload.actorName, via: payload.via });
}

/**
 * «Сегодня «Плавание», Маша: пора платить» / «120 € за 8 уроков»; the Member's own names nobody. In
 * debt the body begins with «Долг 1 урок.», without a sum it is «За 8 уроков». Late (after the
 * server was down), the title says «Вчера» once the device's day has moved on.
 */
function courseReminderMessage(payload: CourseReminderPayload, now: Date): PushMessage {
  const { courseName, childName, left, packageLessons, packageSum } = payload;
  const day = dayText(t, payload.day, now);
  const lessons = t('lessons.left', { count: packageLessons });
  const toPay =
    packageSum === null
      ? t('push.course.lessons', { lessons })
      : t('push.course.sum', { sum: formatMoney(packageSum, payload.packageCurrency), lessons });
  return {
    title:
      childName === null
        ? t('push.course.ownDue', { day, course: courseName })
        : t('push.course.due', { day, course: courseName, child: childName }),
    body:
      left < 0
        ? t('push.course.debt', { lessons: t('lessons.left', { count: -left }), toPay })
        : toPay,
    url: payload.url,
  };
}

/**
 * «Дом · сегодня в 18:00», «Дом · сегодня» without a time; a Reminder that comes late (after the
 * server was down) says «вчера» once the device's day has moved on.
 */
function reminderBody(payload: ReminderPayload, now: Date): string {
  const days = daysFromToday(payload.dueDate, now);
  const dayText =
    days === 0
      ? t('push.today')
      : days === -1
        ? t('push.yesterday')
        : shortDay(localDay(payload.dueDate), now);
  const due =
    payload.dueTime === null
      ? dayText
      : t('push.dayAndTime', { day: dayText, time: payload.dueTime });
  return t('push.reminder', { list: payload.listName, due });
}

/**
 * «Даша добавила «Молоко»», «… 7 товаров: Молоко, Хлеб, Сыр…», «… 3 задачи, 1 — вам»; with no
 * additions, «Даша назначила вам «Купить подарок»» or «… 2 задачи». Through an Assistant, «Саша
 * через Claude добавил…», the verb still the Member's.
 */
function notificationBody(payload: NotificationPayload): string {
  const actor = actorOf(payload);
  const context = payload.actorGrammaticalGender?.toLowerCase();
  const counted = (count: number) => t(`push.count.${payload.listKind}`, { count });

  if (payload.addedCount === 0) {
    const items =
      payload.assignedCount === 1 && payload.assignedItemName !== null
        ? t('push.quoted', { name: payload.assignedItemName })
        : counted(payload.assignedCount);
    return t('push.assigned', { actor, items, context });
  }

  // The server decides how many Items are named (the first three): when it named them all, they
  // are quoted; otherwise they are counted, naming the ones sent.
  const names = payload.itemNames;
  let items: string;
  if (payload.assignedCount > 0) {
    items = t('push.toYou', { items: counted(payload.addedCount), count: payload.assignedCount });
  } else if (names.length === payload.addedCount) {
    items = names.map((name) => t('push.quoted', { name })).join(', ');
  } else {
    items = t('push.names', { items: counted(payload.addedCount), names: names.join(', ') });
  }
  return t('push.added', { actor, items, context });
}
