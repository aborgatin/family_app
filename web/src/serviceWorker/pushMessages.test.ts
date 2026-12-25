import { describe, expect, it } from 'vitest';
import type {
  CourseReminderPayload,
  LinksPayload,
  NotificationPayload,
  ReminderPayload,
} from './pushPayload';
import { readPushMessage } from './pushMessages';

// The text a push shows, built by the service worker from the payload's codes and parameters with
// the ru i18n file (spec #104 "UI and Copy").

const NOW = new Date(2026, 10, 15, 12, 0);

/** What the worker shows for a push carrying `payload`, at `now`. */
function show(payload: NotificationPayload | ReminderPayload, now: Date) {
  return readPushMessage(JSON.stringify(payload), now);
}

function notification(fields: Partial<NotificationPayload>): NotificationPayload {
  return {
    type: 'notification',
    actorName: 'Даша',
    actorGrammaticalGender: 'FEMININE',
    listName: 'Продукты',
    listKind: 'SHOPPING',
    itemNames: [],
    addedCount: 0,
    assignedCount: 0,
    assignedItemName: null,
    url: '/lists/l1',
    ...fields,
  };
}

describe('a Notification', () => {
  it('names the one Item added, under the List name', () => {
    const message = show(notification({ itemNames: ['Молоко'], addedCount: 1 }), NOW);

    expect(message).toEqual({
      title: 'Продукты',
      body: 'Даша добавила «Молоко»',
      url: '/lists/l1',
    });
  });

  it('names two or three Items added', () => {
    const two = notification({ itemNames: ['Молоко', 'Хлеб'], addedCount: 2 });
    const three = notification({ itemNames: ['Молоко', 'Хлеб', 'Сыр'], addedCount: 3 });

    expect(show(two, NOW).body).toBe('Даша добавила «Молоко», «Хлеб»');
    expect(show(three, NOW).body).toBe('Даша добавила «Молоко», «Хлеб», «Сыр»');
  });

  it('counts four or more Items added and names the ones sent (the first three)', () => {
    const seven = notification({ itemNames: ['Молоко', 'Хлеб', 'Сыр'], addedCount: 7 });

    expect(show(seven, NOW).body).toBe('Даша добавила 7 товаров: Молоко, Хлеб, Сыр…');
  });

  // Every plural form of each List kind's noun: 21 (one), 4 (few), 5 (many).
  it.each([
    ['SHOPPING', 21, '21 товар'],
    ['SHOPPING', 4, '4 товара'],
    ['SHOPPING', 5, '5 товаров'],
    ['TODO', 21, '21 задачу'],
    ['TODO', 4, '4 задачи'],
    ['TODO', 5, '5 задач'],
    ['WISH', 21, '21 желание'],
    ['WISH', 4, '4 желания'],
    ['WISH', 5, '5 желаний'],
  ] as const)('counts the Items of a %s list: %i', (listKind, addedCount, counted) => {
    const payload = notification({ listKind, itemNames: ['А', 'Б', 'В'], addedCount });

    expect(show(payload, NOW).body).toBe(`Даша добавила ${counted}: А, Б, В…`);
  });

  it('follows the actor’s Grammatical gender, neutral when it isn’t set', () => {
    const added = { itemNames: ['Молоко'], addedCount: 1 };
    const boris = notification({
      ...added,
      actorName: 'Боря',
      actorGrammaticalGender: 'MASCULINE',
    });
    const unset = notification({ ...added, actorName: 'Саша', actorGrammaticalGender: null });

    expect(show(boris, NOW).body).toBe('Боря добавил «Молоко»');
    expect(show(unset, NOW).body).toBe('Саша добавил(а) «Молоко»');
  });

  it('counts the Items added and how many of them are the recipient’s', () => {
    const payload = notification({
      listKind: 'TODO',
      itemNames: ['Позвонить', 'Купить подарок', 'Забрать посылку'],
      addedCount: 3,
      assignedCount: 1,
      assignedItemName: 'Купить подарок',
    });

    expect(show(payload, NOW).body).toBe('Даша добавила 3 задачи, 1 — вам');
  });

  it('names the one Item assigned to the recipient', () => {
    const payload = notification({
      listKind: 'TODO',
      assignedCount: 1,
      assignedItemName: 'Купить подарок',
    });

    expect(show(payload, NOW).body).toBe('Даша назначила вам «Купить подарок»');
  });

  it('counts several Items assigned to the recipient', () => {
    const boris = notification({
      actorName: 'Боря',
      actorGrammaticalGender: 'MASCULINE',
      listKind: 'TODO',
      assignedCount: 2,
    });
    const unset = notification({
      actorName: 'Саша',
      actorGrammaticalGender: null,
      listKind: 'TODO',
      assignedCount: 5,
    });

    expect(show(boris, NOW).body).toBe('Боря назначил вам 2 задачи');
    expect(show(unset, NOW).body).toBe('Саша назначил(а) вам 5 задач');
  });
});

describe('a Notification through an Assistant', () => {
  // Spec #167 "Notifications through an Assistant": «через <Assistant>» after the Member's name,
  // the verb still in the Member's Grammatical gender.
  const sasha = { actorName: 'Саша', actorGrammaticalGender: 'MASCULINE', via: 'Claude' } as const;

  it('names the Items added through it', () => {
    const payload = notification({ ...sasha, itemNames: ['Молоко', 'Хлеб'], addedCount: 2 });

    expect(show(payload, NOW).body).toBe('Саша через Claude добавил «Молоко», «Хлеб»');
  });

  it('counts the Items added through it', () => {
    const payload = notification({
      ...sasha,
      listName: 'Супермаркет',
      itemNames: ['Молоко', 'Хлеб', 'Сыр'],
      addedCount: 7,
    });

    expect(show(payload, NOW)).toEqual({
      title: 'Супермаркет',
      body: 'Саша через Claude добавил 7 товаров: Молоко, Хлеб, Сыр…',
      url: '/lists/l1',
    });
  });

  it('names the Item assigned through it', () => {
    const payload = notification({
      ...sasha,
      listKind: 'TODO',
      assignedCount: 1,
      assignedItemName: 'Купить подарок',
    });

    expect(show(payload, NOW).body).toBe('Саша через Claude назначил вам «Купить подарок»');
  });

  it('follows the Member’s Grammatical gender, not the Assistant’s name', () => {
    const dasha = notification({ via: 'ChatGPT', itemNames: ['Молоко'], addedCount: 1 });
    const unset = notification({
      ...sasha,
      actorGrammaticalGender: null,
      listKind: 'TODO',
      assignedCount: 2,
    });

    expect(show(dasha, NOW).body).toBe('Даша через ChatGPT добавила «Молоко»');
    expect(show(unset, NOW).body).toBe('Саша через Claude назначил(а) вам 2 задачи');
  });
});

describe('a Reminder', () => {
  function reminder(fields: Partial<ReminderPayload>): ReminderPayload {
    return {
      type: 'reminder',
      itemName: 'Оплатить свет',
      listName: 'Дом',
      dueDate: '2026-11-15',
      dueTime: '18:00',
      url: '/lists/l2/items/i9',
      ...fields,
    };
  }

  it('says when the Item is due today, under the Item name', () => {
    expect(show(reminder({}), NOW)).toEqual({
      title: 'Оплатить свет',
      body: 'Дом · сегодня в 18:00',
      url: '/lists/l2/items/i9',
    });
  });

  it('says only the day without a time', () => {
    expect(show(reminder({ dueTime: null }), NOW).body).toBe('Дом · сегодня');
  });

  it('says «вчера» when it comes late, after midnight', () => {
    const justAfterMidnight = new Date(2026, 10, 16, 0, 30);

    expect(show(reminder({}), justAfterMidnight).body).toBe('Дом · вчера в 18:00');
    expect(show(reminder({ dueTime: null }), justAfterMidnight).body).toBe('Дом · вчера');
  });

  it('still says «сегодня» when it comes late the same day', () => {
    const later = new Date(2026, 10, 15, 21, 0);

    expect(show(reminder({}), later).body).toBe('Дом · сегодня в 18:00');
  });

  it('names the day when the Due date is further back (a device clock ahead)', () => {
    const twoDaysOn = new Date(2026, 10, 17, 9, 0);

    expect(show(reminder({}), twoDaysOn).body).toBe('Дом · 15 нояб. в 18:00');
  });

  it('names the year of a Due date in another year, as the app does', () => {
    const newYear = new Date(2027, 0, 2, 9, 0);

    expect(show(reminder({ dueDate: '2026-12-31' }), newYear).body).toBe(
      'Дом · 31 дек. 2026 г. в 18:00',
    );
  });
});

describe('an Announcement', () => {
  it('shows its title and body exactly as written and opens its url', () => {
    const data = JSON.stringify({
      type: 'announcement',
      title: 'Новое: медицинские карты',
      body: 'Прививки, анализы и визиты к врачу для каждого ребёнка',
      url: '/children',
    });

    expect(readPushMessage(data, NOW)).toEqual({
      title: 'Новое: медицинские карты',
      body: 'Прививки, анализы и визиты к врачу для каждого ребёнка',
      url: '/children',
    });
  });
});

const DOSE = {
  type: 'dose',
  actorName: 'Даша',
  actorGrammaticalGender: 'FEMININE',
  childName: 'Миша',
  url: '/children/c1/medical/illnesses/i1',
};

describe('a dose Notification', () => {
  it('says who logged a dose for which Child, under «Медкарта», and opens the Illness', () => {
    expect(readPushMessage(JSON.stringify(DOSE), NOW)).toEqual({
      title: 'Медкарта',
      body: 'Даша записала приём лекарства: Миша',
      url: '/children/c1/medical/illnesses/i1',
    });
  });

  it('follows the actor’s Grammatical gender', () => {
    const data = JSON.stringify({
      ...DOSE,
      actorName: 'Борис',
      actorGrammaticalGender: 'MASCULINE',
    });

    expect(readPushMessage(data, NOW).body).toBe('Борис записал приём лекарства: Миша');
  });

  it('names the Assistant a dose came through', () => {
    const data = JSON.stringify({ ...DOSE, via: 'Claude' });

    expect(readPushMessage(data, NOW).body).toBe(
      'Даша через Claude записала приём лекарства: Миша',
    );
  });
});

/** Dose Notifications with a field missing or of the wrong type. */
const DOSES_THAT_CANT_BE_READ = (
  ['actorName', 'actorGrammaticalGender', 'childName', 'url'] as const
).flatMap((field): [string, string][] => [
  [`a dose Notification missing its ${field}`, JSON.stringify({ ...DOSE, [field]: undefined })],
  [`a dose Notification whose ${field} is wrong`, JSON.stringify({ ...DOSE, [field]: 7 })],
]);

const IDEA = {
  type: 'idea',
  event: 'new',
  actorName: 'Анна',
  actorGrammaticalGender: 'FEMININE',
  ideaTitle: 'Список подарков',
  url: '/ideas/i1',
};

const BORIS = { actorName: 'Борис', actorGrammaticalGender: 'MASCULINE' };

/** What the worker shows for an Idea push with these fields over {@link IDEA}'s. */
function showIdea(fields: Record<string, unknown>) {
  return readPushMessage(JSON.stringify({ ...IDEA, ...fields }), NOW);
}

describe('an Idea Notification', () => {
  it('tells of a new Idea by its title, and opens the Idea', () => {
    expect(showIdea({})).toEqual({
      title: 'Анна предложила идею',
      body: 'Список подарков',
      url: '/ideas/i1',
    });
    expect(showIdea(BORIS).title).toBe('Борис предложил идею');
  });

  it('tells of a comment with its text', () => {
    const comment = { event: 'comment', text: 'Давай обсудим' };

    expect(showIdea({ ...comment, ...BORIS })).toEqual({
      title: 'Борис написал в «Список подарков»',
      body: 'Давай обсудим',
      url: '/ideas/i1',
    });
    expect(showIdea(comment).title).toBe('Анна написала в «Список подарков»');
  });

  it('tells the author of a question with the question', () => {
    expect(showIdea({ event: 'question', text: 'Кому подарки?' })).toEqual({
      title: 'Анна спрашивает про «Список подарков»',
      body: 'Кому подарки?',
      url: '/ideas/i1',
    });
  });

  it('tells the author of a decline with the reason', () => {
    const decline = { event: 'decline', text: 'Уже есть в Списках' };

    expect(showIdea({ ...decline, ...BORIS })).toEqual({
      title: 'Борис отказался от «Список подарков»',
      body: 'Уже есть в Списках',
      url: '/ideas/i1',
    });
    expect(showIdea(decline).title).toBe('Анна отказалась от «Список подарков»');
  });

  it('tells the author of a status change by the status’s name, with the title', () => {
    expect(showIdea({ event: 'status', status: 'in_progress', ...BORIS })).toEqual({
      title: 'Борис перевёл идею в «В работе»',
      body: 'Список подарков',
      url: '/ideas/i1',
    });
    expect(showIdea({ event: 'status', status: 'done' }).title).toBe(
      'Анна перевела идею в «Готово»',
    );
  });

  it('uses the neutral verb without a Grammatical gender', () => {
    const neutral = { actorGrammaticalGender: null };

    expect(showIdea(neutral).title).toBe('Анна предложил(а) идею');
    expect(showIdea({ ...neutral, event: 'comment', text: 'Да' }).title).toBe(
      'Анна написал(а) в «Список подарков»',
    );
    expect(showIdea({ ...neutral, event: 'decline', text: 'Нет' }).title).toBe(
      'Анна отказался(-ась) от «Список подарков»',
    );
    expect(showIdea({ ...neutral, event: 'status', status: 'discussing' }).title).toBe(
      'Анна перевёл(а) идею в «Обсуждаем»',
    );
  });

  it('names the Assistant a change came through', () => {
    expect(showIdea({ event: 'comment', text: 'Да', via: 'Claude' }).title).toBe(
      'Анна через Claude написала в «Список подарков»',
    );
  });
});

/** Idea Notifications with a field missing or wrong. */
const IDEAS_THAT_CANT_BE_READ: [string, string][] = [
  ...(['event', 'actorName', 'actorGrammaticalGender', 'ideaTitle', 'url'] as const).flatMap(
    (field): [string, string][] => [
      [
        `an Idea Notification missing its ${field}`,
        JSON.stringify({ ...IDEA, [field]: undefined }),
      ],
      [`an Idea Notification whose ${field} is wrong`, JSON.stringify({ ...IDEA, [field]: 7 })],
    ],
  ),
  ['an Idea Notification of an unknown event', JSON.stringify({ ...IDEA, event: 'liked' })],
  ['an Idea comment without its text', JSON.stringify({ ...IDEA, event: 'comment' })],
  ['an Idea question without its text', JSON.stringify({ ...IDEA, event: 'question' })],
  ['an Idea decline without its reason', JSON.stringify({ ...IDEA, event: 'decline' })],
  ['an Idea status change without its status', JSON.stringify({ ...IDEA, event: 'status' })],
  [
    'an Idea status change to an unknown status',
    JSON.stringify({ ...IDEA, event: 'status', status: 'paused' }),
  ],
  ['an Idea Notification whose Assistant is not text', JSON.stringify({ ...IDEA, via: 7 })],
];

const MONTH_REMINDER = { type: 'monthReminder', month: '2026-11', url: '/goals/reviews/2026-11' };

describe('the month Reminder', () => {
  it('asks to rate the month just ended, under «Итоги месяца», and opens its review', () => {
    expect(readPushMessage(JSON.stringify(MONTH_REMINDER), new Date(2026, 11, 1, 9, 0))).toEqual({
      title: 'Итоги месяца',
      body: 'Пора оценить ноябрь',
      url: '/goals/reviews/2026-11',
    });
  });
});

/** Month Reminders with a field missing or wrong. */
const MONTH_REMINDERS_THAT_CANT_BE_READ = (['month', 'url'] as const).flatMap(
  (field): [string, string][] => [
    [
      `a month Reminder missing its ${field}`,
      JSON.stringify({ ...MONTH_REMINDER, [field]: undefined }),
    ],
    [`a month Reminder whose ${field} is wrong`, JSON.stringify({ ...MONTH_REMINDER, [field]: 7 })],
  ],
);

const COURSE_REMINDER = {
  type: 'courseReminder',
  courseName: 'Плавание',
  childName: 'Маша',
  day: '2026-11-15',
  left: 0,
  packageLessons: 8,
  packageSum: 120,
  packageCurrency: 'EUR',
  url: '/lessons/c1',
} as const satisfies CourseReminderPayload;

describe('the Reminder of a Course due a Payment', () => {
  const show = (fields: Partial<CourseReminderPayload>, now = NOW) =>
    readPushMessage(JSON.stringify({ ...COURSE_REMINDER, ...fields }), now);

  it('says whose Lesson is to be paid for and how much, and opens the Course', () => {
    expect(show({})).toEqual({
      title: 'Сегодня «Плавание», Маша: пора платить',
      body: '120\u00a0€ за 8 уроков',
      url: '/lessons/c1',
    });
  });

  it.each([
    [1, 'За 1 урок'],
    [2, 'За 2 урока'],
    [21, 'За 21 урок'],
    [100, 'За 100 уроков'],
  ])('counts a Package of %i Lessons', (packageLessons, body) => {
    expect(show({ packageLessons, packageSum: null }).body).toBe(body);
  });

  it.each([
    [-2, 'Долг 2 урока. За 8 уроков'],
    [-5, 'Долг 5 уроков. За 8 уроков'],
    [1, 'За 8 уроков'],
  ])('with %i left says a debt only below zero', (left, body) => {
    expect(show({ left, packageSum: null }).body).toBe(body);
  });

  it('writes the sum with its cents and currency', () => {
    expect(show({ packageSum: 12500.5, packageCurrency: 'RUB' }).body).toBe(
      '12\u00a0500,50\u00a0₽ за 8 уроков',
    );
  });

  it('says «Вчера», then the date, when it arrives late', () => {
    expect(show({}, new Date(2026, 10, 16, 8, 0)).title).toBe(
      'Вчера «Плавание», Маша: пора платить',
    );
    expect(show({}, new Date(2026, 10, 17, 8, 0)).title).toBe(
      '15 нояб. «Плавание», Маша: пора платить',
    );
  });
});

/** Course Reminders with a field missing or wrong. */
const COURSE_REMINDERS_THAT_CANT_BE_READ = Object.keys(COURSE_REMINDER)
  .filter((field) => field !== 'type')
  .flatMap((field): [string, string][] => [
    [
      `a Course Reminder missing its ${field}`,
      JSON.stringify({ ...COURSE_REMINDER, [field]: undefined }),
    ],
    [
      `a Course Reminder whose ${field} is wrong`,
      JSON.stringify({ ...COURSE_REMINDER, [field]: false }),
    ],
  ]);

const ANNOUNCEMENT = { type: 'announcement', title: 'Новое', body: 'Что-то', url: '/' };

/** Announcements with a field missing or of the wrong type. */
const ANNOUNCEMENTS_THAT_CANT_BE_READ = (['title', 'body', 'url'] as const).flatMap(
  (field): [string, string][] => [
    [
      `an Announcement missing its ${field}`,
      JSON.stringify({ ...ANNOUNCEMENT, [field]: undefined }),
    ],
    [`an Announcement whose ${field} is not text`, JSON.stringify({ ...ANNOUNCEMENT, [field]: 7 })],
  ],
);

describe('the push data as it arrives', () => {
  const GENERIC = { title: 'Семья', body: '', url: '/' };

  it('is read as its payload', () => {
    const data = JSON.stringify({
      type: 'reminder',
      itemName: 'Оплатить свет',
      listName: 'Дом',
      dueDate: '2026-11-15',
      dueTime: null,
      url: '/lists/l2/items/i9',
    });

    expect(readPushMessage(data, NOW)).toEqual({
      title: 'Оплатить свет',
      body: 'Дом · сегодня',
      url: '/lists/l2/items/i9',
    });
  });

  it('is read as its payload, a Notification too', () => {
    const data = JSON.stringify(
      notification({ itemNames: ['Молоко'], addedCount: 1, actorGrammaticalGender: null }),
    );

    expect(readPushMessage(data, NOW).body).toBe('Даша добавил(а) «Молоко»');
  });

  it('is read with a field this worker doesn’t know, as a newer server may send', () => {
    const data = JSON.stringify({
      ...notification({ itemNames: ['Молоко'], addedCount: 1 }),
      origin: 'later',
    });

    expect(readPushMessage(data, NOW).body).toBe('Даша добавила «Молоко»');
  });

  it.each([
    ['no data', undefined],
    ['not JSON', 'Молоко'],
    ['JSON that is not an object', '42'],
    ['an unknown type', JSON.stringify({ type: 'birthday', url: '/' })],
    ['a Notification missing its fields', JSON.stringify({ type: 'notification', url: '/' })],
    ['a Reminder missing its fields', JSON.stringify({ type: 'reminder', itemName: 'Чай' })],
    [
      'a Notification whose Assistant is not text',
      JSON.stringify(
        notification({ itemNames: ['Чай'], addedCount: 1, via: 7 as unknown as string }),
      ),
    ],
    ...ANNOUNCEMENTS_THAT_CANT_BE_READ,
    ...DOSES_THAT_CANT_BE_READ,
    ['a dose Notification whose Assistant is not text', JSON.stringify({ ...DOSE, via: 7 })],
    ...MONTH_REMINDERS_THAT_CANT_BE_READ,
    ...IDEAS_THAT_CANT_BE_READ,
    ...COURSE_REMINDERS_THAT_CANT_BE_READ,
    [
      'a month Reminder whose month is not YYYY-MM',
      JSON.stringify({ ...MONTH_REMINDER, month: 'ноябрь' }),
    ],
  ])('that can’t be read (%s) still shows a «Семья» notification opening /', (_, data) => {
    expect(readPushMessage(data, NOW)).toEqual(GENERIC);
  });
});

describe('a Notification about Links', () => {
  // Ticket #264: the Folder and how many Links in the title, their rows' names under it.
  const links = (fields: Partial<LinksPayload>) =>
    readPushMessage(
      JSON.stringify({
        type: 'links',
        actorName: 'Даша',
        actorGrammaticalGender: 'FEMININE',
        folderName: 'Кино',
        linkNames: ['А', 'Б', 'В'],
        addedCount: 3,
        url: '/links/folders/f1',
        ...fields,
      }),
      NOW,
    );

  it('counts the Links in the title and names them all', () => {
    expect(links({})).toEqual({
      title: 'Даша добавила 3 ссылки в «Кино»',
      body: 'А, Б, В',
      url: '/links/folders/f1',
    });
  });

  it.each([
    [1, 'ссылку'],
    [21, '21 ссылку'],
    [4, '4 ссылки'],
    [5, '5 ссылок'],
  ])('uses the plural form for %i', (addedCount, counted) => {
    expect(links({ addedCount }).title).toBe(`Даша добавила ${counted} в «Кино»`);
  });

  it('follows the actor’s Grammatical gender, neutral when it isn’t set', () => {
    expect(links({ actorName: 'Боря', actorGrammaticalGender: 'MASCULINE' }).title).toBe(
      'Боря добавил 3 ссылки в «Кино»',
    );
    expect(links({ actorName: 'Саша', actorGrammaticalGender: null }).title).toBe(
      'Саша добавил(а) 3 ссылки в «Кино»',
    );
  });

  it.each([
    ['folderName', { folderName: undefined }],
    ['linkNames', { linkNames: undefined }],
    ['addedCount', { addedCount: -1 }],
  ])('is «Семья» without a proper %s', (_, fields) => {
    expect(links(fields as Partial<LinksPayload>)).toEqual({ title: 'Семья', body: '', url: '/' });
  });
});
