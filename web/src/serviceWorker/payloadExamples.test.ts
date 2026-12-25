import { describe, expect, it } from 'vitest';
import { readPushMessage, type PushMessage } from './pushMessages';

// The push payload contract (ticket #114): `fixtures/*.json` are the payloads the server sends (the
// backend's PushPayloadExamplesTest produces each one), and this worker shows these texts for them.
// Every variant of the texts is in pushMessages.test.ts.

/** The payloads as the push data they arrive as (JSON text), by file name. */
const EXAMPLES = Object.fromEntries(
  Object.entries(
    import.meta.glob<string>('./fixtures/*.json', {
      query: '?raw',
      import: 'default',
      eager: true,
    }),
  ).map(([path, data]) => [path.replace('./fixtures/', '').replace('.json', ''), data]),
);

const NOW = new Date(2026, 10, 15, 12, 0);

const LIST = '/lists/11111111-1111-4111-8111-111111111111';
const ITEM = `${LIST}/items/22222222-2222-4222-8222-222222222222`;
const ILLNESS =
  '/children/33333333-3333-4333-8333-333333333333/medical/illnesses/44444444-4444-4444-8444-444444444444';
const IDEA = '/ideas/55555555-5555-4555-8555-555555555555';

const FOLDER = '/links/folders/66666666-6666-4666-8666-666666666666';

const COURSE = '/lessons/77777777-7777-4777-8777-777777777777';

const SHOWN: Record<string, PushMessage> = {
  notificationOneItem: { title: 'Продукты', body: 'Борис добавил «Молоко»', url: LIST },
  notificationThreeItems: {
    title: 'Продукты',
    body: 'Борис добавил «Молоко», «Хлеб», «Сыр»',
    url: LIST,
  },
  notificationMoreItemsThanNames: {
    title: 'Продукты',
    body: 'Борис добавил 7 товаров: Молоко, Хлеб, Сыр…',
    url: LIST,
  },
  notificationWishes: {
    title: 'Мечты',
    body: 'Борис добавил 5 желаний: Книга, Лампа, Плед…',
    url: LIST,
  },
  notificationThroughAssistant: {
    title: 'Продукты',
    body: 'Борис через Claude добавил «Молоко», «Хлеб»',
    url: LIST,
  },
  notificationAssignedItem: {
    title: 'Дом',
    body: 'Борис назначил вам «Купить подарок»',
    url: LIST,
  },
  notificationAssignedItems: { title: 'Дом', body: 'Борис назначил вам 2 задачи', url: LIST },
  notificationAddedAndAssigned: {
    title: 'Дом',
    body: 'Борис добавил 3 задачи, 1 — вам',
    url: LIST,
  },
  reminder: { title: 'Оплатить свет', body: 'Дом · сегодня в 10:00', url: ITEM },
  reminderWithoutTime: { title: 'Оплатить свет', body: 'Дом · сегодня', url: ITEM },
  monthReminder: {
    title: 'Итоги месяца',
    body: 'Пора оценить ноябрь',
    url: '/goals/reviews/2026-11',
  },
  courseReminder: {
    title: 'Сегодня «Плавание», Маша: пора платить',
    body: '120\u00a0€ за 8 уроков',
    url: COURSE,
  },
  courseReminderInDebt: {
    title: 'Сегодня «Плавание», Маша: пора платить',
    body: 'Долг 1 урок. 120\u00a0€ за 8 уроков',
    url: COURSE,
  },
  courseReminderOwn: {
    title: 'Сегодня «Керамика»: пора платить',
    body: 'За 8 уроков',
    url: COURSE,
  },
  announcement: {
    title: 'Новое: медицинские карты',
    body: 'Прививки и визиты к врачу',
    url: '/children',
  },
  dose: { title: 'Медкарта', body: 'Анна записала приём лекарства: Маша', url: ILLNESS },
  doseThroughAssistant: {
    title: 'Медкарта',
    body: 'Борис через Claude записал приём лекарства: Маша',
    url: ILLNESS,
  },
  ideaNew: { title: 'Анна предложила идею', body: 'Подарки', url: IDEA },
  ideaComment: { title: 'Анна написала в «Подарки»', body: 'Давай обсудим', url: IDEA },
  ideaQuestion: { title: 'Борис спрашивает про «Подарки»', body: 'Кому подарки?', url: IDEA },
  ideaDecline: { title: 'Борис отказался от «Подарки»', body: 'Уже есть в Списках', url: IDEA },
  ideaStatusNew: { title: 'Борис перевёл идею в «Новая»', body: 'Подарки', url: IDEA },
  ideaStatusDiscussing: { title: 'Борис перевёл идею в «Обсуждаем»', body: 'Подарки', url: IDEA },
  ideaStatusInProgress: { title: 'Борис перевёл идею в «В работе»', body: 'Подарки', url: IDEA },
  ideaStatusDone: { title: 'Борис перевёл идею в «Готово»', body: 'Подарки', url: IDEA },
  ideaThroughAssistant: {
    title: 'Борис через Claude перевёл идею в «В работе»',
    body: 'Подарки',
    url: IDEA,
  },
  linksOne: { title: 'Борис добавил ссылку в «Кино»', body: 'Дюна', url: FOLDER },
  linksMoreThanNames: {
    title: 'Борис добавил 5 ссылок в «Кино»',
    body: 'Дюна, Посмотреть вместе, https://example.com/film…',
    url: FOLDER,
  },
  linksThroughAssistant: {
    title: 'Борис через Claude добавил 2 ссылки в «Кино»',
    body: 'Дюна, Пустыня',
    url: FOLDER,
  },
};

describe('the example payloads the server sends', () => {
  it('each have the text shown for them here', () => {
    expect(Object.keys(EXAMPLES).sort()).toEqual(Object.keys(SHOWN).sort());
  });

  it.each(Object.entries(SHOWN))('%s is shown as its text', (name, shown) => {
    expect(readPushMessage(EXAMPLES[name], NOW)).toEqual(shown);
  });
});
