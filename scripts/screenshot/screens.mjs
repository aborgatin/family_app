// Every screen and state of the web app, as shot for review (README.md has the format). When a
// change adds or alters a screen, add or update its route here, so the next change shoots it too.
import fs from "node:fs";
import {
  announcementsArrived,
  answerFetch,
  closeRowWithFinger,
  connectAssistants,
  editIn,
  failClipboard,
  failFetch,
  hang,
  holdSwipeBack,
  holdTabSwipe,
  logAssistantActions,
  noChildFields,
  noLists,
  onlyChildren,
  pushDevice,
  rejectPushes,
  rowActions,
  rowMenu,
  scrollWithFinger,
  section,
  shortenTimer,
  sqlEscaped,
  swipeBackTo,
  swipeToTab,
  toSection,
  today,
  updateInstalling,
  underWorker,
} from "./helpers.mjs";

/** The «+» of «Взрослые и дети», named «Добавить» (#226). */
const ADD_MENU = 'role=banner >> role=button[name="Добавить"]';
/** Steps on /settings/family that pick this item of the «+» menu. */
const addMenu = (item) => [
  { click: ADD_MENU },
  { click: `role=menuitem[name="${item}"]` },
];
/** The first active Invite's row in «Взрослые», «Ссылка · до …». */
const INVITE_ROW = `${section("Взрослые")} >> role=button[name=/^Ссылка · до/] >> nth=0`;
/** The row «Поля профиля ›» on /settings/family (#227). */
const FIELDS_ROW = `${section("Поля профиля")} >> role=link[name="Поля профиля"]`;
/** Steps from /settings/family to «Поля профиля». */
const toFields = [
  { click: FIELDS_ROW },
  { waitFor: 'role=heading[level=1][name="Поля профиля"]' },
];
/** An Assistant action the log and Settings «Ассистенты» screenshots share (#174). */
const ACTION_ADDED = {
  assistant: "CLAUDE",
  ago: 12,
  summary: "Добавил 12 товаров в «Супермаркет», 2 пропустил",
  list: "Супермаркет",
};
/** The card of the Child with this name in «Дети» on Home. */
const childCard = (name) =>
  `role=region[name="Дети"] >> role=link[name=/${name}/]`;
const ITEM = 'role=textbox[name="Товар «Молоко 3,2%»"]';
/** Opens the nav bar's «⋯»: on the List screen the List menu, «Настройки» … «Удалить» (#286). */
const LIST_MENU = { click: 'role=banner >> role=button[name="Ещё"]' };
/** Steps from Home (or «Списки») to the «Настройки списка» screen of the List with this name. */
const listSettings = (name) => [
  { click: `role=link[name=/${name}/]` },
  LIST_MENU,
  { click: 'role=menuitem[name="Настройки"]' },
  { waitFor: 'role=textbox[name="Название"]' },
];
/** Steps from Home (or «Списки») to the question of «Удалить» in the «⋯» of the List `name`. */
const listDeleteQuestion = (name) => [
  { click: `role=link[name=/${name}/]` },
  LIST_MENU,
  { click: 'role=menuitem[name="Удалить"]' },
  { waitFor: "role=dialog" },
];
/** Steps from Home or «Списки» that delete the List `name`; the message offers «Отменить» (#287). */
const deleteList = (name) => [
  ...listDeleteQuestion(name),
  { click: 'role=dialog >> role=button[name="Удалить"]' },
  { waitFor: `role=alert >> text=Список „${name}“ удалён` },
];
/** Steps from Home that turn «Переносить купленное вниз» off on «Гипермаркет» and go back to it. */
const keepBoughtInPlaceOn = [
  ...listSettings("Гипермаркет"),
  { click: "text=Переносить купленное вниз" },
  { waitFor: 'role=switch[name="Переносить купленное вниз"][checked=false]' },
  async (page) => {
    await page.goBack();
  },
];
/** Steps from Home to the Documents of Маша's Medical card. */
const mashasDocuments = [
  { click: childCard("Маша") },
  { click: 'role=link[name="Медкарта"]' },
  { click: 'role=link[name="Документы (3)"]' },
  { waitFor: 'role=heading[level=1][name="Документы"]' },
];
/** Steps on /setup of a fresh installation: Анна registers and lands on Home with the Defaults. */
const registerFirstMember = [
  { fill: 'role=textbox[name="Электронная почта"]', value: "anna@example.com" },
  { fill: "input[type=password]", value: "password123" },
  { fill: 'role=textbox[name="Имя"]', value: "Анна" },
  { click: "text=Женский" },
  { click: 'role=button[name="Зарегистрироваться"]' },
  { waitFor: "role=link[name=/Аптека/]" },
];
/** Steps from Home to the «Категории» screen of the Shopping list with this name. */
const categories = (name) => [
  ...listSettings(name),
  { click: 'role=link[name="Категории"]' },
  { waitFor: 'role=list[name="Категории"]' },
];
/** Steps from Home to the Item screen of an open Item: its row is edited, then «Подробнее». */
const openItem = (listName, kindWord, text) => [
  { click: `role=link[name=/${listName}/]` },
  { click: `role=textbox[name="${kindWord} «${text}»"]` },
  { click: 'role=link[name="Подробнее"]' },
  { waitFor: 'role=textbox[name="Название"]' },
];
/** Steps from Home to the Item screen of a Done Item: a tap on its text. */
const openDoneItem = (listName, text) => [
  { click: `role=link[name=/${listName}/]` },
  { click: `role=link[name="${text}"]` },
  { waitFor: 'role=textbox[name="Название"]' },
];
/** Steps from Home to the «Выполненные ранее» screen of «Дела по дому». */
const doneEarlier = [
  { click: "role=link[name=/^Дела по дому/]" },
  { click: 'role=link[name="Выполненные ранее"]' },
  { waitFor: 'role=checkbox[name="Выполнено «Помыть окна»"]' },
];
/** The Modules on the screen «Главный экран» that are on until a Member hides them (#234): no trial one. */
const MODULES = ["Списки", "Медкарта", "Цели", "Идеи", "Занятия", "Поездки"];
/** The Home blocks on the screen «Главный экран» (#237) that can be hidden together: the third stays. */
const BLOCKS = ["Разделы", "Сегодня"];
/** A step on the screen «Главный экран» that flips this switch of its list «Блоки» or «Разделы». */
const switchIn = (list, checked) => (name) => async (page) => {
  await page
    .getByRole("list", { name: list })
    .getByText(name, { exact: true })
    .click();
  await page.getByRole("switch", { name, checked }).waitFor();
};
const hideModule = switchIn("Разделы", false);
/** «Ссылки» (#262) and «Рецепты» (#252), trial Modules, are off until this. */
const showModule = switchIn("Разделы", true);
const hideBlock = switchIn("Блоки", false);
/** A step on the screen «Главный экран» that moves this row of a list, at `index` from 0, to its top with the keyboard. */
const moveFirst = (list, name, index) => async (page) => {
  await page.getByRole("button", { name: `Переместить «${name}»` }).focus();
  for (const key of ["Space", ...Array(index).fill("ArrowUp"), "Space"]) {
    await page.keyboard.press(key);
    await page.waitForTimeout(300);
  }
  const rows = page.getByRole("list", { name: list }).getByRole("listitem");
  await rows.first().getByRole("switch", { name }).waitFor();
};
const moveIdeasFirst = moveFirst("Разделы", "Идеи", 3);
const movePinnedFirst = moveFirst("Блоки", "Закреплённые", 2);
/** Steps from the screen «Главный экран», opened by its address, back through Settings to Home. */
const backToHome = [
  { click: 'role=banner >> role=link[name="Настройки"]' },
  { click: 'role=banner >> role=link[name="Семья"]' },
  { waitFor: childCard("Соня") },
];
/** Home's tile «Цели» in «Разделы» (#215). */
const GOALS_TILE = 'role=region[name="Разделы"] >> role=link[name="Цели"]';
/**
 * Steps from Home that turn Goals on with the hub's offer: the «Цели» tile, «Включить» (#222: the
 * Settings switch is gone), up to the hub.
 */
const goalsOn = [
  { click: GOALS_TILE },
  { click: 'role=button[name="Включить"]' },
  { waitFor: 'role=button[name="+ Новая цель"]' },
];
/** Steps from Home that turn Goals on and open «Сферы» from «⋯» on the hub (#155). */
const goalsAreas = [
  ...goalsOn,
  { click: 'role=button[name="Ещё"]' },
  { click: 'role=menuitem[name="Сферы"]' },
  { waitFor: 'role=list[name="Сферы"]' },
];
/** Steps from Home that turn Goals on and wait for the hub's wheel card (#156). */
const goalsHub = [
  ...goalsOn,
  {
    waitFor:
      'role=region[name="Колесо сфер"] >> role=button[name="Итоги месяца"]',
  },
];
/** Steps on the hub: «⋯» → «Выключить цели», up to its sheet (#224). */
const turnOffSheet = [
  LIST_MENU,
  { click: 'role=menuitem[name="Выключить цели"]' },
  { waitFor: 'role=dialog[name="Выключить цели и сферы?"]' },
];
/** Steps on the hub: the sheet's «Выключить» (#224). */
const turnOff = [
  ...turnOffSheet,
  { click: 'role=dialog >> role=button[name="Выключить"]' },
];
/**
 * Opens the Monthly review of the month `back` months before the current one by its address
 * (quicker than through the archive «Итоги»).
 */
const openReview = (back) => async (page) => {
  const now = today();
  const first = new Date(now.getFullYear(), now.getMonth() - back, 1);
  const month = `${first.getFullYear()}-${String(first.getMonth() + 1).padStart(2, "0")}`;
  await page.goto(new URL(`/goals/reviews/${month}`, page.url()).href);
  await page.waitForSelector(
    'role=region[name="Оценки"] >> role=combobox >> nth=0',
  );
};
/** Rates the Life areas on the open review: `[name, value]` pairs. */
const rate = (ratings) =>
  ratings.map(([name, value]) => ({
    select: `role=region[name="Оценки"] >> role=combobox[name="${name}"]`,
    value,
  }));
/** Back from a review to the hub. */
const toHub = [
  { click: 'role=banner >> role=link[name="Цели и сферы"]' },
  { waitFor: 'role=region[name="Колесо сфер"] >> role=img' },
];
/**
 * Steps on the hub that add a Goal through «+ Новая цель»: `name`, a Life area (`area`, or «Без
 * сферы»), optionally next year (`year`), and for a Number its `start`, `target` and `unit`, for
 * a From habit its `habit` and `checkIns` (#161), else «По задачам» with `byTasks` (#158), else
 * «Без прогресса» (#157).
 */
const newGoal = ({
  name,
  area,
  year,
  start,
  target,
  unit,
  habit,
  checkIns,
  byTasks = false,
}) => [
  { click: 'role=button[name="+ Новая цель"]' },
  { waitFor: "role=dialog" },
  { fill: 'role=dialog >> role=textbox[name="Название"]', value: name },
  ...(area === undefined
    ? []
    : [{ select: 'role=dialog >> role=combobox[name="Сфера"]', value: area }]),
  ...(year === undefined ? [] : [{ click: `role=dialog >> text="${year}"` }]),
  ...(habit !== undefined
    ? [
        {
          select: 'role=dialog >> role=combobox[name="Как считать"]',
          value: "По привычке",
        },
        {
          select: 'role=dialog >> role=combobox[name="Привычка"]',
          value: habit,
        },
        {
          fill: 'role=dialog >> role=textbox[name="Сколько отметок"]',
          value: checkIns,
        },
      ]
    : start === undefined
      ? [
          {
            select: 'role=dialog >> role=combobox[name="Как считать"]',
            value: byTasks ? "По задачам" : "Без прогресса",
          },
        ]
      : [
          { fill: 'role=dialog >> role=textbox[name="Старт"]', value: start },
          { fill: 'role=dialog >> role=textbox[name="Цель"]', value: target },
          { fill: 'role=dialog >> role=textbox[name="Единица"]', value: unit },
        ]),
  { click: 'role=dialog >> role=button[name="Готово"]' },
  { waitFor: `role=link[name=/${name}/]` },
];
/** Steps on a Goal's page that set «Текущее значение». */
const setCurrent = (value) => [
  { fill: 'role=textbox[name="Текущее значение"]', value },
  { press: "Enter" },
  { wait: 400 },
];
/** Steps from Home that turn Goals on and open «Привычки» from the hub (#160). */
const goalsHabits = [
  ...goalsHub,
  { click: 'role=link[name="Все привычки"]' },
  { waitFor: 'role=heading[level=1][name="Привычки"]' },
];
/**
 * Steps on «Привычки» that add a Habit through «+ Новая привычка»: `name`, a Life area (`area`,
 * or «Без сферы»), and `times` a week or a month (`period` «В неделю» / «В месяц»), else daily.
 */
const newHabit = ({ name, area, period, times }) => [
  { click: 'role=button[name="+ Новая привычка"]' },
  { waitFor: "role=dialog" },
  { fill: 'role=dialog >> role=textbox[name="Название"]', value: name },
  ...(area === undefined
    ? []
    : [{ select: 'role=dialog >> role=combobox[name="Сфера"]', value: area }]),
  ...(period === undefined
    ? []
    : [
        { click: `role=dialog >> text="${period}"` },
        {
          select: 'role=dialog >> role=combobox[name="Сколько раз"]',
          value: times,
        },
      ]),
  { click: 'role=dialog >> role=button[name="Готово"]' },
  { waitFor: `role=region[name="${name}"]` },
];
/** Steps on «Привычки» that check `name` in on the days `days` (0 Monday … 6 Sunday) of the week. */
const checkInOn = (name, days) =>
  days.flatMap((day) => [
    {
      click: `role=group[name="Неделя «${name}»"] >> role=checkbox >> nth=${day}`,
    },
    { wait: 200 },
  ]);
/** Steps from Home to «Привычки» with three Habits, two checked in this week (#160). */
const goalsWithHabits = [
  ...goalsHabits,
  ...newHabit({
    name: "Бег",
    area: "Здоровье и спорт",
    period: "В неделю",
    times: "3 раза в неделю",
  }),
  ...newHabit({ name: "Вода" }),
  ...newHabit({
    name: "Читать",
    area: "Развитие",
    period: "В месяц",
    times: "8 раз в месяц",
  }),
  ...checkInOn("Бег", [0, 2]),
  ...checkInOn("Вода", [0, 1, 2, 3]),
];
/**
 * This and last calendar year by the run's date, as the hub's switcher «Год» shows them: in a
 * step, so a route's own `date` applies. `LAST_YEAR` is the one at load (`--date`'s), for names.
 */
const thisYear = () => String(today().getFullYear());
const lastYear = () => String(today().getFullYear() - 1);
const LAST_YEAR = lastYear();
/**
 * A step that moves the Goals with these names to last year in the database, then reloads so the
 * app pulls them (the trigger gives each a new Version). No screen makes a past year's Goal, and
 * next year takes new Goals only from November, so a screen with another year than this one uses
 * last year's: the switcher offers it, and its Goals carry over to this year, on any day.
 */
const toLastYear =
  (...names) =>
  async (page, { sql }) => {
    const quoted = names.map((name) => `'${sqlEscaped(name)}'`).join(", ");
    await sql(
      `UPDATE goal SET year = ${lastYear()} WHERE name IN (${quoted});`,
    );
    await page.reload();
    await page.waitForSelector('role=combobox[name="Год"]');
  };
/** Steps on «Привычки», with `goalsWithHabits`, back to the hub. */
const habitsToHub = [
  { click: 'role=banner >> role=link[name="Цели и сферы"]' },
  { waitFor: 'role=button[name="+ Новая цель"]' },
];
/** Steps on the hub to «Привычки». */
const hubToHabits = [
  { click: 'role=link[name="Все привычки"]' },
  { waitFor: 'role=heading[level=1][name="Привычки"]' },
];
/**
 * Steps from Home to «Привычки» whose «Бег» two Goals count (#161): «Полумарафон» this year
 * and «Бег <last year>»; «Вода» counted by none.
 */
const goalsWithHabitGoals = [
  ...goalsWithHabits,
  ...habitsToHub,
  ...newGoal({
    name: "Полумарафон",
    area: "Здоровье и спорт",
    habit: "Бег",
    checkIns: "100",
  }),
  ...newGoal({ name: `Бег ${LAST_YEAR}`, habit: "Бег", checkIns: "150" }),
  toLastYear(`Бег ${LAST_YEAR}`),
  ...hubToHabits,
];
/** Steps on «Привычки» that open the actions of the Habit `name` and pick `action`. */
const habitAction = (name, action) => [
  { click: `role=button[name=/^${name}/]` },
  { click: `role=dialog[name="${name}"] >> role=button[name="${action}"]` },
];
/** Steps from Home to the hub with three Goals of this year, one on its way (#157). */
const goalsHubWithGoals = [
  ...goalsHub,
  ...newGoal({
    name: "Полумарафон",
    area: "Здоровье и спорт",
    start: "0",
    target: "21,1",
    unit: "км",
  }),
  ...newGoal({
    name: "Вес",
    area: "Здоровье и спорт",
    start: "90",
    target: "80",
    unit: "кг",
  }),
  ...newGoal({ name: "Читать книги" }),
  { click: "role=link[name=/Вес/]" },
  { waitFor: 'role=heading[level=1][name="Вес"]' },
  ...setCurrent("85,5"),
  { click: 'role=banner >> role=link[name="Цели и сферы"]' },
  { waitFor: "role=link[name=/Полумарафон/]" },
];
/** Steps on a Goal's page that add these steps in «Задачи» with «+ Добавить» (#158). */
const addSteps = (texts) => [
  ...texts.flatMap((text) => [
    {
      fill: 'role=region[name="Задачи"] >> role=textbox[name="+ Добавить"]',
      value: text,
    },
    { press: "Enter" },
    { waitFor: `role=checkbox[name="Выполнено «${text}»"]` },
  ]),
];
/** Steps on a Goal's page that tick these steps off. */
const tickSteps = (texts) => [
  ...texts.flatMap((text) => [
    { click: `role=checkbox[name="Выполнено «${text}»"]` },
    { wait: 300 },
  ]),
];
/** The day `days` days from today, as a date input takes it (`YYYY-MM-DD`). */
const dayIn = (days) => {
  const day = today();
  day.setDate(day.getDate() + days);
  return `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, "0")}-${String(day.getDate()).padStart(2, "0")}`;
};
/**
 * Steps on a Goal's page that give its step `text` a «Срок» `days` days from today on the item
 * screen, then go back to the Goal page (#159).
 */
const dueStep = (text, days) => [
  { click: `role=textbox[name="Задача «${text}»"]` },
  { click: 'role=link[name="Подробнее"]' },
  { waitFor: 'role=textbox[name="Название"]' },
  async (page) => {
    await page.fill("input[type=date] >> nth=0", dayIn(days));
    await page.waitForTimeout(400);
  },
  { click: "role=banner >> role=link" },
  { waitFor: 'role=region[name="Задачи"]' },
];
/** Todo items `sixDue` adds. */
const RENOVATION = [
  "Купить краску",
  "Вызвать электрика",
  "Заказать плитку",
  "Купить билеты",
];
/**
 * Steps from «Списки» to Home with six todo items due (#209): the seed's two overdue ones and four
 * due today, added to the Private «Ремонт».
 */
const sixDue = [
  { click: "role=link[name=/Ремонт/]" },
  { waitFor: "text=Задач пока нет" },
  ...RENOVATION.flatMap((text) => [
    { fill: 'role=textbox[name="Новая задача"]', value: text },
    { press: "Enter" },
    { waitFor: `role=checkbox[name="Выполнено «${text}»"]` },
  ]),
  ...RENOVATION.flatMap((text) => dueStep(text, 0)),
  { click: 'role=banner >> role=link[name="Списки"]' },
  { click: 'role=banner >> role=link[name="Семья"]' },
];
/** Steps on a Goal's page back to Home, through the hub. */
const goalToHome = [
  { click: 'role=banner >> role=link[name="Цели и сферы"]' },
  { waitFor: 'role=button[name="+ Новая цель"]' },
  { click: 'role=banner >> role=link[name="Семья"]' },
  { waitFor: "text=Супермаркет" },
];
/** Opens the Goal with this name from the hub. */
const openGoal = (name) => [
  { click: `role=link[name=/${name}/]` },
  { waitFor: `role=heading[level=1][name="${name}"]` },
];
const LAST_MONTH = [
  ["Здоровье и спорт", "6"],
  ["Семья и дети", "8"],
  ["Отношения", "7"],
  ["Работа", "5"],
  ["Деньги", "4"],
  ["Развитие", "6"],
  ["Друзья", "5"],
  ["Отдых и хобби", "3"],
  ["Дом", "7"],
];
/** This month: «Друзья» not rated yet, so the solid polygon breaks there. */
const THIS_MONTH = [
  ["Здоровье и спорт", "8"],
  ["Семья и дети", "9"],
  ["Отношения", "7"],
  ["Работа", "7"],
  ["Деньги", "5"],
  ["Развитие", "4"],
  ["Отдых и хобби", "6"],
  ["Дом", "8"],
];
/** The starter Life areas, in order. */
const STARTER_AREAS = [
  "Здоровье и спорт",
  "Семья и дети",
  "Отношения",
  "Работа",
  "Деньги",
  "Развитие",
  "Друзья",
  "Отдых и хобби",
  "Дом",
];
/**
 * Fills «Ссылки» (#262) by SQL, quicker than by hand and with Links of Борис's: Анна's «Моё» with
 * one Link, her Shared «Кино» and «Рецепты» (empty), Борис's Shared «Поездки», «Кино» pinned; then
 * opens «Ссылки».
 */
const fillLinks = async (page, { sql }) => {
  await sql(`
    INSERT INTO folder (id, name, visibility, owner_id, icon, icon_color, created_at)
    SELECT f.id::uuid, f.name, 'SHARED', m.id, f.icon, f.color, now()
    FROM (VALUES
      ('f01de000-0000-4000-8000-000000000001', 'Кино', 'anna', 'star', 'red'),
      ('f01de000-0000-4000-8000-000000000002', 'Рецепты', 'anna', NULL, NULL),
      ('f01de000-0000-4000-8000-000000000003', 'Поездки', 'boris', 'plane', 'teal')
    ) AS f (id, name, owner, icon, color)
    JOIN member m ON m.email = f.owner || '@example.com';
    INSERT INTO link (id, folder_id, creator_id, address, title, note, created_at)
    SELECT l.id::uuid, coalesce(l.folder::uuid,
        (SELECT id FROM folder WHERE starting AND owner_id = (SELECT id FROM member WHERE email = 'anna@example.com'))),
      m.id, l.address, l.title, l.note, now() - l.days * interval '1 day'
    FROM (VALUES
      ('11c00000-0000-4000-8000-000000000001', 'f01de000-0000-4000-8000-000000000001', 'anna',
        'https://www.youtube.com/watch?v=dune', 'Дюна: часть третья, трейлер', 'Посмотреть вместе на выходных', 1),
      ('11c00000-0000-4000-8000-000000000002', 'f01de000-0000-4000-8000-000000000001', 'boris',
        'https://www.instagram.com/reel/C1a2b3', NULL, 'Как снимали сцену в пустыне', 2),
      ('11c00000-0000-4000-8000-000000000003', 'f01de000-0000-4000-8000-000000000001', 'boris',
        'https://t.me/kino/1204', 'Афиша на январь', NULL, 3),
      ('11c00000-0000-4000-8000-000000000004', 'f01de000-0000-4000-8000-000000000001', 'anna',
        'https://kino.example.com/films/2026/zelyonaya-milya?from=share&utm_source=app', NULL, NULL, 4),
      ('11c00000-0000-4000-8000-000000000005', 'f01de000-0000-4000-8000-000000000003', 'boris',
        'https://trains.example.com/nice', 'Поезд в Ниццу', NULL, 5),
      ('11c00000-0000-4000-8000-000000000006', NULL, 'anna',
        'https://shop.example.com/scarf', 'Зелёный шарф', NULL, 6)
    ) AS l (id, folder, creator, address, title, note, days)
    JOIN member m ON m.email = l.creator || '@example.com';
    INSERT INTO folder_pin (id, folder_id, member_id)
    SELECT gen_random_uuid(), 'f01de000-0000-4000-8000-000000000001', id
    FROM member WHERE email = 'anna@example.com';`);
  await page.reload();
  await page.waitForSelector("role=link[name=/^Поездки/]");
};
/**
 * Gives Анна two Shortcut keys (#266), one used yesterday and one never: only the hash of a key is
 * stored, so any 32 bytes do.
 */
const shortcutKeys = async (page, { sql }) => {
  await sql(`
    INSERT INTO shortcut_key (id, member_id, name, key_hash, created_at, last_used_at)
    SELECT gen_random_uuid(), m.id, k.name, sha256(k.name::bytea), now() - k.days * interval '1 day',
      now() - k.used * interval '1 day'
    FROM (VALUES ('iPhone Ани', 20, 1), ('Старый iPhone', 40, NULL::int)) AS k (name, days, used)
    JOIN member m ON m.email = 'anna@example.com';`);
  await page.reload();
};
/** The Member's Shortcut keys on /settings/shortcut. */
const SHORTCUT_KEYS = section("Команда «В Семью»");

/** Turns «Ссылки» on, so «Подключения» has the Shortcut keys, and comes back to it. */
const withLinksOn = [
  (page) => page.goto(new URL("/settings/modules", page.url()).href),
  { click: `role=list[name="Разделы"] >> text="Ссылки"` },
  { waitFor: 'role=switch[name="Ссылки"][checked=true]' },
  (page) => page.goto(new URL("/settings/assistants", page.url()).href),
];
/**
 * Gives Links of `fillLinks` what the server reads of their pages (#263), by SQL, their pictures drawn
 * here: the YouTube one keeps its own title, the Telegram one has no picture and the Instagram one
 * nothing; one picture can't be loaded.
 */
const linkPreviews = async (page, { sql }) => {
  const picture = await page.evaluate(() => {
    const canvas = document.createElement("canvas");
    canvas.width = 320;
    canvas.height = 180;
    const g = canvas.getContext("2d");
    const sky = g.createLinearGradient(0, 0, 0, 180);
    sky.addColorStop(0, "#f2b36b");
    sky.addColorStop(1, "#c4632d");
    g.fillStyle = sky;
    g.fillRect(0, 0, 320, 180);
    g.fillStyle = "#fbe6b8";
    g.beginPath();
    g.arc(175, 70, 26, 0, 2 * Math.PI);
    g.fill();
    g.fillStyle = "#5b2a18";
    g.beginPath();
    g.moveTo(0, 150);
    g.quadraticCurveTo(130, 70, 320, 160);
    g.lineTo(320, 180);
    g.lineTo(0, 180);
    g.fill();
    return canvas.toDataURL("image/jpeg", 0.9).split(",")[1];
  });
  await page.route("**/api/links/pictures/*", (route) =>
    route.request().url().endsWith("4")
      ? route.fulfill({ status: 404 })
      : route.fulfill({
          contentType: "image/jpeg",
          body: Buffer.from(picture, "base64"),
        }),
  );
  await sql(`
    UPDATE link SET page_title = p.title, picture_id = p.picture::uuid
    FROM (VALUES
      ('11c00000-0000-4000-8000-000000000001', 'Dune: Part Three | Official Trailer', '91c00000-0000-4000-8000-000000000001'),
      ('11c00000-0000-4000-8000-000000000003', 'Кино на вечер', NULL),
      ('11c00000-0000-4000-8000-000000000004', 'Зелёная миля (1999): о фильме, актёры, отзывы зрителей', '91c00000-0000-4000-8000-000000000002')
    ) AS p (id, title, picture)
    WHERE link.id = p.id::uuid;
    UPDATE link SET page_title = 'Поезд', picture_id = '91c00000-0000-4000-8000-000000000004'
    WHERE id = '11c00000-0000-4000-8000-000000000005';`);
  await page.reload();
};
/**
 * Gives two Links of `fillLinks` the descriptions the server makes of their pages (#281), by SQL: the
 * Instagram one a made-up post's text, long and with line breaks; the site's one its whole title.
 */
const linkDescriptions = async (page, { sql }) => {
  await sql(`
    UPDATE link SET page_title = 'Дюны на закате снимали четыре вечера подряд…',
      page_description = 'Пример Кино: Дюны на закате снимали четыре вечера подряд.' || E'\\n\\n'
        || 'Свет держится минут двадцать, поэтому каждый кадр сначала репетировали днём, а вечером снимали с первого раза.'
        || E'\\n\\nЧто взяли с собой:\\n— три камеры и запасные батареи\\n— палатку от ветра\\n— много воды\\n\\n'
        || 'Спасибо @primer за фотографии со съёмок. Следующая часть будет о звуке: как записать тишину в пустыне и не записать ветер.'
    WHERE id = '11c00000-0000-4000-8000-000000000002';
    UPDATE link SET page_title = 'Зелёная миля (1999): о фильме, актёры, отзывы зрителей и…',
      page_description = 'Зелёная миля (1999): о фильме, актёры, отзывы зрителей и критиков, где посмотреть'
    WHERE id = '11c00000-0000-4000-8000-000000000004';`);
  await page.reload();
};
/**
 * Checks in a real browser, which lays text out, that an empty «Описание» and «Заметка» are one line
 * high (on touch a whole 44px target) and grow with what is typed; Esc puts the saved text back.
 */
const textsGrowFromOneLine = async (page) => {
  for (const name of ["Описание", "Заметка"]) {
    const field = page.getByRole("textbox", { name });
    const measure = () =>
      field.evaluate((element) => ({
        height: element.getBoundingClientRect().height,
        line: parseFloat(getComputedStyle(element).lineHeight),
        touch: matchMedia("(pointer: coarse)").matches,
      }));
    const empty = await measure();
    const wanted = empty.touch ? 44 : empty.line;
    if (Math.abs(empty.height - wanted) > 1) {
      throw new Error(
        `empty «${name}» isn't one line high: ${JSON.stringify(empty)}`,
      );
    }
    await field.fill("Раз\nДва\nТри\nЧетыре");
    const filled = await measure();
    if (filled.height < 4 * filled.line) {
      throw new Error(
        `«${name}» doesn't grow with its text: ${JSON.stringify(filled)}`,
      );
    }
    await field.press("Escape");
    await field.blur();
  }
};
/** Steps on /links that fill it, with previews, and open the Folder «Кино» with its pictures drawn. */
const cinemaPictures = [
  fillLinks,
  linkPreviews,
  { click: "role=link[name=/^Кино/]" },
  { waitFor: 'role=link[name=/^Дюна/] >> img[style*="visible"]' },
];
/** Steps on /links that fill it and open the Folder «Кино». */
const cinemaFolder = [
  fillLinks,
  { click: "role=link[name=/^Кино/]" },
  { waitFor: "role=link[name=/^Дюна/]" },
];
/** A tiny real video (#267): H.264 in MP4, ten seconds. */
const VIDEO = fs.readFileSync(
  new URL("../../backend/src/test/resources/videos/h264.mp4", import.meta.url),
);
const VIDEO_FILE = {
  name: "IMG_0412.MOV",
  mimeType: "video/quicktime",
  buffer: VIDEO,
};
/**
 * Steps on the screen of this Link that give it a video, as a downloader would: a real one, uploaded
 * as a Link of its own and then moved here in the database, as no downloader runs.
 */
const addVideoTo = (link) => [
  async (page, { sql }) => {
    const uploaded = "11c00000-0000-4000-8000-0000000000ff";
    const cookies = await page.context().cookies();
    const xsrf = cookies.find(({ name }) => name === "XSRF-TOKEN")?.value ?? "";
    const answer = await page.request.post(
      new URL("/api/links/videos", page.url()).href,
      {
        headers: { "X-XSRF-TOKEN": decodeURIComponent(xsrf) },
        multipart: {
          linkId: uploaded,
          folderId: "f01de000-0000-4000-8000-000000000001",
          file: VIDEO_FILE,
        },
      },
    );
    if (!answer.ok())
      throw new Error(`the video wasn't taken: ${answer.status()}`);
    await sql(`
      BEGIN;
      CREATE TEMP TABLE kept AS
        SELECT video_id, video_size, video_chunk_size, video_type FROM link WHERE id = '${uploaded}';
      UPDATE link SET deleted = TRUE, address = 'https://example.com/', video_id = NULL,
        video_size = NULL, video_chunk_size = NULL, video_type = NULL
      WHERE id = '${uploaded}';
      UPDATE link SET video_id = kept.video_id, video_size = kept.video_size,
        video_chunk_size = kept.video_chunk_size, video_type = kept.video_type
      FROM kept WHERE id = '${link}';
      COMMIT;`);
    await page.reload();
  },
  { waitFor: 'role=button[name="Удалить видео"]' },
];
/** `addVideoTo` «Дюна». */
const addVideo = addVideoTo("11c00000-0000-4000-8000-000000000001");
/** The «+» of «Ссылки» and of a Folder. */
const NEW_LINK = { click: 'role=banner >> role=button[name="Новая ссылка"]' };
/** Steps that choose this file in «Новая ссылка», fill in the rest by `more` steps and send it. */
const sendVideo = (file, ...more) => [
  NEW_LINK,
  (page) => page.getByLabel("Видео с телефона").setInputFiles(file),
  ...more,
  { click: 'role=dialog >> role=button[name="Готово"]' },
];
/** Steps on a Folder's screen that save a video there as a Link without an address. */
const videoFromPhone = [
  ...sendVideo(VIDEO_FILE, {
    fill: 'role=dialog >> role=textbox[name="Заметка"]',
    value: "Утренник, 20 декабря",
  }),
  { waitFor: "role=link[name=/С телефона/]" },
];
/** Plays Device copies (#290) in the blocked service worker's place. */
const playsFromDevice = (page) =>
  page.route("**/device-videos/*", (route) =>
    route.fulfill({ contentType: "video/mp4", body: VIDEO }),
  );
/** Steps on /links to the screen of «Дюна» with its video, with a service worker as it were. */
const filmWithVideo = [
  playsFromDevice,
  ...cinemaFolder,
  { click: "role=link[name=/^Дюна/]" },
  ...addVideo,
];
/** Steps on that screen that save the video on the device, for real. */
const saveOnDevice = [
  { click: 'role=button[name="Сохранить на устройство"]' },
  { waitFor: "text=На этом устройстве" },
];
/** Reads of a video's bytes by the app wait for ever, or are answered with `status`. */
const videoReads = (status) => (page) =>
  page.route("**/api/links/videos/*", (route) =>
    route.request().resourceType() === "media"
      ? route.continue()
      : status === undefined
        ? undefined
        : route.fulfill({ status, json: { code: "internal", params: {} } }),
  );
/**
 * Plays the video on show and jumps to its ninth second, checking that a real browser does both, and
 * read it by byte ranges: the one test of playback that isn't faked (#267).
 */
const playAndSeek = async (page) => {
  const parts = [];
  page.on("response", (response) => {
    if (/\/api\/links\/videos\/./.test(response.url()))
      parts.push(response.status());
  });
  await page.reload();
  const player = page.locator("video");
  await player.waitFor();
  const played = await player.evaluate(async (v) => {
    const event = (name) =>
      new Promise((resolve) =>
        v.addEventListener(name, resolve, { once: true }),
      );
    v.muted = true;
    await v.play();
    await event("timeupdate");
    v.pause();
    const seeked = event("seeked");
    v.currentTime = 9;
    await seeked;
    return { duration: v.duration, at: v.currentTime, width: v.videoWidth };
  });
  if (
    Math.round(played.duration) !== 10 ||
    played.at !== 9 ||
    played.width !== 320
  ) {
    throw new Error(
      `the video doesn't play and seek: ${JSON.stringify(played)}`,
    );
  }
  if (parts.length === 0 || parts.some((status) => status !== 206)) {
    throw new Error(`the video wasn't read by ranges: ${parts}`);
  }
};
const posts = (...texts) => texts.map((text) => ({ kind: "POST", text }));
const HIKE = posts(
  "Собрались в поход с ночёвкой, а рюкзак уже весит как шкаф?\n\nСобрала список, по которому хожу " +
    "пятый год: что беру всегда, что только в холод, а что каждый раз лежит на дне и ни разу не " +
    "пригодилось. Дальше по порядку, от палатки до ложки. Сохраните, чтобы не искать перед выездом, " +
    "и вычеркните то, что вам не нужно: у каждого свой темп и своя спина.",
  ...[
    "Палатка: проверьте дуги дома",
    "Спальник по нижней температуре",
    "Коврик, он важнее спальника",
    "Фонарь на лоб и запасные батарейки",
    "Дождевик, даже если обещали солнце",
    "Две пары носков",
    "Аптечка: пластыри, бинт, от аллергии",
    "Вода: два литра на человека",
    "Горелка и один баллон",
    "Котелок с крышкой",
    "Ложка, она одна",
    "Крупа, расфасованная по порциям",
    "Орехи и сухофрукты в карман",
    "Соль в маленькой коробочке",
    "Спички в двух местах",
    "Карта на бумаге",
    "Заряженный телефон в режиме полёта",
    "Пакеты для мусора",
    "Верёвка, пять метров",
    "Тёплая кофта на вечер",
    "Шапка, летом тоже",
    "Мыло и полотенце",
    "Свисток каждому ребёнку",
    "И скажите дома, куда идёте\nhttps://hike.example.com/list",
  ].map((text, i) => `${i + 1}/ ${text}`),
);
const TULIPS = posts(
  "Луковицы сажаю, когда ночью стабильно меньше десяти градусов.\nГлубина: три высоты луковицы.",
);
const BREAD = posts(
  "Закваска за пять дней: мука, вода и терпение.",
  "День первый: поровну цельной муки и тёплой воды, накрыть и забыть до завтра.",
  "День второй: половину убрать, добавить свежей муки и воды.",
  "День третий: пахнет странно, так и надо.",
);
/**
 * As if a downloader ran (#268): the Links of «Кино» in each state of a video it gets, newest first
 * downloading, failed, too large and longer than ten minutes.
 */
const downloads = async (page, { sql }) => {
  await page.route("**/api/links/videos", (route) =>
    route.request().method() === "GET"
      ? route.fulfill({
          json: { maxBytes: 500 * 1024 * 1024, downloads: true },
        })
      : route.continue(),
  );
  await sql(`
    UPDATE link SET video_state = s.state
    FROM (VALUES (1, 'DOWNLOADING'), (2, 'FAILED'), (3, 'TOO_LARGE'), (4, 'LONG')) AS s (n, state)
    WHERE link.id = ('11c00000-0000-4000-8000-00000000000' || s.n)::uuid;`);
  await page.reload();
  await page.waitForSelector("text=/скачиваем видео/");
};
/** After `downloads`: «Дюна» was refused to the server, and waits for the computer at home (#269). */
const waitingForHome = async (page, { sql }) => {
  await sql(
    "UPDATE link SET video_state = 'WAITING_FOR_HOME' WHERE id = '11c00000-0000-4000-8000-000000000001';",
  );
  await page.reload();
  await page.waitForSelector("text=/видео позже/");
};
/** The screen of one Link of «Кино», by its row's name, in its state. */
const linkDownload = (name, row, shown, ...before) => ({
  name,
  group: "Links",
  path: "/links",
  isolate: true,
  steps: [
    ...cinemaFolder,
    downloads,
    ...before,
    { click: `role=link[name=${row}]` },
    { waitFor: `role=main >> text=${shown}` },
    { waitFor: "text=/^Добавил/" },
  ],
});
/**
 * Adds Links of made-up Threads posts to «Кино», as the server keeps their pages (#308), by SQL: a
 * thread of 25, a short post, one kept in part, one being kept, one failed and one that waits for the
 * home downloader (#317).
 */
const keptPages = async (page, { sql }) => {
  await sql(`
    INSERT INTO link (id, folder_id, creator_id, address, page_title, created_at)
    SELECT l.id::uuid, 'f01de000-0000-4000-8000-000000000001', m.id,
      'https://www.threads.com/@' || l.author || '/post/' || l.n, l.title, now() - l.n * interval '1 minute'
    FROM (VALUES
      ('11c00000-0000-4000-8000-000000000011', 1, 'olga.hike', 'Что взять в поход с ночёвкой'),
      ('11c00000-0000-4000-8000-000000000012', 2, 'dom.i.sad', 'Когда сажать тюльпаны'),
      ('11c00000-0000-4000-8000-000000000013', 3, 'hleb.doma', 'Закваска за пять дней'),
      ('11c00000-0000-4000-8000-000000000014', 4, 'gorod.peshkom', 'Маршрут на выходные'),
      ('11c00000-0000-4000-8000-000000000015', 5, 'zimnie.ptitsy', 'Чем кормить синиц'),
      ('11c00000-0000-4000-8000-000000000016', 6, 'lodka.i.veslo', 'Как собрать байдарку')
    ) AS l (id, n, author, title)
    JOIN member m ON m.email = 'anna@example.com';
    INSERT INTO kept_page (id, link_id, author, parts)
    SELECT gen_random_uuid(), k.link::uuid, k.author, k.parts::jsonb
    FROM (VALUES
      ('11c00000-0000-4000-8000-000000000011', 'olga.hike', $json$${JSON.stringify(HIKE)}$json$),
      ('11c00000-0000-4000-8000-000000000012', 'dom.i.sad', $json$${JSON.stringify(TULIPS)}$json$),
      ('11c00000-0000-4000-8000-000000000013', 'hleb.doma', $json$${JSON.stringify(BREAD)}$json$)
    ) AS k (link, author, parts);
    UPDATE link SET kept_posts = 25, kept_pictures = 0, kept_incomplete = false
      WHERE id = '11c00000-0000-4000-8000-000000000011';
    UPDATE link SET kept_posts = 1, kept_pictures = 0, kept_incomplete = false
      WHERE id = '11c00000-0000-4000-8000-000000000012';
    UPDATE link SET kept_posts = 4, kept_pictures = 0, kept_incomplete = true
      WHERE id = '11c00000-0000-4000-8000-000000000013';
    UPDATE link SET page_state = 'SAVING' WHERE id = '11c00000-0000-4000-8000-000000000014';
    UPDATE link SET page_state = 'FAILED' WHERE id = '11c00000-0000-4000-8000-000000000015';
    UPDATE link SET page_state = 'WAITING_FOR_HOME' WHERE id = '11c00000-0000-4000-8000-000000000016';`);
  await page.reload();
  await page.waitForSelector("role=link[name=/^Что взять/]");
};
/** The screen of one Link of `keptPages`, by its row's name; `then`: more steps on it. */
const keptPageLink = (name, row, shown, ...then) => ({
  name,
  group: "Links",
  path: "/links",
  isolate: true,
  steps: [
    ...cinemaFolder,
    keptPages,
    { click: `role=link[name=${row}]` },
    { waitFor: `role=main >> text=${shown}` },
    { waitFor: "text=/^Добавил/" },
    ...then,
  ],
});
/** Steps on the screen of a Link with a Kept page: «⋯» open; the question before it is deleted. */
const keptPageMenu = [
  LIST_MENU,
  { waitFor: 'role=menuitem[name="Скачать заново"]' },
];
const askToDeleteKeptPage = [
  LIST_MENU,
  { click: 'role=menuitem[name="Удалить сохранённое"]' },
  { waitFor: 'role=dialog[name="Удалить сохранённое?"]' },
];
/** On the screen of «Когда сажать»: getting its post again failed, which takes an hour of tries. */
const gotAgainInVain = async (page, { sql }) => {
  await sql(
    "UPDATE link SET page_state = 'FAILED' WHERE id = '11c00000-0000-4000-8000-000000000012';",
  );
  await page.reload();
  await page.waitForSelector("text=/Осталась прежняя копия/");
};
/**
 * Adds Links of made-up posts with pictures to «Кино» (#310), by SQL, the pictures drawn here: of
 * Instagram (#312) a carousel of 16 with a video in it, a single picture and a post without text; of
 * Threads a thread, and two with a video the Link may have (#314), alone in a later post and among
 * pictures; of a Telegram channel a post with three pictures (#313).
 */
const postPictures = async (page, { sql }) => {
  const drawn = await page.evaluate(() =>
    [
      [1080, 1350, "#e7dcf7"],
      [1600, 1000, "#cfe6dc"],
      [900, 1600, "#fbe6b8"],
    ].map(([w, h, colour], n) => {
      const canvas = document.createElement("canvas");
      [canvas.width, canvas.height] = [w, h];
      const g = canvas.getContext("2d");
      g.fillStyle = colour;
      g.fillRect(0, 0, w, h);
      g.fillStyle = "#4a2f5e";
      g.font = "600 84px sans-serif";
      g.fillText(["Ёжик и снег", "Лес зимой", "Каток"][n], 90, 200);
      g.beginPath();
      g.arc(w / 2, h * 0.62, w * 0.22, 0, 2 * Math.PI);
      g.fill();
      return canvas.toDataURL("image/jpeg", 0.8).split(",")[1];
    }),
  );
  await page.route("**/api/links/kept-pages/pictures/*", (route) => {
    const shape = Number(route.request().url().at(-1));
    return route.fulfill({
      contentType: "image/jpeg",
      body: Buffer.from(drawn[shape], "base64"),
    });
  });
  let pictures = 0;
  // Each its own id, as the server gives them; the last digit is its shape.
  const shown = (shape, kind = "PICTURE") => ({
    kind,
    pictureId: `91c00000-0000-4000-8000-0000000${String(pictures++).padStart(4, "0")}${shape}`,
    width: [1080, 1600, 900][shape],
    height: [1350, 1000, 1600][shape],
  });
  const kept = [
    [
      "21",
      "www.instagram.com/p/21",
      "anna.kino",
      "Зимние мультфильмы для всей семьи",
      1,
      15,
      [
        {
          kind: "POST",
          text: "Зимние мультфильмы для всей семьи.\nСобрала те, что нравятся и детям, и взрослым. Сохраняйте!",
          media: Array.from({ length: 16 }, (_, i) =>
            i === 1 ? shown(0, "VIDEO") : shown(0),
          ),
        },
      ],
    ],
    [
      "22",
      "www.instagram.com/p/22",
      "les.ryadom",
      "Лес за городом",
      1,
      1,
      [
        {
          kind: "POST",
          text: "Первый снег, и никого вокруг.",
          media: [shown(1)],
        },
      ],
    ],
    [
      "23",
      "www.instagram.com/p/23",
      "katok.zimoy",
      "Каток во дворе",
      1,
      2,
      [{ kind: "POST", text: "", media: [shown(1), shown(2)] }],
    ],
    [
      "24",
      "www.threads.com/@olga.hike/post/24",
      "olga.hike",
      "Зимний поход",
      3,
      3,
      [
        {
          kind: "POST",
          text: "Зимой в поход тоже можно. Рассказываю, как мы готовились.",
        },
        {
          kind: "POST",
          text: "1/ Место: лес рядом с домом.",
          media: [shown(1)],
        },
        {
          kind: "POST",
          text: "2/ Что взять, на двух карточках.",
          media: [shown(0), shown(0)],
        },
      ],
    ],
    [
      "25",
      "t.me/biblioteka_na_lesnoy/25",
      "Библиотека на Лесной",
      "Библиотека на Лесной",
      1,
      3,
      [
        {
          kind: "POST",
          text: "Читаем вслух по субботам\n\nВ 11:00, в детском зале. Возьмите сменную обувь.\nЗапись: https://library.example/reading",
          media: [shown(1), shown(0), shown(2)],
        },
      ],
    ],
    [
      "26",
      "www.threads.com/@lyzhi.detyam/post/26",
      "lyzhi.detyam",
      "Первые лыжи",
      3,
      0,
      [
        {
          kind: "POST",
          text: "Как поставить ребёнка на лыжи. Рассказываю, что помогло нам.",
        },
        {
          kind: "POST",
          text: "1/ Сначала без палок.",
          media: [{ ...shown(1, "VIDEO"), linkVideo: true }],
        },
        {
          kind: "POST",
          text: "2/ Потом с маленькой горки.",
          media: [shown(1, "VIDEO")],
        },
      ],
    ],
    [
      "27",
      "www.threads.com/@sneg.vo.dvore/post/27",
      "sneg.vo.dvore",
      "Снежная крепость",
      1,
      2,
      [
        {
          kind: "POST",
          text: "Крепость за час, втроём.",
          media: [
            shown(1),
            { ...shown(1, "VIDEO"), linkVideo: true },
            shown(1),
          ],
        },
      ],
    ],
  ];
  for (const [n, address, author, title, count, keptPictures, parts] of kept) {
    const id = `11c00000-0000-4000-8000-0000000000${n}`;
    await sql(`
      INSERT INTO link (id, folder_id, creator_id, address, page_title, created_at,
        kept_posts, kept_pictures, kept_incomplete)
      SELECT '${id}', 'f01de000-0000-4000-8000-000000000001', m.id,
        'https://${address}', '${title}', now() - ${n} * interval '1 second',
        ${count}, ${keptPictures}, false
      FROM member m WHERE m.email = 'anna@example.com';
      INSERT INTO kept_page (id, link_id, author, parts)
      VALUES (gen_random_uuid(), '${id}', '${author}', $json$${JSON.stringify(parts)}$json$);`);
  }
  await page.reload();
  await page.waitForSelector("role=link[name=/^Каток во дворе/]");
};
/**
 * Links to made-up articles in «Кино» (#319), while the trial of them is on: one kept, with a picture
 * drawn here, one nobody asked for, whose page turns out to have none, one being kept and one failed.
 */
const keptArticles = async (page, { sql }) => {
  const drawn = await page.evaluate(() => {
    const canvas = document.createElement("canvas");
    [canvas.width, canvas.height] = [1600, 900];
    const g = canvas.getContext("2d");
    g.fillStyle = "#cfe6dc";
    g.fillRect(0, 0, 1600, 900);
    g.strokeStyle = "#4a2f5e";
    g.lineWidth = 24;
    for (const x of [500, 1100]) {
      g.beginPath();
      g.arc(x, 560, 200, 0, 2 * Math.PI);
      g.stroke();
    }
    return canvas.toDataURL("image/jpeg", 0.8).split(",")[1];
  });
  await page.route("**/api/links/kept-pages/pictures/*", (route) =>
    route.fulfill({
      contentType: "image/jpeg",
      body: Buffer.from(drawn, "base64"),
    }),
  );
  await page.route("**/api/links/kept-pages", async (route) => {
    if (route.request().method() === "GET")
      return route.fulfill({ json: { articles: true } });
    await sql(
      "UPDATE link SET page_state = 'NOTHING' WHERE address = 'https://dvor.example/gorka';",
    );
    return route.fulfill({ status: 204 });
  });
  const picture = {
    kind: "PICTURE",
    pictureId: "91c00000-0000-4000-8000-000000000009",
    width: 1600,
    height: 900,
  };
  const parts = [
    { kind: "HEADING", text: "Как выбрать детский велосипед" },
    {
      kind: "PARAGRAPH",
      text:
        "Чаще всего велосипед берут на вырост, и ребёнок полгода боится на него сесть. " +
        "Разбираемся, что важнее возраста и на чём можно сэкономить.",
    },
    {
      kind: "PICTURE",
      text: "Колёса на 14 дюймов: ноги достают до земли",
      media: [picture],
    },
    { kind: "HEADING", text: "Рост, а не возраст" },
    {
      kind: "PARAGRAPH",
      text:
        "Поставьте ребёнка над рамой: до неё должно оставаться несколько сантиметров. Таблица " +
        "размеров есть у каждого магазина, например https://velo.example/razmery.",
    },
    {
      kind: "PARAGRAPH",
      text: "• 95–110 см: колёса 12–14 дюймов\n• 110–120 см: 16 дюймов\n• 120–135 см: 20 дюймов",
    },
    { kind: "HEADING", text: "На чём сэкономить" },
    {
      kind: "PARAGRAPH",
      text: "Скорости до шести лет не нужны. Лёгкая рама нужнее.",
    },
  ];
  await sql(`
    INSERT INTO link (id, folder_id, creator_id, address, page_title, page_state, created_at)
    SELECT l.id::uuid, 'f01de000-0000-4000-8000-000000000001', m.id, 'https://' || l.address,
      l.title, l.state, now() - l.n * interval '1 second'
    FROM (VALUES
      ('11c00000-0000-4000-8000-000000000031', 1, 'velo.example/kak-vybrat',
        'Как выбрать детский велосипед', NULL),
      ('11c00000-0000-4000-8000-000000000032', 2, 'dvor.example/gorka',
        'Горка во дворе своими руками', NULL),
      ('11c00000-0000-4000-8000-000000000033', 3, 'sad.example/rassada',
        'Рассада на подоконнике', 'SAVING'),
      ('11c00000-0000-4000-8000-000000000034', 4, 'kuhnya.example/blin',
        'Почему первый блин комом', 'FAILED')
    ) AS l (id, n, address, title, state)
    JOIN member m ON m.email = 'anna@example.com';
    INSERT INTO kept_page (id, link_id, author, parts)
    VALUES (gen_random_uuid(), '11c00000-0000-4000-8000-000000000031', 'Вера Колесова',
      $json$${JSON.stringify(parts)}$json$);
    UPDATE link SET kept_posts = 0, kept_pictures = 1, kept_incomplete = false
      WHERE id = '11c00000-0000-4000-8000-000000000031';`);
  await page.reload();
  await page.waitForSelector("role=link[name=/^Как выбрать/]");
};
/** The screen of one Link of `keptArticles`, by its row's name; `then`: more steps on it. */
const articleLink = (name, row, ...then) => ({
  name,
  group: "Links",
  path: "/links",
  isolate: true,
  steps: [
    ...cinemaFolder,
    keptArticles,
    { click: `role=link[name=${row}]` },
    { waitFor: "text=/^Добавил/" },
    ...then,
  ],
});
const SAVE_ARTICLE = 'role=menuitem[name="Сохранить текст"]';
/** `addVideoTo` the Link of `postPictures` with this number. */
const addPostVideo = (n) =>
  addVideoTo(`11c00000-0000-4000-8000-0000000000${n}`);
/** Opens the reading screen of the Link on show, which may not offer it. */
const openToRead = (page) =>
  page.goto(`${page.url().replace(/[?#].*$/, "")}/read`);
/** `openToRead`, and waits for its video. */
const readWithVideo = [openToRead, { waitFor: "video" }];
/** Every strip on the screen has its first picture. */
const picturesDrawn = (page) =>
  page.waitForFunction(() => {
    const strips = [
      ...document.querySelectorAll('[role=group][aria-label="Фотографии"]'),
    ];
    return (
      strips.length > 0 &&
      strips.every((strip) => strip.querySelector("img")?.naturalWidth > 0)
    );
  });
/** A finger's swipe sideways over the middle of an element, by `xDistance` pixels. */
const swiper = async (page, element) => {
  const cdp = await page.context().newCDPSession(page);
  return async (xDistance) => {
    const box = await element.boundingBox();
    const y = box.y + box.height / 2;
    const from = box.x + box.width / 2 - xDistance / 2;
    const touch = (type, ...touchPoints) =>
      cdp.send("Input.dispatchTouchEvent", { type, touchPoints });
    await touch("touchStart", { x: from, y });
    for (let step = 1; step <= 11; step++) {
      await touch("touchMove", { x: from + (xDistance * step) / 11, y });
      await page.waitForTimeout(16);
    }
    await touch("touchEnd");
  };
};
/**
 * The pictures stand still at this place, from 1. What says the place does so from halfway there,
 * and a swipe that begins while they still move may leave them where they were.
 */
const restsAt = async (page, pictures, place) =>
  page.waitForFunction(
    ([element, before]) => element.scrollLeft === before * element.clientWidth,
    [await pictures.elementHandle(), place - 1],
  );
/** On the carousel: a finger's swipe on a phone, the button and the keys with a mouse; back at 2. */
const swipeStrip = async (page, { hasTouch }) => {
  const strip = page.getByRole("group", { name: "Фотографии" });
  const at = async (place) => {
    await page.getByText(`${place}/16`, { exact: true }).waitFor();
    await restsAt(page, strip, place);
  };
  const height = (await strip.boundingBox()).height;
  await at(1);
  if (hasTouch) {
    const swipe = await swiper(page, strip);
    await swipe(-220);
    await at(2);
    await swipe(-220);
    await at(3);
    await swipe(220);
  } else {
    await page.getByRole("button", { name: "Следующее фото" }).click();
    await at(2);
    await strip.focus();
    await page.keyboard.press("End");
    await at(16);
    await page.keyboard.press("Home");
    await at(1);
    await page.keyboard.press("ArrowRight");
  }
  await at(2);
  if ((await strip.boundingBox()).height !== height)
    throw new Error("the strip changed its height");
};
/**
 * On the carousel, scrolled down a little: opens its first picture full screen, goes on from there
 * (its video isn't among them), and on a phone zooms in, where a swipe moves only the picture; goes
 * back to find the Link's screen as it was, and opens it again, to stand at the second.
 */
const viewPictures = async (page, { hasTouch }) => {
  const viewer = page.getByRole("dialog");
  const pages = viewer.getByRole("group", { name: "Фотографии" });
  const at = async (place) => {
    await viewer.getByText(`${place}/15`, { exact: true }).waitFor();
    await restsAt(page, pages, place);
  };
  const picture = page.getByRole("button", { name: "Фото 1 из 16" });
  await page.mouse.wheel(0, 60);
  await page.waitForFunction(() => window.scrollY > 0);
  await picture.click();
  await at(1);
  const scrolled = await page.evaluate(() => window.scrollY);
  if (hasTouch) {
    const swipe = await swiper(page, pages);
    await swipe(220);
    // Chrome itself, on any page, can lose a swipe that begins within 0.1 s of one past the end, and
    // nothing moves to tell when it is done with that one.
    await page.waitForTimeout(500);
    await at(1);
    await swipe(-220);
    await at(2);
    const cdp = await page.context().newCDPSession(page);
    await cdp.send("Emulation.setPageScaleFactor", { pageScaleFactor: 2 });
    await page.waitForFunction(() => window.visualViewport.scale > 1.5);
    const before = await page.evaluate(() => window.visualViewport.offsetLeft);
    await swipe(-150);
    await page.waitForFunction(
      (left) => window.visualViewport.offsetLeft > left,
      before,
    );
    await at(2);
    await cdp.send("Emulation.setPageScaleFactor", { pageScaleFactor: 1 });
    await page.waitForFunction(() => window.visualViewport.scale === 1);
    await swipe(-220);
    await at(3);
  } else {
    await page.keyboard.press("ArrowRight");
    await at(2);
    await viewer.getByRole("button", { name: "Следующее фото" }).click();
    await at(3);
  }
  await viewer.getByRole("button", { name: "Назад" }).click();
  await viewer.waitFor({ state: "detached" });
  await page.getByText("1/16", { exact: true }).waitFor();
  if ((await page.evaluate(() => window.scrollY)) !== scrolled)
    throw new Error("the page has moved");
  await picture.click();
  await at(1);
  await page.keyboard.press("ArrowRight");
  await at(2);
  await page.waitForFunction(() => {
    const element = document.querySelector(
      '[role=dialog] [role=group][aria-label="Фотографии"]',
    );
    return element.querySelectorAll("img").length > 1;
  });
};
/** From now on the server can't be reached for a post's pictures, nor for anything else. */
const noConnection = async (page) => {
  await page.route(
    (url) => url.pathname.startsWith("/api/"),
    (route) => route.abort(),
  );
};
/** The screen of one Link of `postPictures`, by its row's name; `then`: more steps on it. */
const postPicturesLink = (name, row, ...then) => ({
  name,
  group: "Links",
  path: "/links",
  isolate: true,
  steps: [
    ...cinemaFolder,
    postPictures,
    { click: `role=link[name=${row}]` },
    { waitFor: "text=/^Добавил/" },
    ...then,
  ],
});
/** Steps on /links, as seeded, that delete Анна's only Folder, «Моё». */
const noFolder = [
  { click: "role=link[name=/^Моё/]" },
  LIST_MENU,
  { click: 'role=menuitem[name="Настройки"]' },
  { click: 'role=button[name="Удалить папку"]' },
  { click: 'role=dialog >> role=button[name="Удалить"]' },
  { waitFor: "text=Папок пока нет" },
];

/** Scrolls to the end of «Взрослые»: its Invites, «Новая ссылка» and the footer. */
const showInvites = toSection("Взрослые", 200);

/** The «+» of «Идеи», named «Предложить идею». */
const SUGGEST = 'role=banner >> role=button[name="Предложить идею"]';
/** Steps on /ideas that suggest an Idea through «Новая идея», back on the list. */
const suggestIdea = (title, details) => [
  { click: SUGGEST },
  { fill: 'role=dialog >> role=textbox[name="Коротко"]', value: title },
  ...(details
    ? [
        {
          fill: 'role=dialog >> role=textbox[name="Подробнее"]',
          value: details,
        },
      ]
    : []),
  { click: 'role=dialog >> role=button[name="Отправить"]' },
  { waitFor: `role=region[name="Идеи"] >> role=link[name=/^${title}/]` },
];
/** Steps on /ideas that suggest two Ideas, the second the newest. */
const twoIdeas = [
  ...suggestIdea("Напоминать, когда заканчивается лекарство"),
  ...suggestIdea(
    "Подарки ко дням рождения детей",
    "Хочу видеть, у кого из детей скоро день рождения, и сразу список идей подарков, чтобы не придумывать в последний день.",
  ),
];
/**
 * An Idea of Борис's, which no screen of Анна's can make: written by SQL, made yesterday, then the
 * list reloaded.
 */
const borisIdea = async (page, { sql }) => {
  await sql(`INSERT INTO idea (id, author_id, title, details, status, created_at, last_activity_at)
    SELECT gen_random_uuid(), id, 'Тёмная тема по расписанию', 'Вечером экран слепит, днём тёмная не нужна.',
      'new', now() - interval '1 day', now() - interval '1 day'
    FROM member WHERE email = 'boris@example.com';`);
  await page.reload();
  await page.waitForSelector("role=link[name=/^Тёмная тема/]");
};

/**
 * Moves the Idea with this title to `status` by SQL (the other Member's doing, or «Не будем» without
 * a reason), as its latest activity, then reloads the screen.
 */
const ideaStatus =
  (title, status) =>
  async (page, { sql }) => {
    await sql(
      `UPDATE idea SET status = '${status}', last_activity_at = now() WHERE title = '${title}';`,
    );
    await page.reload();
    await page.waitForSelector("role=main");
  };
/** Steps on /ideas: an Idea of each status but «Новая», and one «Новая». */
const ideaOfEachStatus = [
  { waitFor: "text=Идей пока нет" },
  borisIdea,
  ...twoIdeas,
  ...suggestIdea("Виджет погоды"),
  ...suggestIdea("Общий чат"),
  ideaStatus("Тёмная тема по расписанию", "in_progress"),
  ideaStatus("Подарки ко дням рождения детей", "discussing"),
  ideaStatus("Виджет погоды", "done"),
  ideaStatus("Общий чат", "declined"),
];
/**
 * A comment of the Member with this email on the Idea with this title, by SQL (the other Member's,
 * which no screen of Анна's can write), `minutesAgo` minutes ago, then the screen reloaded.
 */
const ideaComment =
  (title, email, text, { asksAuthor = false, minutesAgo = 30 } = {}) =>
  async (page, { sql }) => {
    await sql(`INSERT INTO idea_comment
        (id, idea_id, author_id, text, asks_author, declines, created_at)
      SELECT gen_random_uuid(), idea.id, member.id, '${text}', ${asksAuthor}, FALSE,
        now() - interval '${minutesAgo} minutes'
      FROM idea, member WHERE idea.title = '${title}' AND member.email = '${email}';`);
    await page.reload();
    await page.waitForSelector("role=main");
  };
/** Steps on an Idea's screen that send a comment, a Question to the author when `ask`. */
const writeComment = (text, ask = false) => [
  ...(ask ? [{ click: 'role=button[name="Вопрос к автору"]' }] : []),
  { fill: 'role=textbox[name="Комментарий"]', value: text },
  { click: 'role=button[name="Отправить"]' },
  { waitFor: `role=region[name="Обсуждение"] >> text=${text}` },
];
/** Steps on /ideas that open the Idea with this title, at its status steps. */
const openIdea = (title) => [
  { click: `role=link[name=/^${title}/]` },
  { waitFor: 'role=group[name="Статус"]' },
];
/** Steps on /lessons that open «Новое занятие» and fill in the name, the person and the weekdays (#332). */
const fillCourse = (name, person, ...weekdays) => [
  { click: 'role=banner >> role=button[name="Новое занятие"]' },
  { fill: 'role=dialog >> role=textbox[name="Название"]', value: name },
  {
    select: 'role=dialog >> role=combobox[name="Кто занимается"]',
    value: person,
  },
  ...weekdays.map((day) => ({
    click: `role=dialog >> role=button[name="${day}"]`,
  })),
];
/** Steps on /lessons that add a Course through «Новое занятие», back on the list. */
const addCourse = (name, person, ...weekdays) => [
  ...fillCourse(name, person, ...weekdays),
  { click: 'role=dialog >> role=button[name="Готово"]' },
  { waitFor: `role=main >> role=link[name=/^${name}/]` },
];
/**
 * A step that has the Course `name` start `weeks` weeks ago with `alreadyPaid` Lessons paid for, in
 * the database, then reloads so the app pulls it: a new Course starts today, so no screen makes one
 * with past Lessons (#333).
 */
const startedWeeksAgo =
  (name, weeks, alreadyPaid) =>
  async (page, { sql }) => {
    const course = `(SELECT id FROM course WHERE name = '${sqlEscaped(name)}' AND NOT deleted)`;
    await sql(`
    UPDATE course_schedule SET applies_from = applies_from - ${weeks * 7} WHERE course_id = ${course};
    UPDATE course SET first_day = first_day - ${weeks * 7}, already_paid = ${alreadyPaid}
    WHERE id = ${course};`);
    await page.reload();
  };
/**
 * Steps on /lessons that add the Course `name` of Маша's, every Tuesday, with the usual sum `sum`
 * (`""`: none), and open its screen (#334).
 */
const openNewPaidCourse = (name, sum) => [
  ...fillCourse(name, "Маша", "Вторник"),
  ...(sum === ""
    ? []
    : [{ fill: 'role=dialog >> role=textbox[name="Сумма"]', value: sum }]),
  { click: 'role=dialog >> role=button[name="Готово"]' },
  { click: `role=main >> role=link[name=/^${name}/]` },
  { waitFor: "text=Маша · вт" },
];
/** Steps on a Course's screen that open «Оплата» for a new Payment (#334). */
const openPayment = [
  { click: 'role=button[name="Добавить оплату"]' },
  { waitFor: 'role=dialog >> role=group[name="Уроков"]' },
  { wait: 300 },
];
/** Steps on a Course's screen that record the usual Payment (#334). */
const recordPayment = [
  ...openPayment,
  { click: 'role=dialog >> role=button[name="Готово"]' },
  { waitFor: 'role=region[name="История"] >> text=Отметила Анна' },
];

/** A step on a Course's screen that opens the `nth` (from 0) Lesson of its section `header` (#335). */
const openLesson = (header, nth) => ({
  click: `role=region[name="${header}"] >> role=button >> nth=${nth}`,
});
/** A step in a Lesson's sheet that chooses one of its three segments (#335). */
const chooseOutcome = (label) => ({
  click: `role=dialog >> role=radiogroup >> text="${label}"`,
});
/** A step that saves the open sheet and waits until it is gone (#335). */
const saveSheet = async (page) => {
  await page.click('role=dialog >> role=button[name="Готово"]');
  await page.waitForSelector("role=dialog", { state: "detached" });
};
/** The day `days` days from today, `YYYY-MM-DD`. */
const dayFromToday = (days) => {
  const day = new Date();
  day.setDate(day.getDate() + days);
  return day.toLocaleDateString("sv-SE");
};

/** Steps on /lessons that open the Course `name`, then «Перерыв» (#337). */
const openBreak = (name) => [
  { click: `role=main >> role=link[name=/^${name}/]` },
  { click: "role=button[name=/^Перерыв/]" },
  { waitFor: 'role=dialog >> css=input[name="lastDay"]' },
];
/** Steps on /lessons that give the Course `name` a Break from `from` to `to`, and stay on it (#337). */
const setBreak = (name, from, to) => [
  ...openBreak(name),
  { fill: 'role=dialog >> css=input[name="firstDay"]', value: from },
  { fill: 'role=dialog >> css=input[name="lastDay"]', value: to },
  saveSheet,
];
/**
 * Steps on /lessons that add «Плавание», begun five weeks ago, with a Payment and a Break that is
 * over by now, and stay on it (#330).
 */
const endedBreak = [
  ...addCourse("Плавание", "Маша", "Вторник"),
  startedWeeksAgo("Плавание", 5, 4),
  ...setBreak("Плавание", dayFromToday(-20), dayFromToday(-10)),
  ...recordPayment,
  { waitFor: 'role=region[name="История"] >> role=button[name=/^Перерыв,/]' },
];
/** Steps on /lessons that finish the Course `name`, and stay on it (#337). */
const finishCourse = (name) => [
  { click: `role=main >> role=link[name=/^${name}/]` },
  { click: 'role=banner >> role=button[name="Изменить"]' },
  { click: 'role=dialog >> role=button[name="Завершить занятие"]' },
  { waitFor: "text=завершено" },
];
/** A step on a Course's screen that goes back to the Courses (#337). */
const backToCourses = { click: 'role=banner >> role=link[name="Занятия"]' };

/** A Course with a name longer than two lines of a phone. */
const LONG_COURSE =
  "Подготовка к олимпиаде по математике и информатике для пятого класса";
/** Every weekday, so a Course has a Lesson on whatever day the screenshots are taken (#338). */
const EVERY_DAY = [
  "Понедельник",
  "Вторник",
  "Среда",
  "Четверг",
  "Пятница",
  "Суббота",
  "Воскресенье",
];
/** Steps on /lessons that add a Course, open its «Изменить» and add Thursday to its schedule (#336). */
const editCourse = (name) => [
  ...addCourse(name, "Маша", "Понедельник", "Среда"),
  { click: `role=main >> role=link[name=/^${name}/]` },
  startedWeeksAgo(name, 3, 8),
  { click: 'role=banner >> role=button[name="Изменить"]' },
  { click: 'role=dialog >> role=button[name="Четверг"]' },
  { waitFor: "role=dialog >> text=Действует с" },
];
/** A Recipe with every field (#252). */
const BORSCH = {
  name: "Борщ",
  minutes: 90,
  servings: 4,
  ingredients: [
    ["Говядина", 500, "г", "на кости"],
    ["Свёкла", 2, "шт", "натереть на крупной тёрке"],
    ["Капуста", 300, "г"],
    ["Лук", 1, "шт", "мелко нарезать"],
    ["Томатная паста", 2, "ст. л."],
    ["Соль", null, null, "по вкусу"],
  ],
  steps: [
    "Залить мясо холодной водой, довести до кипения, снять пену и варить час на слабом огне.",
    "Обжарить лук и свёклу с томатной пастой.",
    "Добавить капусту, через 10 минут зажарку. Варить ещё 15 минут и дать настояться.",
  ],
  source: "https://example.com/recipes/borsch",
  note: "На второй день вкуснее. Для детей без перца.",
  makeAhead: true,
  kcal: 320,
  protein: 24,
};
const RECIPES = [
  BORSCH,
  { name: "Гранола", source: "https://example.com/granola" },
  { name: "Плов", minutes: 80, favourite: true },
  { name: "Блины на молоке", minutes: 30, favourite: true, makeAhead: true },
  { name: "Сырники", minutes: 25, favourite: true },
  {
    name: "Паста с креветками в сливочно-чесночном соусе",
    minutes: 20,
    favourite: true,
  },
  { name: "Салат с тунцом", favourite: true },
  { name: "Том-ям, как в отпуске", source: "https://example.com/tom-yam" },
  { name: "Котлеты из индейки", minutes: 40, makeAhead: true },
  { name: "Бабушкин пирог с яблоками" },
  {
    name: "Овощное рагу с нутом, которое получилось с первого раза",
    minutes: 30,
  },
  { name: "Шарлотка", minutes: 50 },
];
/** The id of the Recipe that `recipes` writes at this place. */
const recipeId = (index) =>
  `4ec19e00-0000-4000-8000-${String(index).padStart(12, "0")}`;
/**
 * A step that writes these Recipes by SQL, each a minute newer than the one before, then reloads
 * the screen: only «Новый рецепт» and the form would make them on the screens.
 */
const recipes =
  (rows) =>
  async (page, { sql }) => {
    const text = (value) => (value == null ? "NULL" : `'${sqlEscaped(value)}'`);
    const json = (value) => `'${sqlEscaped(JSON.stringify(value))}'::jsonb`;
    const entryId = (row, at) =>
      `00000000-0000-4000-8000-${String(row * 100 + at).padStart(12, "0")}`;
    const values = rows.map((row, index) => {
      const ingredients = (row.ingredients ?? []).map(
        ([name, amount, unit, remark], at) => ({
          id: entryId(index, at),
          name,
          amount: amount ?? null,
          unit: unit ?? null,
          remark: remark ?? null,
        }),
      );
      const steps = (row.steps ?? []).map((step, at) => ({
        id: entryId(index, 50 + at),
        text: step,
      }));
      return `('${recipeId(index)}', ${text(row.name)},
      ${row.favourite === true}, ${row.minutes ?? "NULL"}, ${row.servings ?? "NULL"},
      ${json(ingredients)}, ${json(steps)}, ${text(row.source)}, ${text(row.note)},
      ${row.makeAhead === true}, ${row.kcal ?? "NULL"}, ${row.protein ?? "NULL"},
      now() - interval '${rows.length - index} minutes')`;
    });
    await sql(`INSERT INTO recipe (id, name, favourite, minutes, servings, ingredients, steps, source,
      note, make_ahead, kcal, protein, created_at) VALUES ${values.join(",")};`);
    await page.reload();
    await page.waitForSelector("role=searchbox");
  };
/** A step on /recipes that turns the Module on, which covers and chips need (#256), and comes back. */
const recipesModuleOn = async (page, tools) => {
  const back = page.url();
  await page.goto(new URL("/settings/modules", back).href);
  // The switch turns before the choice is stored: leave only once the server has it.
  const pushed = page.waitForResponse((response) =>
    response.url().endsWith("/api/sync/push"),
  );
  await showModule("Рецепты")(page, tools);
  await pushed;
  await page.goto(back);
};
/** Steps on /recipes, with none yet, that fill it with `RECIPES`. */
const allRecipes = [
  { waitFor: "text=Сюда попадает всё, что вы сохраняете." },
  recipes(RECIPES),
];
/** Uploads a drawn picture (a dish on a table) as the cover of each of these Recipes, by name. */
const covers = (dishes) => async (page) => {
  await page.evaluate(
    async (all) => {
      const xsrf = decodeURIComponent(
        document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1] ?? "",
      );
      for (const { id, table, plate, food } of all) {
        const canvas = document.createElement("canvas");
        canvas.width = 1600;
        canvas.height = 1200;
        const g = canvas.getContext("2d");
        const round = (color, x, y, radius) => {
          g.fillStyle = color;
          g.beginPath();
          g.arc(x, y, radius, 0, 2 * Math.PI);
          g.fill();
        };
        g.fillStyle = table;
        g.fillRect(0, 0, 1600, 1200);
        round("rgba(0,0,0,.18)", 815, 625, 510);
        round(plate, 800, 600, 500);
        round(food[0], 800, 600, 390);
        for (let at = 0; at < 60; at += 1) {
          const far = 360 * Math.sqrt(((at * 37) % 60) / 60);
          round(
            food[1 + (at % (food.length - 1))],
            800 + far * Math.cos(at * 2.4),
            600 + far * Math.sin(at * 2.4),
            26 + ((at * 13) % 22),
          );
        }
        const form = new FormData();
        const photo = await new Promise((resolve) =>
          canvas.toBlob(resolve, "image/jpeg", 0.9),
        );
        form.append("file", photo, "IMG_0001.jpg");
        const answer = await fetch(`/api/recipes/${id}/cover`, {
          method: "POST",
          headers: { "X-XSRF-TOKEN": xsrf },
          body: form,
        });
        if (!answer.ok)
          throw new Error(`cover -> ${answer.status} ${await answer.text()}`);
      }
    },
    dishes.map(({ name, ...dish }) => ({
      ...dish,
      id: recipeId(RECIPES.findIndex((row) => row.name === name)),
    })),
  );
  await page.reload();
  await page.waitForSelector('role=main >> img[src^="blob:"]');
};
/** Steps on /recipes, with none yet, that fill it with `RECIPES`, some with covers (#253). */
const coveredRecipes = [
  recipesModuleOn,
  ...allRecipes,
  covers([
    {
      name: "Борщ",
      table: "#8d6748",
      plate: "#f3eee4",
      food: ["#a3202b", "#c63a3a", "#7f1522", "#f4efe6", "#5d8a3a"],
    },
    {
      name: "Плов",
      table: "#24505c",
      plate: "#dfe8ea",
      food: ["#dda23f", "#f0c46a", "#c9702b", "#7a4a26"],
    },
    {
      name: "Сырники",
      table: "#d9c7ae",
      plate: "#ffffff",
      food: ["#f6ead2", "#d99a4a", "#e8b765", "#9c2f4b"],
    },
    {
      name: "Шарлотка",
      table: "#3d3a38",
      plate: "#c9bba6",
      food: ["#e0b36a", "#f1d79b", "#c4893f"],
    },
  ]),
];
/** Steps on a Recipe's form that choose this file as its cover. */
const chooseCover = (file) => async (page) => {
  await page.getByLabel("Фото", { exact: true }).setInputFiles(file);
};
/** Steps from /recipes to the Recipe with this name. */
const openRecipe = (name) => [
  { click: `role=link[name=/^${name}/]` },
  { waitFor: `role=heading[level=1][name="${name}"]` },
];
/** Steps from /recipes to the sheet «В покупки» of the Recipe with this name. */
const toShopping = (name) => [
  ...openRecipe(name),
  { click: 'role=button[name="В покупки"]' },
  { waitFor: 'role=dialog[name="В покупки"]' },
];
/** A step on the sheet «В покупки» that chooses Супермаркет: with several Lists none is, at first. */
const toGroceries = (page) =>
  page
    .getByRole("combobox", { name: "Список" })
    .selectOption({ label: "Супермаркет" });
/** A step that puts these names on Супермаркет by SQL and loads the screen again. */
const onGroceries =
  (names) =>
  async (page, { sql }) => {
    for (const name of names) {
      await sql(`INSERT INTO item (id, list_id, text, creator_id, created_at, done)
      SELECT gen_random_uuid(), list.id, '${sqlEscaped(name)}', list.owner_id, now(), FALSE
      FROM list WHERE list.name = 'Супермаркет' AND NOT list.deleted;`);
    }
    await page.reload();
    await page.waitForSelector("role=searchbox");
  };
/** Recipes that share Ingredients, for the chips; the last names are too long for a phone. */
const DINNERS = [
  BORSCH,
  { name: "Плов", ingredients: [["Лук"], ["Рис"], ["Баранина"]] },
  { name: "Сырники", ingredients: [["Творог"], ["Яйца"]] },
  {
    name: "Паста с креветками в сливочно-чесночном соусе, как у бабушки в Одессе",
    ingredients: [["Креветки"], ["Сливки"]],
  },
  { name: "Салат с тунцом", ingredients: [["Тунец"]] },
];
/**
 * Steps from /recipes, with none yet, to Супермаркет with these `DINNERS` sent there through «В
 * покупки», one after the other.
 */
const dinnersOnGroceries = (names) => [
  { waitFor: "text=Сюда попадает всё, что вы сохраняете." },
  recipes(DINNERS),
  async (page) => {
    const list = page.url();
    for (const name of names) {
      await page.getByRole("link", { name }).click();
      await page.getByRole("button", { name: "В покупки" }).click();
      const sheet = page.getByRole("dialog", { name: "В покупки" });
      await sheet
        .getByRole("combobox", { name: "Список" })
        .selectOption({ label: "Супермаркет" });
      await sheet.getByRole("button", { name: "Добавить" }).click();
      await page.getByRole("alert").waitFor();
      await page.goto(list);
    }
    await page.goto(new URL("/lists", list).href);
    await page.getByRole("link", { name: /^Супермаркет/ }).click();
    await page.getByRole("textbox", { name: "Новый товар" }).first().waitFor();
  },
];
const CHIPS = { waitFor: section("Из рецептов") };
/** A step that presses the × of this Recipe's chip. */
const takeBack = (name) => ({
  click: `role=button[name="Убрать из списка продукты рецепта «${name}»"]`,
});
/** Steps from /recipes to the form of the Recipe with this name. */
const editRecipe = (name) => [
  ...openRecipe(name),
  { click: 'role=banner >> role=link[name="Изменить"]' },
  { waitFor: 'role=heading[level=1][name="Изменить рецепт"]' },
];

export default {
  routes: [
    // Auth
    { name: "setup", path: "/setup", auth: "fresh" },
    {
      name: "setup-field-error",
      path: "/setup",
      auth: "fresh",
      steps: [
        {
          fill: 'role=textbox[name="Электронная почта"]',
          value: "anna@example",
        },
        { click: 'role=button[name="Зарегистрироваться"]' },
        { wait: 300 },
      ],
    },
    { name: "login", path: "/login", auth: "loggedOut" },
    {
      name: "login-form-error",
      path: "/login",
      auth: "loggedOut",
      steps: [
        {
          fill: 'role=textbox[name="Электронная почта"]',
          value: "anna@example.com",
        },
        { fill: "input[type=password]", value: "wrong-password" },
        { press: "Enter" },
        { waitFor: "role=alert" },
      ],
    },
    {
      name: "invite-checking",
      path: "/invite/{inviteToken}",
      auth: "loggedOut",
      initScript: hang("/api/invites/by-token/"),
    },
    {
      name: "invite-invalid",
      path: "/invite/no-such-token-0123456789abcdefghijklmnopqrstu",
      auth: "loggedOut",
    },
    { name: "invite-form", path: "/invite/{inviteToken}", auth: "loggedOut" },
    {
      name: "reset-password",
      path: "/reset-password/{resetToken}",
      auth: "loggedOut",
    },

    // Assistants (spec #167): an Assistant's authorization sends a logged-out browser to login,
    // which then continues to it; the consent screen it opens, for a web and a loopback client.
    { name: "login-oauth", path: "/login?continue=oauth", auth: "loggedOut" },
    {
      name: "consent-claude",
      path: "/oauth/consent?scope=family%20offline_access&client_id={claudeClient}&state=s",
    },
    {
      name: "consent-chatgpt",
      path: "/oauth/consent?scope=family%20offline_access&client_id={chatGptClient}&state=s",
    },
    {
      name: "consent-claude-code",
      path: "/oauth/consent?scope=family%20offline_access&client_id={claudeCodeClient}&state=s",
    },
    {
      name: "consent-codex",
      path: "/oauth/consent?scope=family%20offline_access&client_id={codexClient}&state=s",
    },
    // «Медкарты» (#178) when the Assistant asks for `medical`: «Чтение» off, then on.
    {
      name: "consent-medical",
      path: "/oauth/consent?scope=family%20medical%20offline_access&client_id={claudeClient}&state=s",
    },
    {
      name: "consent-medical-on",
      path: "/oauth/consent?scope=family%20medical%20offline_access&client_id={claudeClient}&state=s",
      steps: [
        { click: "text=Чтение" },
        { waitFor: 'role=switch[name="Чтение"][checked=true]' },
      ],
    },
    // «Запись» (#179) when it asks for `medical_write` too: disabled while «Чтение» is off, then
    // both on.
    {
      name: "consent-medical-write",
      path: "/oauth/consent?scope=family%20medical%20medical_write%20offline_access&client_id={claudeClient}&state=s",
    },
    {
      name: "consent-medical-write-on",
      path: "/oauth/consent?scope=family%20medical%20medical_write%20offline_access&client_id={claudeClient}&state=s",
      steps: [
        { click: "text=Чтение" },
        { waitFor: 'role=switch[name="Запись"][disabled=false]' },
        { click: "text=Запись" },
        { waitFor: 'role=switch[name="Запись"][checked=true]' },
      ],
    },
    {
      name: "consent-loading",
      path: "/oauth/consent?scope=family&client_id={claudeClient}&state=s",
      initScript: hang("/api/assistants/clients/"),
    },
    {
      name: "consent-unknown",
      description:
        "a client the server doesn't know: the request no longer works",
      path: "/oauth/consent?scope=family&client_id=no-such-client&state=s",
    },

    // Home
    // «Дети» with the seed's three Children (the odd last tile at the left), «Разделы» with the
    // Goals switch off (#215: «Цели» shown all the same; «Поездки» greyed), then
    // «Закреплённые»: Анна's pinned Lists by kind, then name, Маша's «Школа» among them (#214).
    {
      name: "home",
      path: "/",
      steps: [{ waitFor: "text=Дела по дому" }, { waitFor: childCard("Соня") }],
    },
    // «Сегодня» (#209) with every kind of row, in a month's first week: the overdue todo items of the
    // seed and a Goal's step due today, one ticked there; the Habits, «Оцените ноябрь» and the
    // nearest Goal step.
    {
      name: "home-today",
      path: "/",
      date: "2026-12-03",
      isolate: true,
      steps: [
        ...goalsWithHabits,
        ...habitsToHub,
        ...newGoal({ name: "Полумарафон", area: "Здоровье и спорт" }),
        ...openGoal("Полумарафон"),
        ...addSteps(["Купить кроссовки", "Записаться на забег"]),
        ...dueStep("Купить кроссовки", 0),
        ...dueStep("Записаться на забег", 17),
        ...goalToHome,
        ...tickSteps(["Купить кроссовки"]),
        { waitFor: `${section("Сегодня")} >> text=Оцените ноябрь` },
      ],
    },
    // Six todo items due: five and «Ещё 1», then opened in place.
    {
      name: "home-today-more",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      isolate: true,
      steps: [
        ...sixDue,
        { waitFor: `${section("Сегодня")} >> role=button[name="Ещё 1"]` },
      ],
    },
    {
      name: "home-today-more-open",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      isolate: true,
      steps: [
        ...sixDue,
        { click: `${section("Сегодня")} >> role=button[name="Ещё 1"]` },
        { waitFor: `${section("Сегодня")} >> role=link[name=/Купить билеты/]` },
        { waitFor: `${section("Сегодня")} >> role=button[name="Свернуть"]` },
      ],
    },
    // Courses due a Payment (#338), above the todo items: a long name, a debt, the Member's own.
    {
      name: "home-today-lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse(LONG_COURSE, "Маша", ...EVERY_DAY),
        ...addCourse("Плавание", "Петя", ...EVERY_DAY),
        ...addCourse("Керамика", "Анна", ...EVERY_DAY),
        startedWeeksAgo("Плавание", 1, 5),
        { waitFor: "role=main >> text=долг 2" },
        { click: 'role=banner >> role=link[name="Семья"]' },
        { waitFor: `${section("Сегодня")} >> text=Петя · долг 2` },
      ],
    },
    // Nothing for today: both overdue items ticked, and Home opened again, without «Сегодня».
    {
      name: "home-today-none",
      path: "/",
      isolate: true,
      steps: [
        { waitFor: section("Сегодня") },
        async (page) => {
          const toggles = page.locator(
            `${section("Сегодня")} >> role=checkbox`,
          );
          for (let i = 0; i < (await toggles.count()); i += 1) {
            await toggles.nth(i).click({ timeout: 10_000 });
            await page.waitForTimeout(300);
          }
        },
        { click: 'role=link[name="Списки"]' },
        { waitFor: "text=Гипермаркет" },
        { click: 'role=banner >> role=link[name="Семья"]' },
        { waitFor: "text=Дела по дому" },
        async (page) => {
          await page
            .locator(section("Сегодня"))
            .waitFor({ state: "detached", timeout: 10_000 });
        },
      ],
    },
    // Two Modules hidden and «Идеи» moved to the front (#234), then every one hidden: no «Разделы».
    {
      name: "home-modules-chosen",
      path: "/settings/modules",
      isolate: true,
      steps: [
        ...["Медкарта", "Поездки"].map(hideModule),
        moveIdeasFirst,
        ...backToHome,
        { waitFor: 'role=region[name="Разделы"] >> role=link[name="Идеи"]' },
      ],
    },
    {
      name: "home-modules-hidden",
      path: "/settings/modules",
      isolate: true,
      steps: [...MODULES.map(hideModule), ...backToHome],
    },
    // The Home blocks (#237): «Закреплённые» moved to the top, then the other two hidden.
    {
      name: "home-blocks-moved",
      path: "/settings/modules",
      isolate: true,
      steps: [
        movePinnedFirst,
        ...backToHome,
        { waitFor: section("Закреплённые") },
      ],
    },
    {
      name: "home-blocks-hidden",
      path: "/settings/modules",
      isolate: true,
      steps: [...BLOCKS.map(hideBlock), ...backToHome],
    },
    // «Рецепты» turned on (#252): its tile in its place among the others.
    {
      name: "home-recipes",
      path: "/settings/modules",
      isolate: true,
      steps: [
        showModule("Рецепты"),
        ...backToHome,
        { waitFor: 'role=region[name="Разделы"] >> role=link[name="Рецепты"]' },
      ],
    },
    // Both trial Modules turned on, side by side; the same on «Главный экран».
    {
      name: "home-trial-modules",
      path: "/settings/modules",
      isolate: true,
      steps: [
        showModule("Ссылки"),
        showModule("Рецепты"),
        ...backToHome,
        { waitFor: 'role=region[name="Разделы"] >> role=link[name="Ссылки"]' },
        { waitFor: 'role=region[name="Разделы"] >> role=link[name="Рецепты"]' },
      ],
    },
    {
      name: "settings-modules-trial",
      path: "/settings/modules",
      isolate: true,
      steps: [showModule("Ссылки"), showModule("Рецепты")],
    },
    // «Идеи» counts Анна's Ideas awaiting her answer: two of Борис's questions (#215).
    {
      name: "home-ideas-count",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...twoIdeas,
        ideaComment(
          "Подарки ко дням рождения детей",
          "boris@example.com",
          "За сколько напоминать?",
          { asksAuthor: true },
        ),
        ideaComment(
          "Напоминать, когда заканчивается лекарство",
          "boris@example.com",
          "Каких лекарств?",
          { asksAuthor: true },
        ),
        { click: 'role=link[name="Семья"]' },
        { waitFor: 'role=link[name="Идеи, ждут вашего ответа: 2"]' },
      ],
    },
    // A greyed tile's tap: «Поездки появятся скоро» in a toast at the bottom (#215).
    {
      name: "home-soon-toast",
      path: "/",
      fullPage: false,
      steps: [
        { waitFor: "text=Дела по дому" },
        { click: 'role=button[name="Поездки, скоро"]' },
        { waitFor: "role=alert >> text=Поездки появятся скоро" },
      ],
    },
    // The List menu (#286), the Owner's: «Настройки», «Открепить от главной» on a pinned List, and
    // «Удалить» in red.
    {
      name: "list-menu",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Открепить от главной"]' },
      ],
    },
    // An unpinned List's «⋯»: «Закрепить на главной».
    {
      name: "list-menu-unpinned",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      fullPage: false,
      steps: [
        { click: "role=link[name=/Ремонт/]" },
        { waitFor: "text=Задач пока нет" },
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Закрепить на главной"]' },
      ],
    },
    // Борис's List: no «Удалить» for Анна.
    {
      name: "list-menu-not-owner",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гараж/]" },
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Закрепить на главной"]' },
      ],
    },

    // The same menu on a List's row (#288): a long press on touch, a right-click with a mouse. The
    // row stays grey, and the menu lies under it.
    {
      name: "list-row-menu",
      path: "/lists",
      fullPage: false,
      steps: [
        rowMenu("Гипермаркет"),
        { waitFor: "role=menuitem[name=/главной/]" },
      ],
    },
    // Its «Удалить» asks, on the same screen.
    {
      name: "list-row-menu-delete",
      path: "/lists",
      fullPage: false,
      steps: [
        rowMenu("Гипермаркет"),
        // A tap where the menu was opened by touch: a mouse click there would show a focus ring.
        async (page, { hasTouch }) => {
          const entry = page.locator('role=menuitem[name="Удалить"]');
          await (hasTouch ? entry.tap() : entry.click());
        },
        { waitFor: "role=dialog" },
      ],
    },
    // On «Закреплённые» of Home, near the bottom of the screen.
    {
      name: "home-row-menu",
      path: "/",
      fullPage: false,
      steps: [
        rowMenu("Супермаркет", section("Закреплённые")),
        { waitFor: 'role=menuitem[name="Открепить от главной"]' },
      ],
    },

    // «Списки» (#213), opened from its tile: «Покупки» the first time, one list by name, each List icon
    // with its Visibility badge (two people on a Shared list).
    {
      name: "lists-shopping",
      group: "Lists screen",
      path: "/lists",
      steps: [{ waitFor: "text=Гипермаркет" }],
    },
    // The todo kind (the second segment), chosen with a tap: Shared and Private together by name,
    // the lock on the Private «Ремонт».
    {
      name: "lists-todo",
      group: "Lists screen",
      path: "/lists",
      steps: [
        { waitFor: "text=Гипермаркет" },
        { click: 'role=radiogroup[name="Вид"] >> label:has-text("TODO")' },
        { waitFor: "text=Ремонт" },
      ],
    },
    // The same tab after a swipe left that starts on a List's row (#324): neither the List nor its
    // menu opens, and there is no circle.
    {
      name: "lists-swipe-tab",
      group: "Lists screen",
      path: "/lists",
      steps: [
        { waitFor: "text=Гипермаркет" },
        swipeToTab("TODO", "role=link[name=/Гипермаркет/]"),
        { waitFor: "text=Ремонт" },
      ],
    },
    // The same swipe held: the Lists follow the finger and «TODO» is lit.
    {
      name: "lists-swipe-tab-held",
      group: "Lists screen",
      path: "/lists",
      fullPage: false,
      steps: [
        { waitFor: "text=Гипермаркет" },
        holdTabSwipe("TODO", "role=link[name=/Гипермаркет/]", 150),
      ],
    },
    // Half the way: the circle is half full.
    {
      name: "lists-swipe-back-half",
      group: "Lists screen",
      path: "/lists",
      fullPage: false,
      steps: [
        { waitFor: "text=Гипермаркет" },
        holdSwipeBack("role=link[name=/Гипермаркет/]", 45, "waiting"),
      ],
    },
    // A swipe right on «Покупки», the first tab: the blue circle, letting go goes back to «Семья».
    {
      name: "lists-swipe-back",
      group: "Lists screen",
      path: "/lists",
      fullPage: false,
      steps: [
        { waitFor: "text=Гипермаркет" },
        holdSwipeBack("role=link[name=/Гипермаркет/]", 120, "ready"),
      ],
    },
    // «Желания», remembered on the device from the last visit.
    {
      name: "lists-wish",
      group: "Lists screen",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "WISH" },
      steps: [{ waitFor: "text=Книги" }],
    },
    // A kind with no Lists: «Списков пока нет».
    {
      name: "lists-empty",
      group: "Lists screen",
      path: "/lists",
      initScript: noLists,
      steps: [{ waitFor: "text=Списков пока нет" }],
    },
    // «+»: the new List sheet for the chosen kind.
    {
      name: "lists-new",
      group: "Lists screen",
      path: "/lists",
      fullPage: false,
      steps: [
        { waitFor: "text=Гипермаркет" },
        { click: 'role=button[name="Новый список покупок"]' },
        { waitFor: "role=dialog" },
        { wait: 300 },
      ],
    },
    // The Goals switch on: Home as with it off, the «Цели» tile opening the hub (#215).
    {
      name: "home-goals",
      group: "Goals: Home tile",
      path: "/",
      isolate: true,
      steps: [
        ...goalsOn,
        { click: 'role=banner >> role=link[name="Семья"]' },
        { waitFor: GOALS_TILE },
        { waitFor: "text=Супермаркет" },
      ],
    },
    // The Goals switch off: the hub offers to turn it on, «Включить» (#215).
    {
      name: "goals-turn-on-offer",
      group: "Goals: hub",
      path: "/",
      steps: [
        { click: GOALS_TILE },
        { waitFor: 'role=button[name="Включить"]' },
      ],
    },
    // The hub «Цели и сферы» with nothing rated yet: the wheel's spokes, «Оценок пока нет» (#156),
    // and no Goals yet: «Целей пока нет», «+ Новая цель» (#157).
    {
      name: "goals-hub",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [...goalsHub, { waitFor: "text=Оценок пока нет" }],
    },
    // The hub's «⋯» with «Выключить цели» (#224), then its sheet, then the hub after turning off.
    {
      name: "goals-hub-menu",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Выключить цели"]' },
      ],
    },
    {
      name: "goals-turn-off-sheet",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [...goalsHub, ...turnOffSheet],
    },
    {
      name: "goals-turned-off",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        ...turnOff,
        { waitFor: 'role=button[name="Включить"]' },
      ],
    },
    // Turning off without the server: Goals stay on, the hub's Toast says why (#224).
    {
      name: "goals-turn-off-offline",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        async (page) => {
          await page.evaluate(failFetch("/api/goals/switch"));
        },
        ...turnOff,
        { waitFor: "text=Нужен интернет, чтобы выключить цели" },
      ],
    },
    // One month rated, one Life area left out: a gap in the solid polygon, the month named.
    {
      name: "goals-hub-one-month",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [...goalsHub, openReview(0), ...rate(THIS_MONTH), ...toHub],
    },
    // Two months: this month solid over last month dashed, «декабрь · ноябрь».
    {
      name: "goals-hub-two-months",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        openReview(1),
        ...rate(LAST_MONTH),
        openReview(0),
        ...rate(THIS_MONTH),
        ...toHub,
      ],
    },
    // «Цели <год>» (#157): Goals by Life area, «Без сферы» last, the progress bars with the year
    // marker, a None Goal's status.
    {
      name: "goals-hub-goals",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [...goalsHubWithGoals, { waitFor: "text=Без сферы" }],
    },
    // «+ Новая цель»: the «Новая цель» sheet, a Number Goal filled in.
    {
      name: "goals-new",
      group: "Goals: «Новая цель» sheet",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        { click: 'role=button[name="+ Новая цель"]' },
        { waitFor: "role=dialog" },
        { fill: 'role=dialog >> role=textbox[name="Название"]', value: "Вес" },
        {
          fill: 'role=dialog >> role=textbox[name="Зачем"]',
          value: "Бегать легче",
        },
        {
          select: 'role=dialog >> role=combobox[name="Сфера"]',
          value: "Здоровье и спорт",
        },
        { fill: 'role=dialog >> role=textbox[name="Старт"]', value: "85,5" },
        { fill: 'role=dialog >> role=textbox[name="Цель"]', value: "80" },
        { fill: 'role=dialog >> role=textbox[name="Единица"]', value: "кг" },
        { wait: 400 },
      ],
    },
    // From 1 November the sheet takes next year too: «Год» with this year and next. On a day of
    // its own (`date`), so it shoots the same on any day; «goals-new» before November has no «Год».
    {
      name: "goals-new-next-year",
      group: "Goals: «Новая цель» sheet",
      description: "5 November: «Год» offers this year and next",
      date: "2027-11-05",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        { click: 'role=button[name="+ Новая цель"]' },
        { waitFor: "role=dialog" },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Марафон",
        },
        { waitFor: 'role=dialog >> role=radiogroup[name="Год"]' },
        { wait: 400 },
      ],
    },
    // The sheet's error: «Цель должна отличаться от старта».
    {
      name: "goals-new-error",
      group: "Goals: «Новая цель» sheet",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        { click: 'role=button[name="+ Новая цель"]' },
        { waitFor: "role=dialog" },
        { fill: 'role=dialog >> role=textbox[name="Название"]', value: "Вес" },
        { fill: 'role=dialog >> role=textbox[name="Старт"]', value: "80" },
        { fill: 'role=dialog >> role=textbox[name="Цель"]', value: "80" },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Цель должна отличаться от старта" },
      ],
    },
    // A Goal's page, a Number counting down: «85,5 → 80 кг», 45 %, «Текущее значение».
    {
      name: "goal-number",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [...goalsHubWithGoals, ...openGoal("Вес")],
    },
    // A Goal without progress: the year bar alone, and its steps «Задачи» empty: «Задач пока нет»
    // above «+ Добавить» (#158).
    {
      name: "goal-none",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [...goalsHubWithGoals, ...openGoal("Читать книги")],
    },
    // A Goal's steps (#158): open ones in «Задачи», one ticked off in «Выполнено».
    {
      name: "goal-steps",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHubWithGoals,
        ...openGoal("Полумарафон"),
        ...addSteps([
          "Записаться на забег",
          "Купить кроссовки",
          "Пробежать 15 км",
        ]),
        ...tickSteps(["Записаться на забег"]),
      ],
    },
    // A By tasks Goal (#158): «1 из 4 задач», 25 %, its bar; the steps under it.
    {
      name: "goal-by-tasks",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        ...newGoal({ name: "Ремонт", area: "Дом", byTasks: true }),
        ...openGoal("Ремонт"),
        ...addSteps(["Смета", "Найти мастера", "Обои", "Свет"]),
        ...tickSteps(["Смета"]),
        { waitFor: "text=1 из 4 задач" },
      ],
    },
    // A Goal with a Goal list (#214): its «⋯» holds only «Закрепить на главной».
    {
      name: "goal-menu",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        ...newGoal({ name: "Ремонт", area: "Дом", byTasks: true }),
        ...openGoal("Ремонт"),
        ...addSteps(["Смета"]),
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Закрепить на главной"]' },
      ],
    },
    // A pinned Goal list's row on Home: its menu holds only «Открепить от главной» (#288).
    {
      name: "home-row-menu-goal",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        ...newGoal({ name: "Ремонт", area: "Дом", byTasks: true }),
        ...openGoal("Ремонт"),
        ...addSteps(["Смета"]),
        LIST_MENU,
        { click: 'role=menuitem[name="Закрепить на главной"]' },
        // Stored by now, so leaving the page keeps it.
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Открепить от главной"]' },
        async (page) => {
          await page.goto("/");
        },
        // The seed's own List «Ремонт» isn't pinned.
        rowMenu("Ремонт", section("Закреплённые")),
        { waitFor: 'role=menuitem[name="Открепить от главной"]' },
      ],
    },
    // Deleting a Goal with steps: «Вместе с ней удалятся 4 задачи.» (#158).
    {
      name: "goal-delete-steps",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        ...newGoal({ name: "Ремонт", area: "Дом", byTasks: true }),
        ...openGoal("Ремонт"),
        ...addSteps(["Смета", "Найти мастера", "Обои", "Свет"]),
        { click: 'role=button[name="Удалить"]' },
        { waitFor: "role=dialog >> text=Вместе с ней удалятся 4 задачи." },
      ],
    },
    // At 100 %: «Отметить достигнутой», tapped: «Достигнута».
    {
      name: "goal-achieved",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHubWithGoals,
        ...openGoal("Полумарафон"),
        ...setCurrent("21,1"),
        { click: 'role=button[name="Отметить достигнутой"]' },
        { wait: 600 },
      ],
    },
    // The hub's year switcher «Год» (#159) offering last year, whose Goals these are, on this
    // year: «Целей пока нет».
    {
      name: "goals-hub-year",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHubWithGoals,
        toLastYear("Полумарафон", "Вес", "Читать книги"),
        (page) =>
          page
            .locator(
              `role=region[name="Цели ${thisYear()}"] >> text=Целей пока нет`,
            )
            .waitFor({ timeout: 10_000 }),
        // An <option> is never visible: wait for it attached.
        (page) =>
          page
            .locator(
              `role=combobox[name="Год"] >> role=option[name="${lastYear()}"]`,
            )
            .waitFor({ state: "attached", timeout: 10_000 }),
      ],
    },
    // A Goal carried over (#159): «Перенести в <этот год>» on last year's «Вес» with two open
    // steps and a Done one opens the new Goal: «85,5 → 80 кг» from its current value, the open
    // steps without Due dates.
    {
      name: "goal-carried-over",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHubWithGoals,
        toLastYear("Вес"),
        (page) =>
          page
            .locator('role=combobox[name="Год"]')
            .selectOption({ label: lastYear() }, { timeout: 10_000 }),
        (page) =>
          page
            .locator(`role=region[name="Цели ${lastYear()}"]`)
            .waitFor({ timeout: 10_000 }),
        ...openGoal("Вес"),
        ...addSteps(["Записаться в зал", "Купить весы", "Меньше сладкого"]),
        ...dueStep("Записаться в зал", 3),
        ...tickSteps(["Купить весы"]),
        (page) =>
          page
            .locator(`role=button[name="Перенести в ${thisYear()}"]`)
            .click({ timeout: 10_000 }),
        { waitFor: 'role=checkbox[name="Выполнено «Меньше сладкого»"]' },
        { wait: 400 },
      ],
    },
    // A From habit Goal's page (#161): «2 из 100 отметок · Бег», its percentage and bar.
    {
      name: "goal-from-habit",
      group: "Goals: a Goal",
      path: "/",
      isolate: true,
      steps: [
        ...goalsWithHabits,
        ...habitsToHub,
        ...newGoal({
          name: "Полумарафон",
          area: "Здоровье и спорт",
          habit: "Бег",
          checkIns: "100",
        }),
        ...openGoal("Полумарафон"),
        { waitFor: "text=/отметок · Бег/" },
      ],
    },
    // «Новая цель» «По привычке» (#161): «Привычка» and «Сколько отметок» filled in.
    {
      name: "goals-new-from-habit",
      group: "Goals: «Новая цель» sheet",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsWithHabits,
        ...habitsToHub,
        { click: 'role=button[name="+ Новая цель"]' },
        { waitFor: "role=dialog" },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Полумарафон",
        },
        {
          select: 'role=dialog >> role=combobox[name="Как считать"]',
          value: "По привычке",
        },
        {
          select: 'role=dialog >> role=combobox[name="Привычка"]',
          value: "Бег",
        },
        {
          fill: 'role=dialog >> role=textbox[name="Сколько отметок"]',
          value: "100",
        },
        { wait: 400 },
      ],
    },
    // Its error: «Выберите привычку» while none is chosen.
    {
      name: "goals-new-from-habit-error",
      group: "Goals: «Новая цель» sheet",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        { click: 'role=button[name="+ Новая цель"]' },
        { waitFor: "role=dialog" },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Полумарафон",
        },
        {
          select: 'role=dialog >> role=combobox[name="Как считать"]',
          value: "По привычке",
        },
        {
          fill: 'role=dialog >> role=textbox[name="Сколько отметок"]',
          value: "100",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Выберите привычку" },
      ],
    },
    // «Итоги: <месяц>» (#156): «Оценки» with «было N» from last month, an Anchor under its Life
    // area, «Друзья» still «—».
    {
      name: "goals-review",
      group: "Goals: Monthly reviews",
      path: "/",
      isolate: true,
      steps: [
        ...goalsAreas,
        { click: 'role=textbox[name="Название сферы «Здоровье и спорт»"]' },
        {
          fill: 'role=textbox[name="Подсказка к сфере «Здоровье и спорт»"]',
          value: "8 — тренируюсь 3 раза в неделю",
        },
        { click: 'role=heading[level=1][name="Сферы"]' },
        { waitFor: "text=8 — тренируюсь 3 раза в неделю" },
        // The Anchor saves after the field is left: let it reach the store before the reload.
        { wait: 800 },
        openReview(1),
        ...rate(LAST_MONTH),
        openReview(0),
        ...rate(THIS_MONTH),
        { waitFor: "text=было 6" },
        // «Как прошёл месяц» (#162) with each rating's change, then the answers.
        {
          fill: 'role=textbox[name="Что получилось"]',
          value: "Бегала три раза в неделю.\nСпала по 8 часов.",
        },
        {
          fill: 'role=textbox[name="Фокус на следующий месяц"]',
          value: "Сон до 23:00",
        },
        { click: "role=heading[level=1]" },
        { waitFor: 'role=region[name="Как прошёл месяц"] >> text=/↑|↓|=/' },
        { wait: 400 },
      ],
    },
    // A month before last: read-only, every select dimmed, the answers not editable.
    {
      name: "goals-review-read-only",
      group: "Goals: Monthly reviews",
      path: "/",
      isolate: true,
      steps: [...goalsHub, openReview(2)],
    },
    // An answer over 2000 characters: «Слишком длинно» (#162).
    {
      name: "goals-review-too-long",
      group: "Goals: Monthly reviews",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        openReview(0),
        {
          fill: 'role=textbox[name="Что не получилось"]',
          value: "Не успела. ".repeat(190),
        },
        { click: "role=heading[level=1]" },
        { waitFor: "text=Слишком длинно" },
      ],
    },
    // The archive «Итоги» from «⋯» → «Все итоги» (#162): the months, newest first.
    {
      name: "goals-reviews",
      group: "Goals: Monthly reviews",
      path: "/",
      isolate: true,
      steps: [
        ...goalsHub,
        { click: 'role=banner >> role=button[name="Ещё"]' },
        { click: 'role=menuitem[name="Все итоги"]' },
        { waitFor: 'role=region[name="Итоги"] >> role=link >> nth=1' },
      ],
    },
    // «Привычки сегодня» on the hub (#160): a toggle per active Habit, «1 из 3 на этой неделе».
    {
      name: "goals-hub-habits",
      group: "Goals: hub",
      path: "/",
      isolate: true,
      steps: [
        ...goalsWithHabits,
        { click: 'role=banner >> role=link[name="Цели и сферы"]' },
        { waitFor: 'role=checkbox[name="Сегодня «Вода»"]' },
      ],
    },
    // «Привычки» with none yet: «Привычек пока нет», «+ Новая привычка».
    {
      name: "goals-habits-empty",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      steps: [...goalsHabits, { waitFor: "text=Привычек пока нет" }],
    },
    // Three Habits, each with its Streak and week grid.
    {
      name: "goals-habits",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      steps: goalsWithHabits,
    },
    // A stopped Habit in «Остановленные», shown.
    {
      name: "goals-habits-stopped",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      steps: [
        ...goalsWithHabits,
        ...habitAction("Читать", "Остановить"),
        { click: 'role=button[name="Показать"]' },
        {
          waitFor:
            'role=region[name="Остановленные"] >> role=button[name=/^Читать/]',
        },
      ],
    },
    // «+ Новая привычка»: the sheet, a weekly Habit filled in.
    {
      name: "goals-habits-new",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHabits,
        { click: 'role=button[name="+ Новая привычка"]' },
        { waitFor: "role=dialog" },
        { fill: 'role=dialog >> role=textbox[name="Название"]', value: "Бег" },
        {
          select: 'role=dialog >> role=combobox[name="Сфера"]',
          value: "Здоровье и спорт",
        },
        { click: 'role=dialog >> text="В неделю"' },
        {
          select: 'role=dialog >> role=combobox[name="Сколько раз"]',
          value: "3 раза в неделю",
        },
        { wait: 400 },
      ],
    },
    // Deleting a Habit no Goal counts asks «Удалить «Бег»? Отметки удалятся.», with «Удалить»,
    // «Остановить» (#161) and «Отменить».
    {
      name: "goals-habits-delete-confirm",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsWithHabits,
        ...habitAction("Бег", "Удалить"),
        { waitFor: 'role=dialog[name="Удалить «Бег»?"]' },
        { wait: 400 },
      ],
    },
    // Deleting a Habit two Goals count names them (#161): «Цели «Полумарафон», «Бег <прошлый год>»
    // сохранят набранное…».
    {
      name: "goals-habits-delete-goals",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsWithHabitGoals,
        ...habitAction("Бег", "Удалить"),
        { waitFor: "text=/сохранят набранное/" },
        { wait: 400 },
      ],
    },
    // Deleting a Habit one Goal counts: «Цель «Полумарафон» сохранит 2 отметки…» (#161).
    {
      name: "goals-habits-delete-one-goal",
      group: "Goals: Habits",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsWithHabits,
        ...habitsToHub,
        ...newGoal({ name: "Полумарафон", habit: "Бег", checkIns: "100" }),
        ...hubToHabits,
        ...habitAction("Бег", "Удалить"),
        { waitFor: "text=/сохранит/" },
        { wait: 400 },
      ],
    },
    // «Сферы» (#155): the starter set, the first Life area given an Anchor («Подсказка»).
    {
      name: "goals-areas",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      steps: [
        ...goalsAreas,
        { click: 'role=textbox[name="Название сферы «Здоровье и спорт»"]' },
        {
          fill: 'role=textbox[name="Подсказка к сфере «Здоровье и спорт»"]',
          value: "8 — тренируюсь 3 раза в неделю",
        },
        { click: 'role=heading[level=1][name="Сферы"]' },
        { waitFor: "text=8 — тренируюсь 3 раза в неделю" },
      ],
    },
    // Edit mode: ⊖ and the drag handles.
    {
      name: "goals-areas-edit",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      steps: [...goalsAreas, editIn("Сферы")],
    },
    // Deleting a Life area asks «Удалить «Деньги»?».
    {
      name: "goals-areas-delete-confirm",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsAreas,
        editIn("Сферы"),
        { click: 'role=button[name="Удалить «Деньги»"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    // Deleting a rated Life area says how many ratings go with it: «2 оценки будут удалены» (#156).
    {
      name: "goals-areas-delete-ratings",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsHub,
        openReview(1),
        ...rate(LAST_MONTH),
        openReview(0),
        ...rate(THIS_MONTH),
        ...toHub,
        { click: 'role=button[name="Ещё"]' },
        { click: 'role=menuitem[name="Сферы"]' },
        { waitFor: 'role=list[name="Сферы"]' },
        editIn("Сферы"),
        { click: 'role=button[name="Удалить «Деньги»"]' },
        { waitFor: "text=2 оценки будут удалены" },
        { wait: 400 },
      ],
    },
    // Every Life area deleted: «Сфер пока нет», still «+ Добавить».
    {
      name: "goals-areas-empty",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      steps: [
        ...goalsAreas,
        editIn("Сферы"),
        ...STARTER_AREAS.flatMap((name) => [
          { click: `role=button[name="Удалить «${name}»"]` },
          { click: 'role=dialog >> role=button[name="Удалить"]' },
          { wait: 400 },
        ]),
        { waitFor: "text=Сфер пока нет" },
      ],
    },
    // «+ Добавить»: the «Новая сфера» sheet.
    {
      name: "goals-areas-new",
      group: "Goals: Life areas",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...goalsAreas,
        { click: 'role=button[name="+ Добавить"]' },
        { waitFor: "role=dialog" },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Творчество",
        },
        { wait: 400 },
      ],
    },
    // No Children: no «Дети» section at all.
    {
      name: "home-no-children",
      path: "/",
      initScript: onlyChildren(),
      steps: [{ waitFor: "text=Супермаркет" }],
    },
    {
      name: "home-one-child",
      path: "/",
      initScript: onlyChildren("Маша"),
      steps: [{ waitFor: "text=Супермаркет" }, { waitFor: childCard("Маша") }],
    },
    {
      // Петя has no birthday: the name only.
      name: "home-two-children",
      path: "/",
      initScript: onlyChildren("Маша", "Петя"),
      steps: [{ waitFor: "text=Супермаркет" }, { waitFor: childCard("Петя") }],
    },
    {
      // A tile reached with Tab: the focus outline.
      name: "home-child-tile-focus",
      path: "/",
      fullPage: false,
      steps: [
        { waitFor: childCard("Соня") },
        async (page) => {
          await page.locator(childCard("Маша")).focus();
          await page.keyboard.press("Tab");
        },
        { wait: 200 },
      ],
    },
    {
      name: "home-empty",
      path: "/",
      initScript: noLists,
      steps: [
        { waitFor: "text=Закрепите список через «⋯», чтобы он был здесь" },
      ],
    },
    // A fresh installation right after the first Member registers: the Default Shopping lists.
    {
      name: "home-defaults",
      path: "/setup",
      auth: "fresh",
      isolate: true,
      steps: [...registerFirstMember],
    },
    {
      name: "list-defaults-supermarket",
      path: "/setup",
      auth: "fresh",
      isolate: true,
      steps: [
        ...registerFirstMember,
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: 'role=button[name="Новая категория"]' },
      ],
    },
    {
      name: "home-scrolled",
      path: "/",
      fullPage: false,
      steps: [
        {
          eval: "document.body.style.minHeight = '3000px'; window.scrollTo(0, 120)",
        },
        { wait: 400 },
      ],
    },
    {
      name: "home-offline-popover",
      path: "/",
      offline: "afterLoad",
      steps: [
        // Home sends no requests; fail one on Settings, then go back with the globe still shown.
        { click: 'role=link[name="Настройки"]' },
        { waitFor: 'role=button[name="Нет связи с сервером"]' },
        async (page) => {
          await page.goBack();
          await page.locator('role=heading[name="Семья"]').waitFor();
        },
        { click: 'role=button[name="Нет связи с сервером"]' },
        { waitFor: "role=dialog" },
        { wait: 300 },
      ],
    },

    // Lists
    {
      name: "new-list-sheet",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      fullPage: false,
      steps: [
        { click: 'role=button[name="Новый TODO-список"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Ремонт на даче",
        },
        { click: "role=dialog >> text=Личный" },
        { wait: 400 },
      ],
    },
    {
      name: "new-list-sheet-wish",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "WISH" },
      fullPage: false,
      steps: [
        { click: 'role=button[name="Новый список желаний"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Подарки на Новый год",
        },
        { wait: 400 },
      ],
    },
    // «Новый список» from «Списки» «+» with an icon picked in «Иконка» (#212): the button next to
    // «Название».
    {
      name: "new-list-sheet-icon",
      path: "/lists",
      fullPage: false,
      steps: [
        { waitFor: "text=Гипермаркет" },
        { click: 'role=button[name="Новый список покупок"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Дача",
        },
        { click: 'role=dialog >> role=button[name="Иконка"]' },
        { click: 'role=dialog[name="Иконка"] >> role=radio[name="Самолёт"]' },
        { click: 'role=dialog[name="Иконка"] >> role=radio[name="Бирюзовый"]' },
        { click: 'role=dialog[name="Иконка"] >> role=button[name="Готово"]' },
        { wait: 400 },
      ],
    },
    {
      name: "new-list-sheet-errors",
      path: "/lists",
      fullPage: false,
      steps: [
        { click: 'role=button[name="Новый список покупок"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { wait: 400 },
      ],
    },
    {
      name: "list-shopping",
      path: "/",
      steps: [{ click: "role=link[name=/Супермаркет/]" }, { waitFor: ITEM }],
    },
    {
      name: "list-shopping-empty",
      path: "/",
      steps: [
        { click: "role=link[name=/Аптека/]" },
        { waitFor: "text=Товаров пока нет" },
      ],
    },
    {
      // Swiping back (#322), not far enough: the grey circle over a List with long names.
      name: "list-swipe-back-short",
      path: "/",
      fullPage: false,
      isolate: true,
      steps: [
        ...listSettings("Супермаркет"),
        {
          fill: 'role=textbox[name="Название"]',
          value: "Продукты на неделю и к празднику",
        },
        { press: "Enter" },
        swipeBackTo(
          "Продукты на неделю и к празднику",
          "role=heading[level=1]",
        ),
        {
          fill: 'role=textbox[name="Новый товар"]',
          value: "Молоко безлактозное 2,5%, две бутылки по литру",
        },
        { press: "Enter" },
        { waitFor: "role=textbox[name=/Молоко безлактозное/]" },
        holdSwipeBack("role=heading[level=1]", 60, "waiting"),
      ],
    },
    {
      // Far enough: the circle is blue, over an empty List.
      name: "list-swipe-back-far",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Аптека/]" },
        { waitFor: "text=Товаров пока нет" },
        holdSwipeBack("text=Товаров пока нет", 120, "ready"),
      ],
    },
    {
      // The finger on a row that can be swiped to «Удалить» (#323): open, the row only closes, then
      // the next swipe shows the circle.
      name: "list-swipe-back-row",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        closeRowWithFinger("Товары", ITEM),
        holdSwipeBack(ITEM, 120, "ready"),
      ],
    },
    {
      // A finger that goes up scrolls the List and never goes back, also when it starts on a row.
      name: "list-swipe-back-scroll",
      path: "/",
      fullPage: false,
      isolate: true,
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        { waitFor: "text=Выполненные ранее" },
        // Longer than the phone's screen, so that there is something to scroll.
        ...["Окна", "Полки", "Ковёр", "Шторы", "Плита"].flatMap((name) => [
          { fill: 'role=textbox[name="Новая задача"]', value: name },
          { press: "Enter" },
          { waitFor: `role=textbox[name="Задача «${name}»"]` },
        ]),
        scrollWithFinger('role=textbox[name="Задача «Плита»"]'),
      ],
    },
    {
      // A Shopping list with Categories: «Еда», «Бытовая химия» (empty), then the untitled Unnamed
      // category, each with its own «Новый товар»; «Новая категория» above «Куплено».
      name: "list-categories",
      path: "/",
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
      ],
    },
    {
      // «Новая категория» tapped: a new section at the end with its title being typed.
      name: "list-category-naming",
      path: "/",
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        { click: 'role=button[name="Новая категория"]' },
        { fill: 'role=textbox[name="Название категории"]', value: "Напит" },
        { wait: 200 },
      ],
    },
    {
      // Enter named it «Напитки»: the focus is in its own «Новый товар».
      name: "list-category-added",
      path: "/",
      isolate: true,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        { click: 'role=button[name="Новая категория"]' },
        { fill: 'role=textbox[name="Название категории"]', value: "Напитки" },
        { press: "Enter" },
        {
          waitFor:
            'role=region[name="Напитки"] >> role=textbox[name="Новый товар"]',
        },
        { wait: 300 },
      ],
    },
    {
      // A shopping Item being edited on a list with Categories: its Description, then the
      // Category chip «Еда ⌄».
      name: "list-item-category-chip",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { click: 'role=textbox[name="Товар «Молоко»"]' },
        { waitFor: 'role=button[name="Категория: Еда"]' },
      ],
    },
    {
      // The chip's menu: the Categories in order, «Без категории» in its place, «Еда» ticked.
      name: "list-item-category-menu",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { click: 'role=textbox[name="Товар «Молоко»"]' },
        { click: 'role=button[name="Категория: Еда"]' },
        { waitFor: "role=menu" },
        { wait: 200 },
      ],
    },
    {
      // «мо» typed in «Еда»'s «Новый товар»: up to 5 names from the List's Item history under it,
      // cleared ones included.
      name: "list-suggestions",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
          value: "мо",
        },
        { waitFor: 'role=group[name="Подсказки"]' },
        { wait: 200 },
      ],
    },
    {
      // No name in the history starts with «щ»: no suggestions, just the typed text.
      name: "list-suggestions-none",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
          value: "щ",
        },
        { wait: 200 },
      ],
    },
    {
      // «Морковь» removed from the Item history with its ×, offline (#78): gone from the suggestions
      // at once, no action sheet; «мо» stays typed and the field keeps the focus.
      name: "list-suggestion-removed-offline",
      path: "/",
      fullPage: false,
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
          value: "мо",
        },
        { click: 'role=button[name="Удалить подсказку „Морковь“"]' },
        { wait: 300 },
      ],
    },
    {
      // «молоко» added again (in «Бытовая химия»): no duplicate, the open «Молоко» in «Еда» is
      // highlighted, and the add field is empty and keeps the focus.
      name: "list-re-adding-open",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click:
            'role=region[name="Бытовая химия"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Бытовая химия"] >> role=textbox[name="Новый товар"]',
          value: " молоко",
        },
        { press: "Enter" },
        { waitFor: "[data-highlighted]" },
        { wait: 100 },
      ],
    },
    {
      // The bought «Яблоки» added again in «Бытовая химия», offline: it leaves «Куплено» and is open
      // in «Бытовая химия» at once.
      name: "list-re-adding-bought-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click:
            'role=region[name="Бытовая химия"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Бытовая химия"] >> role=textbox[name="Новый товар"]',
          value: "яблоки",
        },
        { press: "Enter" },
        {
          waitFor:
            'role=region[name="Бытовая химия"] >> role=textbox[name="Товар «Яблоки»"]',
        },
        { wait: 200 },
      ],
    },
    {
      // Open Items by Due date (#84), the overdue ones' in red, two with ↻ (#86), the ones without
      // last. «Выполнено»
      // holds the last 7 days (today and 6 days ago); the row under it opens the rest.
      name: "list-todo",
      path: "/",
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        { waitFor: 'role=textbox[name^="Задача"]' },
        { waitFor: 'role=link[name="Выполненные ранее"]' },
      ],
    },
    {
      // A repeating item marked Done (#87): «Оплатить садик» (monthly, due yesterday) is in
      // «Выполнено» without ↻, and its next occurrence, made by the server, is open in its place
      // in the order, a month after the old Due date.
      name: "list-todo-repeat-done",
      path: "/",
      isolate: true,
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        { waitFor: 'role=link[name="Выполненные ранее"]' },
        { click: 'role=checkbox[name="Выполнено «Оплатить садик»"]' },
        {
          waitFor:
            'role=region[name="Выполнено"] >> role=checkbox[name="Выполнено «Оплатить садик»"]',
        },
        {
          waitFor:
            'role=region[name="Задачи"] >> role=textbox[name="Задача «Оплатить садик»"]',
        },
        { wait: 200 },
      ],
    },
    {
      // The same with no connection: the item is in «Выполнено» at once, without ↻, and the
      // next occurrence comes only when the device syncs.
      name: "list-todo-repeat-done-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        { waitFor: 'role=link[name="Выполненные ранее"]' },
        { click: 'role=checkbox[name="Выполнено «Оплатить садик»"]' },
        {
          waitFor:
            'role=region[name="Выполнено"] >> role=checkbox[name="Выполнено «Оплатить садик»"]',
        },
        { wait: 200 },
      ],
    },
    {
      // «Скрыть» pressed (#93): «Выполнено» is only the row «Выполненные ранее», without «Скрыть».
      name: "list-todo-hidden",
      path: "/",
      isolate: true,
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        {
          click: 'role=region[name="Выполнено"] >> role=button[name="Скрыть"]',
        },
        {
          waitFor:
            'role=region[name="Выполнено"] >> role=link[name="Выполненные ранее"]',
        },
        async (page) =>
          page
            .locator('role=button[name="Скрыть"]')
            .waitFor({ state: "detached" }),
        { wait: 200 },
      ],
    },
    {
      // The same with no connection: «Выполнено» empties at once.
      name: "list-todo-hidden-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        {
          click: 'role=region[name="Выполнено"] >> role=button[name="Скрыть"]',
        },
        async (page) =>
          page
            .locator('role=button[name="Скрыть"]')
            .waitFor({ state: "detached" }),
        { wait: 200 },
      ],
    },
    {
      // «Выполненные ранее» after «Скрыть»: the hidden Items of the last 7 days with the older
      // ones, most recent first.
      name: "done-earlier-hidden",
      path: "/",
      isolate: true,
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        {
          click: 'role=region[name="Выполнено"] >> role=button[name="Скрыть"]',
        },
        {
          click:
            'role=region[name="Выполнено"] >> role=link[name="Выполненные ранее"]',
        },
        { waitFor: 'role=checkbox[name="Выполнено «Помыть окна»"]' },
      ],
    },
    {
      name: "list-todo-empty",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      steps: [
        { click: "role=link[name=/Ремонт/]" },
        { waitFor: "text=Задач пока нет" },
      ],
    },
    // «Выполненные ранее»: the Done Items older than 7 days, most recent first.
    { name: "done-earlier", path: "/", steps: doneEarlier },
    {
      name: "done-earlier-edit",
      path: "/",
      steps: [...doneEarlier, editIn("Выполненные ранее")],
    },
    {
      name: "done-earlier-row-actions",
      path: "/",
      fullPage: false,
      steps: [...doneEarlier, rowActions("Выполненные ранее")],
    },
    {
      // Both ticked back on, offline: they are open again, and the screen says nothing is left.
      name: "done-earlier-empty",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        ...doneEarlier,
        { click: 'role=checkbox[name="Выполнено «Помыть окна»"]' },
        {
          click:
            'role=checkbox[name="Выполнено «Сдать батарейки в переработку»"]',
        },
        { waitFor: "text=Выполненных ранее задач нет" },
      ],
    },
    {
      // A Shopping list has no such screen.
      name: "done-earlier-not-todo",
      path: "/",
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        async (page) => {
          await page.goto(`${page.url()}/done-earlier`);
        },
        { waitFor: "role=alert" },
      ],
    },
    {
      // Enter added «Масло» and keeps the focus in «Новый товар» for the next Item.
      name: "list-item-adding",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { click: 'role=textbox[name="Новый товар"]' },
        { fill: 'role=textbox[name="Новый товар"]', value: "Масло" },
        { press: "Enter" },
        { fill: 'role=textbox[name="Новый товар"]', value: "Ке" },
        toSection("Товары", 120),
        { wait: 300 },
      ],
    },
    {
      // «Масло» typed in «Новый товар»: the Description icon button at the field's end (#79).
      name: "list-add-description-button",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { click: 'role=textbox[name="Новый товар"]' },
        {
          fill: 'role=textbox[name="Новый товар"]',
          value: "Масло сливочное 82,5%",
        },
        toSection("Товары", 120),
        { wait: 300 },
      ],
    },
    {
      // The icon tapped in «Еда»'s «Новый товар»: the grey one-line «Описание» under the typed
      // name, focused, being typed in; the suggestions hidden (#79).
      name: "list-add-description-open",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Гипермаркет/]" },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        {
          click: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
        },
        {
          fill: 'role=region[name="Еда"] >> role=textbox[name="Новый товар"]',
          value: "Мука",
        },
        {
          click:
            'role=region[name="Еда"] >> role=button[name="Добавить описание"]',
        },
        {
          fill: 'role=region[name="Еда"] >> role=textbox[name="Описание"]',
          value: "Цельнозерновая",
        },
        { wait: 300 },
      ],
    },
    {
      // The Item being edited: its grey «Описание» line, empty, under the title, and «Подробнее»
      // at the end of the line under it (#83).
      name: "list-item-description-empty",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { click: ITEM },
        { waitFor: 'role=textbox[name="Описание «Молоко 3,2%»"]' },
      ],
    },
    {
      // Tapping the cut Description line opens it in full; Enter started a second line.
      name: "list-item-description-editing",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { click: "text=Нарезанный, половинку" },
        { waitFor: 'role=textbox[name="Описание «Хлеб бородинский»"]' },
        async (page) => page.keyboard.type("\nВитрина справа от кассы"),
        { wait: 200 },
      ],
    },
    {
      // A Todo Item's Description being edited.
      name: "list-todo-description-editing",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/^Дела по дому/]" },
        { click: "text=Детская стоматология" },
        {
          waitFor:
            'role=textbox[name="Описание «Записать Машу к стоматологу»"]',
        },
      ],
    },
    {
      name: "list-item-empty-text",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { fill: ITEM, value: "" },
        { press: "Enter" },
        { waitFor: "text=Заполните это поле" },
      ],
    },
    {
      name: "list-items-edit",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        editIn("Товары"),
        toSection("Товары", 0),
      ],
    },
    {
      // Touch: the first Item swiped left; mouse: its context menu.
      name: "list-item-actions",
      path: "/",
      fullPage: false,
      steps: [{ click: "role=link[name=/Супермаркет/]" }, rowActions("Товары")],
    },
    {
      name: "list-item-delete-confirm",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        editIn("Товары"),
        { click: 'role=button[name="Удалить «Молоко 3,2%»"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // Added offline: shown at once, with the offline indicator as the only sign.
      name: "list-items-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { fill: 'role=textbox[name="Новый товар"]', value: "Кефир" },
        { press: "Enter" },
        { waitFor: 'role=textbox[name="Товар «Кефир»"]' },
      ],
    },
    {
      // Ticked off offline: under «Куплено» at once, on top, with the offline indicator.
      name: "list-item-done-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { click: 'role=checkbox[name="Куплено «Яйца, десяток»"]' },
        { waitFor: 'role=checkbox[name="Куплено «Яйца, десяток»"][checked]' },
      ],
    },
    {
      // The server rejects the change: the app-wide Toast with the reason, the server's value back.
      name: "list-save-rejected",
      path: "/",
      isolate: true,
      initScript: rejectPushes("list.owner_only"),
      steps: [
        ...listSettings("Супермаркет"),
        { click: 'role=radiogroup[name="Видимость"] >> text=Личный' },
        { waitFor: "role=alert" },
        { wait: 300 },
      ],
    },
    {
      name: "list-done-edit",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        editIn("Куплено"),
        toSection("Куплено", 0),
      ],
    },
    {
      // «Очистить» on «Куплено»: the plural action sheet.
      name: "list-clear-confirm",
      path: "/",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { click: `${section("Куплено")} >> role=button[name="Очистить"]` },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // Cleared offline: «Куплено» goes at once, with the offline indicator as the only sign.
      name: "list-cleared-offline",
      path: "/",
      isolate: true,
      offline: "afterLoad",
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        { click: `${section("Куплено")} >> role=button[name="Очистить"]` },
        { click: 'role=dialog >> role=button[name="Очистить"]' },
        async (page) =>
          page.locator(section("Куплено")).waitFor({ state: "detached" }),
        { wait: 300 },
      ],
    },
    {
      name: "list-wish",
      path: "/",
      steps: [
        { click: "role=link[name=/Подарки/]" },
        { waitFor: "text=Исполнено" },
      ],
    },
    {
      name: "list-wish-empty",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "WISH" },
      steps: [
        { click: "role=link[name=/Книги/]" },
        { waitFor: "text=Желаний пока нет" },
      ],
    },

    // The Item screen (#83), opened by «Подробнее» on the row being edited, or a Done row's text
    // A shopping Item: the name, the large «Описание» with its link, the Done toggle, who added it.
    {
      name: "item-shopping",
      path: "/",
      steps: openItem("Супермаркет", "Товар", "Хлеб бородинский"),
    },
    // A Done one: ticked, with «Купила Анна, …» under «Добавила Анна, …».
    {
      name: "item-shopping-done",
      path: "/",
      steps: openDoneItem("Супермаркет", "Сыр"),
    },
    // A todo item on a Shared list with a Due date (#84), a Repeat (#86) and an Assignee (#85):
    // «Срок», «Время», «Повтор» and «Ответственный» under the Done toggle.
    {
      name: "item-todo",
      path: "/",
      steps: openItem("Дела по дому", "Задача", "Записать Машу к стоматологу"),
    },
    // One without: «Срок» empty, «Время» and «Повтор» dimmed until there is a day, «Ответственный»
    // «Никто».
    {
      name: "item-todo-no-due-date",
      path: "/",
      steps: openItem("Дела по дому", "Задача", "Поменять лампочку в коридоре"),
    },
    // A Done one: «Срок», «Время», «Повтор» and «Ответственный» read-only.
    {
      name: "item-todo-done",
      path: "/",
      steps: openDoneItem("Дела по дому", "Оплатить интернет"),
    },
    {
      // A todo item on a Private list (#85), added here since the seed's «Ремонт» is empty: no
      // «Ответственный».
      name: "item-todo-private",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      isolate: true,
      steps: [
        { click: "role=link[name=/Ремонт/]" },
        { fill: 'role=textbox[name="Новая задача"]', value: "Купить краску" },
        { press: "Enter" },
        ...openItem("Ремонт", "Задача", "Купить краску").slice(1),
      ],
    },
    // A wish without a Description: the empty large field.
    {
      name: "item-wish",
      path: "/",
      steps: openItem("Подарки", "Желание", "Самокат"),
    },
    {
      name: "item-wish-done",
      path: "/",
      steps: openDoneItem("Подарки", "Набор фломастеров"),
    },
    {
      // The Description tapped beside its link: one field with the whole text, a paragraph added.
      name: "item-description-editing",
      path: "/",
      isolate: true,
      steps: [
        ...openItem("Супермаркет", "Товар", "Хлеб бородинский"),
        // Its first line: the middle of the text is the link.
        async (page) =>
          page
            .locator('p:has-text("Нарезанный, половинку")')
            .click({ position: { x: 8, y: 8 } }),
        async (page) =>
          page.keyboard.type("\n\nВитрина справа от кассы, верхняя полка"),
        { wait: 200 },
      ],
    },
    {
      name: "item-delete-confirm",
      path: "/",
      fullPage: false,
      steps: [
        ...openItem("Супермаркет", "Товар", "Молоко 3,2%"),
        { click: 'role=button[name="Удалить"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // An Item that is unknown, or was deleted meanwhile: the List is there, the Item is not.
      name: "item-missing",
      path: "/",
      steps: [
        { click: "role=link[name=/Супермаркет/]" },
        { waitFor: ITEM },
        async (page) =>
          page.goto(`${page.url()}/items/00000000-0000-7000-8000-000000000000`),
        { waitFor: "role=alert" },
      ],
    },
    {
      // Deleted in another tab while the Item screen is open here.
      name: "item-gone",
      path: "/",
      isolate: true,
      steps: [
        ...openItem("Супермаркет", "Товар", "Молоко 3,2%"),
        async (page) => {
          const other = await page.context().newPage();
          await other.goto(page.url());
          await other.locator('role=button[name="Удалить"]').click();
          await other
            .locator('role=dialog >> role=button[name="Удалить"]')
            .click();
          await other
            .locator(ITEM.replace("Молоко 3,2%", "Яйца, десяток"))
            .waitFor();
          await other.close();
        },
        { waitFor: "role=alert" },
      ],
    },

    // «Настройки списка», opened from «Настройки» in the List screen's «⋯»
    { name: "list-settings", path: "/", steps: listSettings("Супермаркет") },
    // Борис's Shared List: Анна may rename it, but sees no Visibility.
    {
      name: "list-settings-not-owner",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      steps: listSettings("Гараж"),
    },
    // A Wish list is always Shared: no Visibility, even for its Owner.
    { name: "list-settings-wish", path: "/", steps: listSettings("Подарки") },
    // The sheet «Иконка» from «Настройки списка» (#212), after picking purple and the star: each
    // pick saved at once.
    {
      name: "list-icon-choice",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...listSettings("Супермаркет"),
        { click: 'role=button[name="Иконка"]' },
        {
          click: 'role=dialog[name="Иконка"] >> role=radio[name="Фиолетовый"]',
        },
        { click: 'role=dialog[name="Иконка"] >> role=radio[name="Звезда"]' },
        { waitFor: 'role=radio[name="Звезда"][checked]' },
        { wait: 400 },
      ],
    },
    // «Без уведомлений» turned on by a tap on its row (#111).
    {
      name: "list-settings-muted",
      path: "/",
      isolate: true,
      steps: [
        ...listSettings("Супермаркет"),
        { click: "text=Без уведомлений" },
        { waitFor: 'role=switch[name="Без уведомлений"][checked]' },
        { wait: 400 },
      ],
    },
    // «Переносить купленное вниз» turned off (#148): back on the List, the Done «Яблоки» stays in
    // «Еда», and «Хлеб» ticked there stays in place too; no «Куплено» section, no «Очистить».
    {
      name: "list-keep-bought-in-place",
      path: "/",
      isolate: true,
      steps: [
        ...keepBoughtInPlaceOn,
        {
          waitFor:
            'role=region[name="Еда"] >> role=checkbox[name="Куплено «Яблоки»"]',
        },
        { click: 'role=checkbox[name="Куплено «Хлеб»"]' },
        { waitFor: 'role=checkbox[name="Куплено «Хлеб»"][checked]' },
        { wait: 400 },
      ],
    },
    // The same list, the Done «Яблоки» being edited in place (#150): its name a dimmed field,
    // «Описание», the Category chip «Еда ⌄» and «Подробнее», still ticked.
    {
      name: "list-keep-bought-in-place-edit",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...keepBoughtInPlaceOn,
        {
          click:
            'role=region[name="Еда"] >> role=textbox[name="Товар «Яблоки»"]',
        },
        { waitFor: 'role=button[name="Категория: Еда"]' },
        { wait: 400 },
      ],
    },
    // A Private list: no «Без уведомлений» (#111).
    {
      name: "list-settings-private",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      steps: listSettings("Ремонт"),
    },
    // «Удалить» in the List menu (#286): a Shared List's question says it goes for both Members.
    {
      name: "list-delete-confirm",
      path: "/",
      fullPage: false,
      steps: [...listDeleteQuestion("Аптека"), { wait: 400 }],
    },
    {
      name: "list-delete-confirm-private",
      path: "/lists",
      localStorage: { "family-app.lists-kind": "TODO" },
      fullPage: false,
      steps: [...listDeleteQuestion("Ремонт"), { wait: 400 }],
    },
    // Deleted: back on Home, «Список „Аптека“ удалён» with «Отменить» for 7 seconds (#287).
    {
      name: "list-deleted",
      path: "/",
      isolate: true,
      fullPage: false,
      steps: [
        ...deleteList("Аптека"),
        { waitFor: 'role=heading[name="Семья"]' },
        { wait: 400 },
      ],
    },
    // The same on «Списки», which it was opened from.
    {
      name: "lists-deleted",
      path: "/lists",
      isolate: true,
      fullPage: false,
      steps: [
        ...deleteList("Гипермаркет"),
        { waitFor: 'role=heading[level=1][name="Списки"]' },
        { wait: 400 },
      ],
    },
    // A second List deleted meanwhile finishes the first delete, which the server rejects: the
    // reason and the second one's «Отменить», one above the other.
    {
      name: "list-deleted-rejected",
      path: "/",
      isolate: true,
      fullPage: false,
      initScript: rejectPushes("list.owner_only"),
      steps: [
        ...deleteList("Аптека"),
        { waitFor: 'role=heading[name="Семья"]' },
        ...deleteList("Супермаркет"),
        { waitFor: "role=alert >> text=/Не удалось сохранить/" },
        { waitFor: "role=alert >> text=Список „Супермаркет“ удалён" },
        { wait: 400 },
      ],
    },
    {
      // Deleted in another tab while «Настройки списка» is open here.
      name: "list-settings-gone",
      path: "/",
      isolate: true,
      steps: [
        ...listSettings("Аптека"),
        async (page) => {
          const other = await page.context().newPage();
          await other.goto(page.url().replace(/\/settings$/, ""));
          await other.locator(LIST_MENU.click).click();
          await other.locator('role=menuitem[name="Удалить"]').click();
          await other
            .locator('role=dialog >> role=button[name="Удалить"]')
            .click();
          await other.locator('role=heading[name="Списки"]').waitFor();
          // Closing the tab while «Отменить» is offered would keep the List: ⓧ deletes it now.
          const sent = other.waitForResponse((r) =>
            r.url().includes("/api/sync/push"),
          );
          await other
            .locator('role=alert >> role=button[name="Закрыть"]')
            .click();
          await sent;
          await other.close();
        },
        { waitFor: "role=alert" },
      ],
    },

    // «Категории», from a Shopping list's «Настройки списка»
    // «Еда», «Бытовая химия», then «Без категории» (grey), and «Новая категория».
    { name: "categories", path: "/", steps: categories("Гипермаркет") },
    // A Shopping list without Categories: only «Без категории».
    { name: "categories-empty", path: "/", steps: categories("Аптека") },
    // Edit mode: ⊖ and drag handles; «Без категории» has a handle but no ⊖.
    {
      name: "categories-edit",
      path: "/",
      steps: [...categories("Гипермаркет"), editIn("Категории")],
    },
    {
      name: "categories-row-actions",
      path: "/",
      fullPage: false,
      steps: [...categories("Гипермаркет"), rowActions("Категории")],
    },
    {
      // «Еда» has three Items (two open, one Done): they stay in the list without a Category.
      name: "categories-delete-confirm",
      path: "/",
      fullPage: false,
      steps: [
        ...categories("Гипермаркет"),
        editIn("Категории"),
        { click: 'role=button[name="Удалить «Еда»"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // «Бытовая химия» is empty: the sheet has no message.
      name: "categories-delete-confirm-empty",
      path: "/",
      fullPage: false,
      steps: [
        ...categories("Гипермаркет"),
        editIn("Категории"),
        { click: 'role=button[name="Удалить «Бытовая химия»"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // A name can't be empty: the footer says so and the saved name comes back on blur.
      name: "categories-name-required",
      path: "/",
      steps: [
        ...categories("Гипермаркет"),
        { fill: 'role=textbox[name="Категория „Еда“"]', value: "" },
        { press: "Enter" },
        { wait: 300 },
      ],
    },
    {
      // After deleting «Еда»: its Items are in the Unnamed category on the List screen.
      name: "categories-deleted-list",
      path: "/",
      isolate: true,
      steps: [
        ...categories("Гипермаркет"),
        editIn("Категории"),
        { click: 'role=button[name="Удалить «Еда»"]' },
        { click: 'role=dialog >> role=button[name="Удалить"]' },
        { waitFor: 'role=button[name="Удалить «Бытовая химия»"]' },
        { click: 'role=link[name="Настройки списка"]' },
        { click: 'role=link[name="Гипермаркет"]' },
        { waitFor: 'role=textbox[name="Товар «Батарейки»"]' },
        { wait: 300 },
      ],
    },
    {
      name: "list-not-found",
      path: "/lists/00000000-0000-4000-8000-000000000000",
      steps: [{ waitFor: "role=alert" }],
    },

    // Settings (spec #222): «Настройки» is a table of contents; each section is a screen of its own.
    // The profile card, «Уведомления» with its value, «Ассистенты», «Тема», «Общее для семьи»
    // («Взрослые и дети», «Лекарства»), then «Что нового» (#220).
    {
      name: "settings",
      path: "/settings",
      steps: [
        { waitFor: "role=link[name=/^Уведомления/]" },
        { waitFor: 'role=link[name="Оформление"]' },
      ],
    },
    {
      name: "settings-appearance",
      path: "/settings/appearance",
      steps: [{ waitFor: 'role=combobox[name="Тема"]' }],
    },
    // «Главный экран» (#234, #237): a switch and a drag handle per Home block and per Module, «Ссылки»
    // (#262) and «Рецепты» (#252) «Пробуем» and off; then two Modules off and «Идеи» first; then «Закреплённые» first and
    // «Разделы» off, its footer saying so; then every Module off, said under «Блоки»; then
    // «Закреплённые» off, which locks «Списки» and «Разделы» on.
    {
      name: "settings-modules",
      path: "/settings/modules",
      steps: [
        { waitFor: 'role=switch[name="Поездки"]' },
        { waitFor: 'role=switch[name="Ссылки"][checked=false]' },
        { waitFor: 'role=switch[name="Рецепты"][checked=false]' },
      ],
    },
    {
      name: "settings-modules-chosen",
      path: "/settings/modules",
      isolate: true,
      steps: [...["Медкарта", "Поездки"].map(hideModule), moveIdeasFirst],
    },
    {
      name: "settings-blocks-chosen",
      path: "/settings/modules",
      isolate: true,
      steps: [
        movePinnedFirst,
        hideBlock("Разделы"),
        { waitFor: "text=Блок «Разделы» выключен" },
      ],
    },
    {
      name: "settings-modules-all-off",
      path: "/settings/modules",
      isolate: true,
      steps: [
        ...MODULES.map(hideModule),
        { waitFor: "text=Все разделы ниже выключены" },
      ],
    },
    {
      name: "settings-pinned-off",
      path: "/settings/modules",
      isolate: true,
      steps: [
        hideBlock("Закреплённые"),
        { waitFor: "text=«Списки» не выключить" },
      ],
    },
    // «Новый список» from the icon in the header of «Закреплённые»: «Закрепить на главной» on.
    {
      name: "home-new-list",
      path: "/",
      fullPage: false,
      steps: [
        { click: 'role=button[name="Новый список"]' },
        { waitFor: 'role=switch[name="Закрепить на главной"][checked=true]' },
        { wait: 300 },
      ],
    },
    // «Ассистенты» with Claude connected: its name as the row's value.
    {
      name: "settings-assistants-value",
      path: "/settings",
      isolate: true,
      steps: [
        connectAssistants({ client: "claudeai", called: 25 }),
        { waitFor: "role=link[name=/^Подключения.*Claude/]" },
      ],
    },
    // «Профиль»: «Имя» and «Пол», «Изменить пароль ›», then «Выйти» with «Вы вошли как …».
    {
      name: "settings-profile",
      path: "/settings/profile",
      steps: [{ waitFor: 'role=button[name="Выйти"]' }],
    },
    // «Что нового» (#220), the Announcement list: the catalog by the day each arrived, newest day
    // first, with the year for an earlier year; then none yet, and without the server.
    {
      name: "whats-new",
      path: "/whats-new",
      isolate: true,
      steps: [
        announcementsArrived(
          { id: "child-avatars", daysAgo: 400 },
          { id: "home-lists-by-kind", daysAgo: 400 },
          { id: "medical-cards", daysAgo: 380 },
          { id: "keep-bought-in-place", daysAgo: 40 },
          { id: "goals", daysAgo: 40 },
          { id: "assistants", daysAgo: 12 },
          { id: "ideas", daysAgo: 0 },
          { id: "home-tabs-list-icons", daysAgo: 0 },
          { id: "choose-modules", daysAgo: 0 },
          { id: "lessons", daysAgo: 0 },
        ),
        { waitFor: "role=link[name=/Медкарта/]" },
      ],
    },
    {
      name: "whats-new-empty",
      path: "/whats-new",
      initScript: answerFetch("/api/announcements", []),
      steps: [{ waitFor: "text=Пока ничего нового" }],
    },
    {
      name: "whats-new-offline",
      path: "/whats-new",
      initScript: failFetch("/api/announcements"),
      steps: [{ waitFor: "text=Нужен интернет, чтобы показать, что нового" }],
    },
    // «Ассистенты» (#172, its own screen since #222): no Assistant yet, only «Подключить» with the
    // address to copy; then one, two (each with its last call), the disconnect question, the
    // address copied, and the screen without the server.
    {
      name: "settings-assistants",
      path: "/settings/assistants",
      steps: [{ waitFor: "text=Адрес" }],
    },
    {
      name: "settings-assistants-one",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        connectAssistants({ client: "claudeai", called: 25 }),
        { waitFor: `${section("Ассистенты")} >> role=button[name=/Claude/]` },
      ],
    },
    {
      name: "settings-assistants-two",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        connectAssistants(
          { client: "claudeai", called: 25 },
          { client: "Claude Code (family)", called: 3 * 60 },
          { client: "ChatGPT", called: 26 * 60 },
        ),
        { waitFor: `${section("Ассистенты")} >> role=button[name=/ChatGPT/]` },
      ],
    },
    // «Медкарты: чтение» (#178) under an Assistant that may read Medical cards.
    {
      name: "settings-assistants-medical",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        connectAssistants(
          { client: "claudeai", called: 25, medical: true },
          { client: "ChatGPT", called: 26 * 60 },
        ),
        { waitFor: `${section("Ассистенты")} >> role=button[name=/ChatGPT/]` },
      ],
    },
    // «Медкарты: чтение и запись» (#179) under an Assistant that may also write Medical cards.
    {
      name: "settings-assistants-medical-write",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        connectAssistants({ client: "claudeai", called: 25, medical: "write" }),
        {
          waitFor: `${section("Ассистенты")} >> text=Медкарты: чтение и запись`,
        },
      ],
    },
    // «Действия ассистентов» (#174): its row in «Ассистенты» once the log has a row; the log,
    // newest first, each row «когда · кто · что»; the empty log, and the log without the server.
    {
      name: "settings-assistants-actions-row",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        connectAssistants({ client: "claudeai", called: 25 }),
        logAssistantActions(ACTION_ADDED),
        {
          waitFor: `${section("Ассистенты")} >> role=link[name="Действия ассистентов"]`,
        },
      ],
    },
    {
      name: "assistant-actions",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          ACTION_ADDED,
          {
            assistant: "CHATGPT",
            ago: 3 * 60,
            summary: "Отметил «Оплатить интернет» в «Дела по дому»",
            list: "Дела по дому",
          },
          {
            assistant: "CLAUDE",
            ago: 26 * 60,
            summary: "Создал список «Гараж»",
            list: "Гараж",
          },
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "role=link[name=/Супермаркет/]" },
      ],
    },
    // An Assistant import (#179) is one row, its summary counting the records so far.
    {
      name: "assistant-actions-import",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 5,
            summary: "Импорт: 1 наблюдение, 23 заметки",
            child: "Маша",
          },
          ACTION_ADDED,
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "text=Импорт: 1 наблюдение, 23 заметки" },
      ],
    },
    // An import with Documents (#180) counts them; its undo is one row of its own.
    {
      name: "assistant-actions-undo",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 2,
            summary: "Отмена импорта: удалено 45, оставлено 2",
            child: "Маша",
          },
          {
            assistant: "CLAUDE",
            ago: 40,
            summary: "Импорт: 1 наблюдение, 23 заметки, 23 документа",
            child: "Маша",
          },
          ACTION_ADDED,
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "text=Отмена импорта: удалено 45, оставлено 2" },
      ],
    },
    // Links (#265): several added, one by its address alone, one moved, a Folder created; a row
    // opens the Folder.
    {
      name: "assistant-actions-links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 3,
            summary: "Добавил 12 ссылок в «Кино», 2 пропустил",
            path: "/links/folders/f01de000-0000-4000-8000-000000000001",
          },
          {
            assistant: "CLAUDE",
            ago: 8,
            summary:
              "Добавил ссылку «https://kino.example.com/films/2026/zelyonaya-milya?from=share&utm_source=app» в «Кино»",
            path: "/links/folders/f01de000-0000-4000-8000-000000000001",
          },
          {
            assistant: "CHATGPT",
            ago: 60,
            summary: "Перенёс ссылку «Афиша на январь» в «Кино»",
            path: "/links/11c00000-0000-4000-8000-000000000003",
          },
          {
            assistant: "CLAUDE",
            ago: 26 * 60,
            summary: "Создал папку «Рецепты»",
            path: "/links/folders/f01de000-0000-4000-8000-000000000002",
          },
        ),
        (page) =>
          page.goto(new URL("/settings/assistants/actions", page.url()).href),
        { click: "role=link[name=/12 ссылок/]" },
        { waitFor: 'role=heading[level=1][name="Кино"]' },
        (page) => page.goBack(),
        { waitFor: "role=link[name=/12 ссылок/]" },
      ],
    },
    // Recipes (#254): one added, one changed, a cover; then an import of them, and its undo.
    {
      name: "assistant-actions-recipe",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 2,
            summary: "Загрузил фото рецепта «Борщ»",
            path: `/recipes/${recipeId(0)}`,
          },
          {
            assistant: "CLAUDE",
            ago: 4,
            summary:
              "Перенёс рецепт «Паста с креветками в сливочно-чесночном соусе» в «Избранные»",
            path: `/recipes/${recipeId(5)}`,
          },
          {
            assistant: "CHATGPT",
            ago: 9,
            summary: "Добавил рецепт «Борщ»",
            path: `/recipes/${recipeId(0)}`,
          },
          ACTION_ADDED,
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "text=Добавил рецепт «Борщ»" },
      ],
    },
    {
      name: "assistant-actions-recipe-import",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 5,
            summary: "Импорт: 42 рецепта",
            path: "/recipes",
          },
          ACTION_ADDED,
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "text=Импорт: 42 рецепта" },
      ],
    },
    {
      name: "assistant-actions-recipe-undo",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        logAssistantActions(
          {
            assistant: "CLAUDE",
            ago: 2,
            summary: "Отмена импорта: удалено 40, оставлено 2",
            path: "/recipes",
          },
          {
            assistant: "CLAUDE",
            ago: 40,
            summary: "Импорт: 42 рецепта",
            path: "/recipes",
          },
          ACTION_ADDED,
        ),
        { click: 'role=link[name="Действия ассистентов"]' },
        { waitFor: 'role=heading[level=1][name="Действия ассистентов"]' },
        { waitFor: "text=Отмена импорта: удалено 40, оставлено 2" },
      ],
    },
    {
      name: "assistant-actions-empty",
      path: "/settings/assistants/actions",
      steps: [{ waitFor: "text=Ассистенты пока ничего не меняли." }],
    },
    {
      name: "assistant-actions-offline",
      path: "/settings/assistants/actions",
      initScript: failFetch("/api/assistants/actions"),
      steps: [{ waitFor: 'role=button[name="Повторить"]' }],
    },
    {
      name: "settings-assistants-disconnect",
      path: "/settings/assistants",
      isolate: true,
      fullPage: false,
      steps: [
        connectAssistants(
          { client: "claudeai", called: 25 },
          { client: "ChatGPT", called: null },
        ),
        { click: `${section("Ассистенты")} >> role=button[name=/Claude/]` },
        { waitFor: 'role=dialog[name="Отключить Claude?"]' },
        { wait: 400 },
      ],
    },
    {
      name: "settings-assistants-copied",
      path: "/settings/assistants",
      steps: [
        { click: 'role=button[name="Скопировать"]' },
        { waitFor: "text=Адрес скопирован" },
      ],
    },
    {
      name: "settings-assistants-offline",
      path: "/settings/assistants",
      initScript: failFetch("/api/assistants"),
      steps: [{ waitFor: "text=Повторить" }],
    },
    // «Команда «В Семью»» (#266): its row in «Настройки» while «Ссылки» is on; the screen with no
    // key and with two, naming a new one, the new key shown once, the revoke question, and the
    // screen without the server.
    {
      name: "settings-shortcut-row",
      path: "/settings/modules",
      isolate: true,
      steps: [
        { click: `role=list[name="Разделы"] >> text="Ссылки"` },
        { waitFor: 'role=switch[name="Ссылки"][checked=true]' },
        { click: 'role=banner >> role=link[name="Настройки"]' },
        { click: "role=link[name=/^Подключения/]" },
        { waitFor: 'role=button[name="Новый ключ"]' },
      ],
    },
    {
      name: "settings-shortcut-none",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        ...withLinksOn,
        { waitFor: `${SHORTCUT_KEYS} >> role=button[name="Новый ключ"]` },
      ],
    },
    {
      name: "settings-shortcut",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        ...withLinksOn,
        shortcutKeys,
        { waitFor: `${SHORTCUT_KEYS} >> role=button[name=/^Старый iPhone/]` },
      ],
    },
    {
      name: "settings-shortcut-naming",
      path: "/settings/assistants",
      isolate: true,
      fullPage: false,
      steps: [
        ...withLinksOn,
        { click: `${SHORTCUT_KEYS} >> role=button[name="Новый ключ"]` },
        {
          fill: 'role=dialog >> role=textbox[name="Устройство"]',
          value: "iPhone Ани",
        },
        { wait: 400 },
      ],
    },
    {
      name: "settings-shortcut-created",
      path: "/settings/assistants",
      isolate: true,
      steps: [
        ...withLinksOn,
        shortcutKeys,
        { click: `${SHORTCUT_KEYS} >> role=button[name="Новый ключ"]` },
        {
          fill: 'role=dialog >> role=textbox[name="Устройство"]',
          value: "Новый iPhone",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: 'role=button[name="Скопировать"]' },
      ],
    },
    {
      name: "settings-shortcut-revoke",
      path: "/settings/assistants",
      isolate: true,
      fullPage: false,
      steps: [
        ...withLinksOn,
        shortcutKeys,
        { click: `${SHORTCUT_KEYS} >> role=button[name=/^Старый iPhone/]` },
        { waitFor: "role=dialog[name=/Отозвать ключ/]" },
        { wait: 400 },
      ],
    },
    {
      name: "settings-shortcut-offline",
      path: "/settings/assistants",
      isolate: true,
      initScript: failFetch("/api/shortcut-keys"),
      steps: [...withLinksOn, { waitFor: "text=Повторить" }],
    },
    // «Уведомления» (#222): the Notifications switch and this device, then «Новые идеи» (#225),
    // unavailable while Notifications are off, with «Работает, когда включены уведомления.».
    {
      name: "settings-notifications",
      path: "/settings/notifications",
      steps: [
        {
          waitFor: `${section("Новые идеи")} >> text=Работает, когда включены уведомления.`,
        },
      ],
    },
    {
      // With Notifications on, «Новые идеи» turned on.
      name: "settings-ideas-on",
      path: "/settings/notifications",
      isolate: true,
      initScript: pushDevice({
        permission: "granted",
        subscribed: true,
        switchOn: true,
      }),
      steps: [
        { click: `${section("Новые идеи")} >> label` },
        { waitFor: 'role=switch[name="Новые идеи"][checked=true]' },
      ],
    },
    {
      // Offline the switch stays off and says why.
      name: "settings-ideas-offline",
      path: "/settings/notifications",
      offline: "afterLoad",
      initScript: pushDevice({
        permission: "granted",
        subscribed: true,
        switchOn: true,
      }),
      steps: [
        { click: `${section("Новые идеи")} >> label` },
        {
          waitFor: `${section("Новые идеи")} >> text=Нужен интернет, чтобы включить`,
        },
        { wait: 400 },
      ],
    },
    // «Взрослые и дети» (#222, #226, #227): «Дети», the row «Поля профиля ›» with its footer,
    // «Взрослые» with the seed's active Invite as a row «Ссылка · до …»; «+» «Добавить» in the nav bar.
    {
      name: "settings-family",
      path: "/settings/family",
      steps: [{ waitFor: INVITE_ROW }, { waitFor: FIELDS_ROW }],
    },
    {
      // The «+» menu open: «Добавить ребёнка», «Пригласить взрослого».
      name: "settings-family-menu",
      path: "/settings/family",
      fullPage: false,
      steps: [
        { waitFor: INVITE_ROW },
        { click: ADD_MENU },
        { waitFor: 'role=menuitem[name="Пригласить взрослого"]' },
        { wait: 300 },
      ],
    },
    {
      // A fresh installation: one Member, no Children, no Invites: «Детей пока нет».
      name: "settings-family-fresh",
      path: "/setup",
      auth: "fresh",
      isolate: true,
      steps: [
        ...registerFirstMember,
        { click: 'role=link[name="Настройки"]' },
        { click: 'role=link[name="Взрослые и дети"]' },
        { waitFor: "text=Детей пока нет" },
        { waitFor: `${section("Взрослые")} >> text=Анна` },
      ],
    },
    {
      // A tap on an Invite's row asks before revoking it.
      name: "settings-invite-revoke",
      path: "/settings/family",
      fullPage: false,
      steps: [
        { click: INVITE_ROW },
        { waitFor: "role=dialog >> text=Отозвать приглашение?" },
        { wait: 400 },
      ],
    },
    {
      name: "settings-children-edit",
      path: "/settings/family",
      fullPage: false,
      steps: [editIn("Дети"), toSection("Дети", 120)],
    },
    // «Поля профиля» (#227), its own screen under «Взрослые и дети»: an untitled group, «Изменить»
    // in the nav bar while there are Child fields, «Добавить поле».
    {
      name: "settings-fields",
      path: "/settings/family",
      steps: [
        ...toFields,
        {
          waitFor: `${section("Поля профиля")} >> role=button[name="Добавить поле"]`,
        },
        // The value type of «Последний визит к врачу»: the seed's fields are in.
        { waitFor: `${section("Поля профиля")} >> text=Дата` },
      ],
    },
    {
      name: "settings-fields-edit",
      path: "/settings/family",
      steps: [
        ...toFields,
        { click: 'role=banner >> role=button[name="Изменить"]' },
        { waitFor: 'role=banner >> role=button[name="Готово"]' },
      ],
    },
    {
      // No Child fields: «Полей пока нет», no «Изменить» in the nav bar.
      name: "settings-fields-empty",
      path: "/settings/family",
      initScript: noChildFields,
      steps: [...toFields, { waitFor: "text=Полей пока нет" }],
    },
    // «Лекарства» (#222): an untitled group, «Изменить» in the nav bar while there are Medicines.
    {
      name: "settings-medicines",
      path: "/settings/medicines",
      steps: [
        {
          waitFor: `${section("Лекарства")} >> role=button[name="Добавить лекарство"]`,
        },
      ],
    },
    {
      name: "settings-medicines-edit",
      path: "/settings/medicines",
      steps: [
        { click: 'role=banner >> role=button[name="Изменить"]' },
        { waitFor: 'role=banner >> role=button[name="Готово"]' },
      ],
    },
    {
      // «Новое лекарство»: the placeholder shows what to type.
      name: "settings-medicines-new",
      path: "/settings/medicines",
      fullPage: false,
      steps: [
        {
          click: `${section("Лекарства")} >> role=button[name="Добавить лекарство"]`,
        },
        { waitFor: 'role=dialog >> role=textbox[name="Название"]' },
        { wait: 400 },
      ],
    },
    {
      // A name the list has, in another letter case.
      name: "settings-medicines-duplicate",
      path: "/settings/medicines",
      fullPage: false,
      steps: [
        {
          click: `${section("Лекарства")} >> role=button[name="Добавить лекарство"]`,
        },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "ибупрофен 20 мг/мл",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Такое лекарство уже есть" },
        { wait: 400 },
      ],
    },
    {
      // Both Medicines deleted: «Лекарств пока нет», no «Изменить» in the nav bar.
      name: "settings-medicines-empty",
      path: "/settings/medicines",
      isolate: true,
      steps: [
        { click: 'role=banner >> role=button[name="Изменить"]' },
        { click: 'role=button[name="Удалить «Ибупрофен 20 мг/мл»"]' },
        { click: 'role=dialog >> role=button[name="Удалить"]' },
        { click: 'role=button[name="Удалить «Парацетамол 120 мг/5 мл»"]' },
        { click: 'role=dialog >> role=button[name="Удалить"]' },
        { waitFor: "text=Лекарств пока нет" },
      ],
    },
    // Touch variants show the swipe, mouse variants the context menu.
    {
      name: "settings-row-actions",
      path: "/settings/family",
      fullPage: false,
      // An active Invite's row: «Отозвать».
      steps: [rowActions("Взрослые", "Ссылка · до")],
    },
    {
      name: "settings-save-failed",
      path: "/settings/profile",
      offline: "afterLoad",
      fullPage: false,
      steps: [
        {
          fill: `${section("Профиль")} >> role=textbox[name="Имя"]`,
          value: "Анна Петровна",
        },
        { press: "Enter" },
        { waitFor: 'role=button[name="Повторить"]' },
        { wait: 300 },
      ],
    },
    {
      name: "settings-link-copied",
      path: "/settings/family",
      fullPage: false,
      isolate: true,
      steps: [
        ...addMenu("Пригласить взрослого"),
        { waitFor: "text=Ссылка скопирована" },
        showInvites,
      ],
    },
    {
      name: "settings-copy-failed",
      path: "/settings/family",
      fullPage: false,
      isolate: true,
      initScript: failClipboard,
      steps: [
        ...addMenu("Пригласить взрослого"),
        { waitFor: 'role=button[name="Скопировать"]' },
        { click: 'role=button[name="Скопировать"]' },
        { waitFor: "role=alert" },
        showInvites,
      ],
    },
    {
      // The link couldn't be copied: a row «Новая ссылка» with «Скопировать» after the Invites.
      name: "settings-new-link",
      path: "/settings/family",
      fullPage: false,
      isolate: true,
      initScript: failClipboard,
      steps: [
        ...addMenu("Пригласить взрослого"),
        { waitFor: `${section("Взрослые")} >> text=Новая ссылка` },
        showInvites,
      ],
    },
    // «Уведомления» by this device's state (pushDevice fakes the Push API; switchOn the session).
    {
      name: "settings-notifications-unavailable",
      path: "/settings/notifications",
      initScript: pushDevice({ permission: "none" }),
      steps: [{ waitFor: "text=/добавьте приложение на экран/" }],
    },
    {
      name: "settings-notifications-denied",
      path: "/settings/notifications",
      initScript: pushDevice({ permission: "denied", switchOn: true }),
      steps: [{ waitFor: "text=/Уведомления запрещены/" }],
    },
    {
      name: "settings-notifications-not-subscribed",
      path: "/settings/notifications",
      initScript: pushDevice({ permission: "default", switchOn: true }),
      steps: [{ waitFor: 'role=button[name="Включить на этом устройстве"]' }],
    },
    {
      name: "settings-notifications-on",
      path: "/settings/notifications",
      initScript: pushDevice({
        permission: "granted",
        subscribed: true,
        switchOn: true,
      }),
      steps: [
        { waitFor: 'role=switch[name="Уведомления"][checked]' },
        { wait: 300 },
      ],
    },
    {
      // Turned on offline: the save fails, the switch goes back, the footer offers «Повторить».
      name: "settings-notifications-save-failed",
      path: "/settings/notifications",
      offline: "afterLoad",
      initScript: pushDevice({ permission: "none" }),
      steps: [
        { click: `${section("Уведомления")} >> label` },
        {
          waitFor: `${section("Уведомления")} >> role=button[name="Повторить"]`,
        },
        { wait: 300 },
      ],
    },
    {
      // «Включить на этом устройстве» when this device can't subscribe: the footer says why.
      name: "settings-notifications-device-failed",
      path: "/settings/notifications",
      initScript: pushDevice({ permission: "granted", switchOn: true }),
      steps: [
        {
          click: `${section("Уведомления")} >> role=button[name="Включить на этом устройстве"]`,
        },
        { waitFor: `${section("Уведомления")} >> role=alert` },
        { wait: 300 },
      ],
    },
    {
      name: "settings-logout",
      path: "/settings/profile",
      fullPage: false,
      steps: [
        { click: 'role=button[name="Выйти"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    {
      // Logout with an unsent change (a Child renamed offline): the warning that it will be lost.
      name: "settings-logout-unsent",
      path: "/settings/family",
      offline: "afterLoad",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Маша/]" },
        { waitFor: 'role=radiogroup[name="Аватар"]' },
        { fill: 'role=textbox[name="Имя"]', value: "Мария" },
        { press: "Enter" },
        { wait: 300 },
        async (page) => page.goBack(),
        { click: 'role=banner >> role=link[name="Настройки"]' },
        { click: "role=link[name=/Имя, пароль, выход/]" },
        { click: 'role=button[name="Выйти"]' },
        { click: 'role=dialog >> role=button[name="Выйти"]' },
        { waitFor: 'role=dialog[name^="Нет соединения"]' },
        { wait: 400 },
      ],
    },

    // Password
    { name: "password-empty", path: "/settings/password" },
    {
      name: "password-error",
      path: "/settings/password",
      steps: [
        { fill: 'input[name="currentPassword"]', value: "not-my-password" },
        { fill: 'input[name="newPassword"]', value: "brand-new-pass" },
        { click: 'role=button[name="Готово"]' },
        { waitFor: "role=alert" },
      ],
    },
    {
      // A saved change lands on «Профиль», its footer «Пароль изменён».
      name: "settings-password-changed",
      path: "/settings/password",
      fullPage: false,
      isolate: true,
      steps: [
        { fill: 'input[name="currentPassword"]', value: "password123" },
        { fill: 'input[name="newPassword"]', value: "password456" },
        { click: 'role=button[name="Готово"]' },
        { waitFor: "text=Пароль изменён" },
      ],
    },

    // The Child page, opened from a tile of «Дети» on Home
    {
      // Маша has a value for every Child field (text and date) and two Child lists under «Списки».
      name: "child-page",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        {
          waitFor: `${section("Профиль")} >> role=textbox[name="Размер обуви"]`,
        },
        { waitFor: 'role=region[name="Списки"] >> role=link[name=/Школа/]' },
      ],
    },
    {
      // «Занятия» on the Child page (#341): Маша's Courses, a long name and a debt; without Courses
      // only «Добавить занятие» (child-page, child-page-no-birthday).
      name: "child-page-lessons",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...addCourse(LONG_COURSE, "Маша", "Понедельник", "Среда", "Пятница"),
        startedWeeksAgo("Плавание", 3, 2),
        startedWeeksAgo(LONG_COURSE, 1, 24),
        { waitFor: "role=main >> text=долг 1" },
        { click: 'role=banner >> role=link[name="Семья"]' },
        { click: childCard("Маша") },
        { waitFor: `${section("Занятия")} >> text=долг 1` },
      ],
    },
    {
      // «Добавить занятие» on the Child page: «Новое занятие» with Петя chosen (#341).
      name: "child-page-new-course",
      group: "Lessons",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Петя") },
        { click: 'role=button[name="Добавить занятие"]' },
        { waitFor: 'role=dialog >> role=combobox[name="Напоминать"]' },
        { wait: 300 },
      ],
    },
    {
      // The List menu of a Child list's row (#288).
      name: "child-row-menu",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        rowMenu("Школа", section("Списки")),
        { waitFor: 'role=menuitem[name="Удалить"]' },
      ],
    },
    {
      // Петя has no birthday («Не указан»), no values (every Child field is empty) and no Child
      // lists («Списков пока нет»).
      name: "child-page-no-birthday",
      path: "/",
      steps: [
        { click: childCard("Петя") },
        { waitFor: "text=Не указан" },
        {
          waitFor: `${section("Профиль")} >> role=textbox[name="Размер обуви"]`,
        },
        { waitFor: "text=Списков пока нет" },
      ],
    },
    {
      // «Новый список» opened on a Child page: Вид is TODO / Желания only, no Visibility.
      name: "child-new-list-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=button[name="Добавить список"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Кружки",
        },
        { click: "role=dialog >> text=TODO" },
        { wait: 400 },
      ],
    },
    {
      // A Child list is the usual List screen; its back button is the Child page («Маша»).
      name: "child-list",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=region[name="Списки"] >> role=link[name=/Школа/]' },
        { waitFor: 'role=textbox[name="Новая задача"]' },
      ],
    },
    {
      // A Child list's settings: no Visibility.
      name: "child-list-settings",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=region[name="Списки"] >> role=link[name=/Школа/]' },
        LIST_MENU,
        { click: 'role=menuitem[name="Настройки"]' },
        { waitFor: 'role=textbox[name="Название"]' },
      ],
    },
    {
      // No Child fields defined: the hint to add them in Settings.
      name: "child-page-no-fields",
      path: "/",
      initScript: noChildFields,
      steps: [
        { click: childCard("Маша") },
        { waitFor: "text=Полей профиля нет" },
      ],
    },
    {
      // A text value over 1000 characters is refused: the footer says so about its row.
      name: "child-page-value-too-long",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        {
          fill: `${section("Профиль")} >> role=textbox[name="Размер обуви"]`,
          value: "31 ".repeat(334),
        },
        { press: "Enter" },
        { waitFor: `${section("Профиль")} >> role=alert` },
      ],
    },
    {
      name: "child-page-not-found",
      path: "/children/00000000-0000-4000-8000-000000000000",
      steps: [{ waitFor: "role=alert" }],
    },

    // Medical cards (spec #128)
    {
      // Анна's own card from the «Медкарта» row on Home: no Illnesses yet.
      name: "medical-card-empty",
      path: "/",
      steps: [
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: "text=Болезней пока нет" },
      ],
    },
    {
      // Маша's card from her Child page: «Зрение» and «Зубы», «ОРВИ» (this year) and «Отит» (last
      // year), and the collapsed «Завершённые».
      name: "medical-card-child",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/Отит/]` },
      ],
    },
    {
      // Маша's card with «Диагнозы/наблюдения» («Зрение», «Зубы»), «Болезни» and «Завершённые»
      // opened: an Ended Illness and an Ended Condition, by latest event (ticket #132).
      name: "medical-card-ended",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Завершённые")} >> role=button[name="Показать"]` },
        { waitFor: `${section("Завершённые")} >> role=link[name=/Аденоиды/]` },
      ],
    },
    {
      // Маша's Documents from «Документы (3)» on her card, newest first (ticket #133).
      name: "medical-documents",
      path: "/",
      steps: [
        ...mashasDocuments,
        { waitFor: "role=link[name=/Выписка из поликлиники/]" },
      ],
    },
    {
      // Анна's own card has no Documents: the empty state, «+ Документ» still there.
      name: "medical-documents-empty",
      path: "/",
      steps: [
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=link[name="Документы (0)"]' },
        { waitFor: "text=Документов пока нет" },
      ],
    },
    {
      // «+ Документ»: the Document sheet, «Файл» not chosen yet, «Дата» today.
      name: "medical-document-sheet",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: 'role=button[name="+ Документ"]' },
        { waitFor: 'role=dialog[name="Документ"]' },
        { wait: 400 },
      ],
    },
    {
      // «Готово» without a file: «Выберите файл», nothing uploaded.
      name: "medical-document-sheet-required",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: 'role=button[name="+ Документ"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Выберите файл" },
        { wait: 400 },
      ],
    },
    {
      // A file chosen («Название» from its name), then «Готово» offline: the upload needs the
      // internet, the sheet stays.
      name: "medical-document-sheet-offline",
      path: "/",
      offline: "afterLoad",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: 'role=button[name="+ Документ"]' },
        async (page) => {
          await page
            .locator('role=dialog >> input[type="file"]')
            .setInputFiles({
              name: "Анализ мочи.pdf",
              mimeType: "application/pdf",
              buffer: Buffer.from("%PDF-1.4\n%%EOF"),
            });
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Нужен интернет, чтобы прикрепить файл" },
        { wait: 400 },
      ],
    },
    {
      // A photo Document open full screen, fitted.
      name: "medical-document-photo",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: "role=link[name=/Заключение ЛОРа/]" },
        { waitFor: 'img[title="Заключение ЛОРа"]' },
        { wait: 400 },
      ],
    },
    {
      // Swiping back from the photo (#322).
      name: "medical-document-photo-swipe-back",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: "role=link[name=/Заключение ЛОРа/]" },
        { waitFor: 'img[title="Заключение ЛОРа"]' },
        { wait: 400 },
        holdSwipeBack('img[title="Заключение ЛОРа"]', 120, "ready"),
      ],
    },
    {
      // A PDF Document: «Открыть PDF» opens it in a window of its own (every page on an iPhone).
      name: "medical-document-pdf",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: "role=link[name=/Общий анализ крови/]" },
        { waitFor: 'role=button[name="Открыть PDF"]' },
        { wait: 1000 },
      ],
    },
    {
      // A Document whose file the store has lost: «Файл недоступен».
      name: "medical-document-missing",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: "role=link[name=/Выписка из поликлиники/]" },
        { waitFor: "role=alert" },
      ],
    },
    {
      // «Изменить» on an open Document: the sheet with its file, fields and «Удалить документ».
      name: "medical-document-edit",
      path: "/",
      fullPage: false,
      steps: [
        ...mashasDocuments,
        { click: "role=link[name=/Заключение ЛОРа/]" },
        { click: 'role=button[name="Изменить"]' },
        { waitFor: 'role=dialog[name="Документ"] >> text=Удалить документ' },
        { wait: 400 },
      ],
    },
    {
      // «Изменить» on «Диагнозы/наблюдения»: the drag handles.
      name: "medical-conditions-editing",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        {
          click: `${section("Диагнозы/наблюдения")} >> role=button[name="Изменить"]`,
        },
        { waitFor: 'role=button[name="Переместить «Зубы»"]' },
      ],
    },
    {
      // «+ Добавить»: the new Condition's sheet, with its placeholder.
      name: "medical-condition-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=button[name="+ Добавить"]' },
        { waitFor: 'role=dialog[name="Диагноз/наблюдение"]' },
        { wait: 400 },
      ],
    },
    {
      // «Готово» with no name: refused, nothing saved.
      name: "medical-condition-sheet-required",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=button[name="+ Добавить"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Заполните это поле" },
        { wait: 400 },
      ],
    },
    {
      // A Condition's screen: no start date, only «Заметка» to add, its Note in the list with its
      // date, «Завершить»; no «Тип» (review follow-up C1, C2).
      name: "medical-condition",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        {
          click: `${section("Диагнозы/наблюдения")} >> role=link[name=/Зрение/]`,
        },
        { waitFor: 'role=button[name="Завершить"]' },
      ],
    },
    {
      // «+ Новая болезнь» at the end of «Болезни»: the new Illness's sheet, with its placeholder
      // (review follow-up C4).
      name: "medical-new-illness-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        {
          click: `${section("Болезни")} >> role=button[name="+ Новая болезнь"]`,
        },
        { waitFor: 'role=dialog[name="Новая болезнь"]' },
        { wait: 400 },
      ],
    },
    {
      // An Ended Illness: still editable, with «Возобновить».
      name: "medical-illness-ended",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Завершённые")} >> role=button[name="Показать"]` },
        { click: `${section("Завершённые")} >> role=link[name=/Ангина/]` },
        { waitFor: 'role=button[name="Возобновить"]' },
      ],
    },
    {
      name: "medical-card-not-found",
      path: "/children/00000000-0000-4000-8000-000000000000/medical",
      steps: [{ waitFor: "role=alert" }],
    },
    {
      // The Temperature sheet from Маша's card: «ОРВИ» had a Temperature yesterday, so it's
      // preselected in «Добавить к».
      name: "medical-temperature-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Записать температуру"]' },
        { waitFor: 'role=dialog >> role=combobox[name="Добавить к"]' },
        { wait: 400 },
      ],
    },
    {
      // «Другая…» shows the other Illnesses to pick from.
      name: "medical-temperature-sheet-other",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Записать температуру"]' },
        {
          select: 'role=dialog >> role=combobox[name="Добавить к"]',
          value: "Другая…",
        },
        { waitFor: 'role=dialog >> role=combobox[name="Болезнь"]' },
        { wait: 400 },
      ],
    },
    {
      // A Temperature logged on Анна's empty card starts «Болезнь <today>».
      name: "medical-card-new-illness",
      path: "/",
      isolate: true,
      steps: [
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=button[name="Записать температуру"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/Болезнь/]` },
      ],
    },
    {
      // «ОРВИ»: its name and Description, its first day, «Приём лекарства», «Температура»,
      // «Заметка», the events in one list, newest first (a day's untimed ones last), each with its
      // date (and time) under what happened, and «Удалить» (review follow-up C5).
      name: "medical-illness",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { waitFor: 'role=button[name="Температура"]' },
        { waitFor: "text=/Ибупрофен 20 мг\\/мл — 5 мл/" },
      ],
    },
    {
      // The dose sheet from Маша's card: the picker lists the Family's Medicines.
      name: "medical-dose-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Добавить приём лекарства"]' },
        { waitFor: 'role=dialog >> role=button[name="Ибупрофен 20 мг/мл"]' },
        { wait: 400 },
      ],
    },
    {
      // Ибупрофен picked: «Количество» is what Маша got last time.
      name: "medical-dose-sheet-prefilled",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Добавить приём лекарства"]' },
        { click: 'role=dialog >> role=button[name="Ибупрофен 20 мг/мл"]' },
        { waitFor: 'role=dialog >> role=textbox[name="Количество"]' },
        { wait: 400 },
      ],
    },
    {
      // A name not in the list: «+ Нурофен» adds it.
      name: "medical-dose-sheet-new-medicine",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { waitFor: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Добавить приём лекарства"]' },
        { fill: 'role=dialog >> role=textbox[name="Лекарство"]', value: "Нур" },
        { waitFor: 'role=dialog >> role=button[name="+ Нур"]' },
        { wait: 400 },
      ],
    },
    {
      // «Готово» with nothing filled in: «Лекарство» and «Количество» are required.
      name: "medical-dose-sheet-required",
      path: "/",
      fullPage: false,
      steps: [
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=button[name="Добавить приём лекарства"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Заполните это поле" },
        { wait: 400 },
      ],
    },
    {
      // «ОРВИ» from the Illness screen: the dose sheet without «Добавить к».
      name: "medical-illness-dose-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Приём лекарства"]' },
        { waitFor: 'role=dialog >> role=textbox[name="Количество"]' },
        { wait: 400 },
      ],
    },
    {
      // «Название» emptied on the Illness screen: refused, nothing saved.
      name: "medical-illness-name-required",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { fill: 'role=textbox[name="Название"]', value: "" },
        { press: "Enter" },
        { waitFor: "text=Заполните это поле" },
      ],
    },
    {
      // «Удалить» on «ОРВИ» asks, with the number of its events and Documents.
      name: "medical-illness-delete-confirm",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Удалить"]' },
        { waitFor: 'role=dialog[name="Удалить «ОРВИ»?"]' },
        { wait: 400 },
      ],
    },
    {
      // The Note sheet: «Название», «Дата» today, «Время» empty, «Описание».
      name: "medical-note-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Заметка"]' },
        { waitFor: 'role=dialog[name="Заметка"]' },
        { wait: 400 },
      ],
    },
    {
      // «Готово» on an empty Note: «Название» is required.
      name: "medical-note-sheet-required",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Заметка"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Заполните это поле" },
        { wait: 400 },
      ],
    },
    {
      // A dose tapped on «ОРВИ»: its sheet filled with its values, «Перенести в…» and «Удалить».
      name: "medical-event-sheet",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: "role=button[name=/Ибупрофен 20 мг.мл — 5 мл/]" },
        { waitFor: 'role=dialog >> role=button[name="Перенести в…"]' },
        { wait: 400 },
      ],
    },
    {
      // «Перенести в…» on a Note: Маша's other Illnesses and Conditions that aren't Ended, and
      // «Новая болезнь» (a dose or Temperature is offered Illnesses only).
      name: "medical-event-move",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: "role=button[name=/^Сходили к доктору/]" },
        { click: 'role=dialog >> role=button[name="Перенести в…"]' },
        {
          waitFor:
            'role=dialog[name="Перенести в…"] >> role=button[name="Новая болезнь"]',
        },
        { wait: 400 },
      ],
    },
    {
      // An Illness whose only event was deleted stays, empty («Нет событий»), until it is deleted
      // itself.
      name: "medical-illness-empty",
      path: "/",
      isolate: true,
      steps: [
        { click: 'role=link[name="Медкарта"]' },
        { click: 'role=button[name="Записать температуру"]' },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { click: `${section("Болезни")} >> role=link[name=/Болезнь/]` },
        { click: "role=button[name=/37,0\\s°C/]" },
        { click: 'role=dialog >> role=button[name="Удалить"]' },
        {
          click:
            'role=dialog[name="Удалить событие?"] >> role=button[name="Удалить"]',
        },
        { waitFor: 'role=button[name="Заметка"]' },
        { wait: 400 },
      ],
    },
    {
      // «Документы (1)» on «ОРВИ»: only its events' Documents, back to «ОРВИ» (ticket #134).
      name: "medical-illness-documents",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=link[name="Документы (1)"]' },
        { waitFor: "role=link[name=/Заключение ЛОРа/]" },
      ],
    },
    {
      // «Документы (0)» on «Отит»: none, and no «+ Документ» (they come from the events).
      name: "medical-illness-documents-empty",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/Отит/]` },
        { click: 'role=link[name="Документы (0)"]' },
        { waitFor: "text=Документов пока нет" },
      ],
    },
    {
      // The paperclip on «Сходили к доктору» opens its Document, back to «ОРВИ».
      name: "medical-illness-document",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=link[name="Открыть «Заключение ЛОРа»"]' },
        { waitFor: 'img[title="Заключение ЛОРа"]' },
        { wait: 400 },
      ],
    },
    {
      // A Note that carries a Document: «Документ» shows its title and opens it; its 📎 replaces it.
      name: "medical-event-sheet-document",
      path: "/",
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: "role=button[name=/^Сходили к доктору/]" },
        { waitFor: "role=dialog >> text=Заключение ЛОРа" },
        { wait: 400 },
      ],
    },
    {
      // A Temperature with a file, «Готово» offline: the Temperature is saved, the sheet stays and
      // says the file needs the internet.
      name: "medical-temperature-sheet-offline-file",
      path: "/",
      offline: "afterLoad",
      isolate: true,
      fullPage: false,
      steps: [
        { click: childCard("Маша") },
        { click: 'role=link[name="Медкарта"]' },
        { click: `${section("Болезни")} >> role=link[name=/ОРВИ/]` },
        { click: 'role=button[name="Температура"]' },
        async (page) => {
          await page
            .locator('role=dialog >> input[type="file"]')
            .setInputFiles({
              name: "Анализ мочи.pdf",
              mimeType: "application/pdf",
              buffer: Buffer.from("%PDF-1.4\n%%EOF"),
            });
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Нужен интернет, чтобы прикрепить файл" },
        { wait: 400 },
      ],
    },
    {
      name: "medical-illness-not-found",
      path: "/medical/illnesses/00000000-0000-4000-8000-000000000000",
      steps: [{ waitFor: "role=alert" }],
    },

    // Child screen and sheets
    {
      // From «Взрослые и дети»: back «Взрослые и дети».
      name: "child",
      path: "/settings/family",
      steps: [
        { click: "role=link[name=/Маша/]" },
        { waitFor: 'role=radiogroup[name="Аватар"]' },
        { waitFor: 'role=banner >> role=link[name="Взрослые и дети"]' },
      ],
    },
    {
      // «Изменить» on the Child page opens the same screen, which goes back there (#227).
      name: "child-from-child-page",
      path: "/",
      steps: [
        { click: childCard("Маша") },
        { click: 'role=banner >> role=link[name="Изменить"]' },
        { waitFor: 'role=radiogroup[name="Аватар"]' },
        { waitFor: 'role=banner >> role=link[name="Маша"]' },
      ],
    },
    {
      name: "child-delete-confirm",
      path: "/settings/family",
      fullPage: false,
      steps: [
        { click: "role=link[name=/Соня/]" },
        { click: 'role=button[name="Удалить ребёнка"]' },
        { waitFor: "role=dialog" },
        { wait: 400 },
      ],
    },
    // «Идеи» on Home, after «Цели и сферы» (#191).
    {
      name: "home-ideas",
      group: "Ideas",
      path: "/",
      steps: [{ waitFor: 'role=link[name="Идеи"]' }],
    },
    // «Занятия» (#332) with no Course yet: what will be here and «Новое занятие».
    {
      name: "lessons-empty",
      group: "Lessons",
      path: "/lessons",
      steps: [
        {
          waitFor:
            "text=Здесь будет видно, сколько оплаченных уроков осталось.",
        },
      ],
    },
    // The Courses by person: Маша's (a long name cut on its second line), Петя's, then «Мои»; with
    // the paid Lessons left, a debt in red (#333).
    {
      name: "lessons-list",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...addCourse(LONG_COURSE, "Маша", "Понедельник", "Среда", "Пятница"),
        ...addCourse("Шахматы", "Петя", "Суббота"),
        ...addCourse("Керамика", "Анна"),
        startedWeeksAgo("Плавание", 2, 3),
        startedWeeksAgo(LONG_COURSE, 1, 24),
        startedWeeksAgo("Шахматы", 3, 2),
        { waitFor: "role=main >> text=долг 1" },
      ],
    },
    // «Новое занятие» as it opens, and filled in, a sum with its currency.
    {
      name: "lessons-new",
      group: "Lessons",
      path: "/lessons",
      fullPage: false,
      steps: [
        { click: 'role=banner >> role=button[name="Новое занятие"]' },
        { waitFor: 'role=dialog >> role=combobox[name="Напоминать"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-new-filled",
      group: "Lessons",
      path: "/lessons",
      fullPage: false,
      steps: [
        ...fillCourse(LONG_COURSE, "Маша", "Понедельник", "Среда", "Пятница"),
        { fill: 'role=dialog >> role=textbox[name="Сумма"]', value: "12 500" },
        { select: 'role=dialog >> role=combobox[name="Валюта"]', value: "₽" },
        {
          click:
            'role=dialog >> role=group[name="Уже оплачено уроков"] >> role=button[name="Меньше уроков"]',
        },
        { wait: 300 },
      ],
    },
    // «Готово» with nothing filled in, and a sum that is none.
    {
      name: "lessons-new-errors",
      group: "Lessons",
      path: "/lessons",
      fullPage: false,
      steps: [
        { click: 'role=banner >> role=button[name="Новое занятие"]' },
        { fill: 'role=dialog >> role=textbox[name="Сумма"]', value: "0" },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Выберите, кто занимается" },
        { wait: 300 },
      ],
    },
    // A Course's screen: a Child's with a long name and a long history, one in debt with its whole
    // history open, the Member's own just created without a schedule, and one that isn't there.
    {
      name: "lessons-course",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse(LONG_COURSE, "Маша", "Понедельник", "Среда", "Пятница"),
        { click: `role=main >> role=link[name=/^${LONG_COURSE}/]` },
        { waitFor: "text=Маша · пн, ср, пт" },
        startedWeeksAgo(LONG_COURSE, 5, 16),
        { waitFor: 'role=button[name="Показать все"]' },
      ],
    },
    {
      name: "lessons-course-debt",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        { click: "role=main >> role=link[name=/^Плавание/]" },
        startedWeeksAgo("Плавание", 12, 10),
        { waitFor: "text=долг 2" },
        { click: 'role=button[name="Показать все"]' },
        { eval: "window.scrollTo(0, 0)" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-course-own",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Керамика", "Анна"),
        { click: "role=main >> role=link[name=/^Керамика/]" },
        { waitFor: "text=Без расписания" },
      ],
    },
    // «Изменить» (#336) of a Course that began weeks ago: other weekdays from a day, a day too early
    // with a blank name, and the question before deleting it.
    {
      name: "lessons-edit",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [...editCourse(LONG_COURSE), { wait: 300 }],
    },
    // The form opened again on a schedule saved for a later day: shown at once, with its day.
    {
      name: "lessons-edit-to-come",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...editCourse("Плавание"),
        async (page) => {
          await page.fill('input[name="appliesFrom"]', dayIn(14));
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Маша · пн, ср" },
        { click: 'role=banner >> role=button[name="Изменить"]' },
        { waitFor: "role=dialog >> text=Действует с" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-edit-errors",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...editCourse("Плавание"),
        { fill: 'role=dialog >> role=textbox[name="Название"]', value: "" },
        {
          fill: 'role=dialog >> input[name="appliesFrom"]',
          value: "2020-01-01",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        {
          waitFor:
            "role=dialog >> text=Дата — не раньше сегодняшней и не позже чем через год",
        },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-delete",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...editCourse("Плавание"),
        { click: 'role=dialog >> role=button[name="Удалить занятие"]' },
        { waitFor: "text=История уроков и оплат тоже удалится." },
        { wait: 300 },
      ],
    },
    // Payments (#334): in the history among past Lessons, with a sum and without, one through an
    // Assistant by the other Member, its second line longer than a phone; the sheet «Оплата» with a
    // sum, without one in debt, from the history, and with what can't be saved.
    {
      name: "lessons-payments",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...openNewPaidCourse("Плавание", "12 500"),
        ...recordPayment,
        ...recordPayment,
        async (page, { sql }) => {
          await sql(`
            UPDATE course_payment SET paid_day = paid_day - 9, sum = NULL, lessons = 1
            WHERE id = (SELECT id FROM course_payment ORDER BY version LIMIT 1);
            UPDATE course_payment SET via = 'Claude', currency = 'RUB', sum = 999999.99,
              recorded_by_id = (SELECT id FROM member WHERE display_name = 'Борис')
            WHERE sum IS NOT NULL;`);
        },
        startedWeeksAgo("Плавание", 3, 0),
        { waitFor: "text=Отметил Борис через Claude" },
      ],
    },
    {
      name: "lessons-payment-new",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [...openNewPaidCourse("Плавание", "12 500"), ...openPayment],
    },
    {
      name: "lessons-payment-no-sum",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        startedWeeksAgo("Плавание", 9, 0),
        { waitFor: "text=долг 9" },
        ...openPayment,
        { waitFor: "role=dialog >> text=Долг 9, станет долг 1" },
      ],
    },
    {
      name: "lessons-payment-edit",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", "120"),
        ...recordPayment,
        {
          click:
            'role=region[name="История"] >> role=button[name=/Отметила Анна/]',
        },
        { waitFor: 'role=dialog >> role=button[name="Удалить оплату"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-payment-errors",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", "120"),
        ...openPayment,
        { fill: 'role=dialog >> role=textbox[name="Сумма"]', value: "0" },
        {
          fill: 'role=dialog >> css=input[name="paidDay"]',
          value: "2020-01-01",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Дата — не позже сегодняшней" },
        { wait: 300 },
      ],
    },
    // Changed Lessons (#335): the next ones with one cancelled, one moved and one added, the past
    // ones cancelled with and without the paid one used up; the sheet of a Lesson in its three
    // states, of an added one, with a day that can't be saved, and «Добавить урок».
    {
      name: "lessons-changed",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        startedWeeksAgo("Плавание", 4, 8),
        { waitFor: 'role=region[name="История"]' },
        openLesson("История", 0),
        chooseOutcome("Отменить"),
        saveSheet,
        openLesson("История", 1),
        chooseOutcome("Отменить"),
        { click: "role=dialog >> text=Списать урок" },
        saveSheet,
        openLesson("Ближайшие уроки", 0),
        chooseOutcome("Отменить"),
        saveSheet,
        openLesson("Ближайшие уроки", 1),
        chooseOutcome("Перенести"),
        {
          fill: 'role=dialog >> css=input[name="day"]',
          value: dayFromToday(17),
        },
        saveSheet,
        { click: 'role=button[name="Добавить урок"]' },
        {
          fill: 'role=dialog >> css=input[name="day"]',
          value: dayFromToday(40),
        },
        saveSheet,
        { waitFor: "text=Перенесён" },
        { eval: "window.scrollTo(0, 0)" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-lesson",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        openLesson("Ближайшие уроки", 0),
        { waitFor: "role=dialog >> text=Состоится" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-lesson-move",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        openLesson("Ближайшие уроки", 0),
        chooseOutcome("Перенести"),
        {
          fill: 'role=dialog >> css=input[name="day"]',
          value: dayFromToday(9),
        },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-lesson-move-errors",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        openLesson("Ближайшие уроки", 0),
        chooseOutcome("Перенести"),
        { fill: 'role=dialog >> css=input[name="day"]', value: "2020-01-01" },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Дата — не раньше первого дня" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-lesson-cancel",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        openLesson("Ближайшие уроки", 0),
        chooseOutcome("Отменить"),
        { waitFor: "role=dialog >> text=Урок останется оплаченным." },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-lesson-added-past",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...addCourse("Керамика", "Анна"),
        { click: "role=main >> role=link[name=/^Керамика/]" },
        startedWeeksAgo("Керамика", 1, 4),
        { click: 'role=button[name="Добавить урок"]' },
        {
          fill: 'role=dialog >> css=input[name="day"]',
          value: dayFromToday(-3),
        },
        saveSheet,
        openLesson("История", 0),
        { waitFor: 'role=dialog >> role=button[name="Удалить урок"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-add-lesson",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...openNewPaidCourse("Плавание", ""),
        { click: 'role=button[name="Добавить урок"]' },
        { waitFor: 'role=dialog >> css=input[name="day"]' },
        { wait: 300 },
      ],
    },
    // Breaks and finished Courses (#337): the list with both, a Course in a Break, the sheet of a
    // new Break, of the one there is and with what can't be saved; «Завершённые» with a long name
    // and a debt, and without any; a finished Course and its form.
    {
      name: "lessons-list-break-finished",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...addCourse("Керамика", "Анна"),
        ...addCourse("Шахматы", "Петя", "Суббота"),
        ...finishCourse("Шахматы"),
        backToCourses,
        ...setBreak("Плавание", dayFromToday(0), dayFromToday(16)),
        backToCourses,
        { waitFor: "text=перерыв до" },
      ],
    },
    {
      name: "lessons-course-break",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...setBreak("Плавание", dayFromToday(10), dayFromToday(26)),
        { wait: 300 },
      ],
    },
    // A Break that is over: a row of the history, among Lessons and a Payment, and its sheet (#330).
    {
      name: "lessons-course-break-ended",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [...endedBreak, { wait: 300 }],
    },
    {
      name: "lessons-break-ended",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...endedBreak,
        { click: "role=button[name=/^Перерыв,/]" },
        { waitFor: 'role=dialog >> role=button[name="Удалить перерыв"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-break-new",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...openBreak("Плавание"),
        { wait: 300 },
      ],
    },
    {
      name: "lessons-break-edit",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...setBreak("Плавание", dayFromToday(10), dayFromToday(26)),
        { click: "role=button[name=/^Перерыв/]" },
        { waitFor: 'role=dialog >> role=button[name="Удалить перерыв"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-break-errors",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...openBreak("Плавание"),
        {
          fill: 'role=dialog >> css=input[name="lastDay"]',
          value: "2020-01-01",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> text=Последний день — не раньше" },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-finished",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse(LONG_COURSE, "Маша", "Понедельник", "Среда", "Пятница"),
        ...addCourse("Керамика", "Анна"),
        startedWeeksAgo(LONG_COURSE, 2, 2),
        ...finishCourse(LONG_COURSE),
        backToCourses,
        ...finishCourse("Керамика"),
        backToCourses,
        { click: "role=main >> role=link[name=/^Завершённые/]" },
        { waitFor: "text=долг 4" },
      ],
    },
    {
      name: "lessons-finished-empty",
      group: "Lessons",
      path: "/lessons/finished",
      isolate: true,
      steps: [{ waitFor: "text=Завершённых занятий нет." }],
    },
    {
      name: "lessons-course-finished",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        startedWeeksAgo("Плавание", 3, 8),
        ...finishCourse("Плавание"),
        { wait: 300 },
      ],
    },
    {
      name: "lessons-edit-finished",
      group: "Lessons",
      path: "/lessons",
      isolate: true,
      fullPage: false,
      steps: [
        ...addCourse("Плавание", "Маша", "Вторник"),
        ...finishCourse("Плавание"),
        { click: 'role=banner >> role=button[name="Изменить"]' },
        { waitFor: 'role=dialog >> role=button[name="Возобновить занятие"]' },
        { wait: 300 },
      ],
    },
    {
      name: "lessons-course-not-found",
      group: "Lessons",
      path: "/lessons/00000000-0000-4000-8000-000000000000",
      steps: [{ waitFor: "text=Такого занятия нет: возможно, его удалили." }],
    },
    // No Ideas yet: the invitation and «Предложить идею» (#191).
    {
      name: "ideas-empty",
      group: "Ideas",
      path: "/ideas",
      steps: [
        { waitFor: "text=Идей пока нет. Что хочется улучшить в приложении?" },
      ],
    },
    // Two of Анна's Ideas and one of Борис's, newest first, the footer and «Предложить идею» (#191).
    {
      name: "ideas-list",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [{ waitFor: "text=Идей пока нет" }, borisIdea, ...twoIdeas],
    },
    // «+»: the «Новая идея» sheet, «Коротко» and «Подробнее» filled in (#191); with no Assistant
    // connected, «Подключить ассистента» under the footer (#197).
    {
      name: "ideas-new",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      steps: [
        { click: SUGGEST },
        {
          fill: 'role=dialog >> role=textbox[name="Коротко"]',
          value: "Тёмная тема по расписанию",
        },
        {
          fill: 'role=dialog >> role=textbox[name="Подробнее"]',
          value: "Вечером экран слепит.",
        },
        { wait: 300 },
      ],
    },
    // «Подключить ассистента» from «Новая идея»: Settings «Ассистенты» (#197; its own screen since
    // #222), nothing connected: «Подключить» with the address.
    {
      name: "ideas-connect-assistant",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      steps: [
        { click: SUGGEST },
        { click: 'role=dialog >> role=link[name="Подключить ассистента"]' },
        { waitFor: 'role=heading[level=1][name="Ассистенты"]' },
        { waitFor: "text=Адрес" },
        { wait: 500 },
      ],
    },
    // «Новая идея» to Анна with Claude connected: «Или голосом в Claude: …» (#197). Without a
    // connection (ideas-new) the footer offers «Подключить ассистента».
    {
      name: "ideas-new-assistant",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      isolate: true,
      steps: [
        connectAssistants({ client: "claudeai", called: 25 }),
        { click: SUGGEST },
        { waitFor: "role=dialog >> text=/Или голосом в Claude/" },
        { wait: 300 },
      ],
    },
    // Борис's Idea suggested through Claude, being built, with its issue link «Issue #123» under
    // the status, and a comment of his through Claude (#197).
    {
      name: "idea-via-claude",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        borisIdea,
        async (page, { sql }) => {
          await sql(`UPDATE idea SET via = 'Claude', status = 'in_progress',
              issue_url = 'https://github.com/example/family/issues/123'
            WHERE title = 'Тёмная тема по расписанию';
            INSERT INTO idea_comment
              (id, idea_id, author_id, text, asks_author, declines, created_at, via)
            SELECT gen_random_uuid(), idea.id, member.id,
              'Спека готова, делаем с понедельника.', FALSE, FALSE, now() - interval '20 minutes',
              'Claude'
            FROM idea, member WHERE idea.title = 'Тёмная тема по расписанию'
              AND member.email = 'boris@example.com';`);
          await page.reload();
          await page.waitForSelector("role=main");
        },
        { click: "text=В работе · 1" },
        ...openIdea("Тёмная тема по расписанию"),
        { waitFor: 'role=link[name="Issue #123"]' },
      ],
    },
    // An Idea's «⋯» open: «Скопировать ссылку», the app link `/grill-with-docs idea <link>` takes
    // (#193).
    {
      name: "idea-menu",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        borisIdea,
        ...openIdea("Тёмная тема по расписанию"),
        { click: 'role=banner >> role=button[name="Ещё"]' },
        { waitFor: 'role=menuitem[name="Скопировать ссылку"]' },
      ],
    },
    // The author's own Idea while «Новая»: «Коротко» and «Подробнее» to fix, «Удалить идею» (#191).
    {
      name: "idea-author",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...twoIdeas,
        { click: "role=link[name=/^Подарки ко дням рождения/]" },
        { waitFor: 'role=button[name="Удалить идею"]' },
      ],
    },
    // «В работе · 2»: one being discussed (Badge «Обсуждаем»), one being built (#194).
    {
      name: "ideas-active",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        ...ideaOfEachStatus,
        { click: "text=В работе · 2" },
        { wait: 300 },
      ],
    },
    // «Закрытые»: one done, one declined (Badge «Не будем») (#194).
    {
      name: "ideas-closed",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [...ideaOfEachStatus, { click: "text=Закрытые" }, { wait: 300 }],
    },
    // An empty segment: «В работе ничего нет» (#194).
    {
      name: "ideas-segment-empty",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...suggestIdea("Виджет погоды"),
        { click: "text=В работе · 0" },
        { waitFor: "text=В работе ничего нет" },
      ],
    },
    // An Idea in each status but «Новая» (idea-author): the steps, «Не будем» in place of «Готово»
    // when declined (#194).
    ...[
      ["idea-discussing", "В работе · 2", "Подарки ко дням рождения детей"],
      ["idea-in-progress", "В работе · 2", "Тёмная тема по расписанию"],
      ["idea-done", "Закрытые", "Виджет погоды"],
      ["idea-declined", "Закрытые", "Общий чат"],
    ].map(([name, segment, title]) => ({
      name,
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        ...ideaOfEachStatus,
        { click: `text=${segment}` },
        ...openIdea(title),
      ],
    })),
    // A tap on «В работе»: «Перевести в «В работе»?» (#194).
    {
      name: "idea-status-confirm",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...suggestIdea("Виджет погоды"),
        ...openIdea("Виджет погоды"),
        { click: 'role=group[name="Статус"] >> role=button[name="В работе"]' },
        { waitFor: 'role=dialog[name="Перевести в «В работе»?"]' },
        { wait: 300 },
      ],
    },
    // A tap on «Готово»: «Перевести в «Готово»?» with the red «Не будем» under «Перевести» (#192).
    {
      name: "idea-done-confirm",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...suggestIdea("Общий чат"),
        ...openIdea("Общий чат"),
        { click: 'role=group[name="Статус"] >> role=button[name="Готово"]' },
        { waitFor: 'role=dialog[name="Перевести в «Готово»?"]' },
        { wait: 300 },
      ],
    },
    // Борис's Idea, as Анна sees it: Борис's comment, Анна's reply and her Question to the author
    // awaiting his answer (tinted, «Ждёт ответа»), the chip «Вопрос к автору» (#192).
    {
      name: "idea-discussion",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        borisIdea,
        ideaComment(
          "Тёмная тема по расписанию",
          "boris@example.com",
          "Хочу, чтобы тёмная включалась сама после заката.",
        ),
        { click: "role=link[name=/^Тёмная тема/]" },
        { waitFor: 'role=region[name="Обсуждение"]' },
        ...writeComment("Хорошая мысль, и в Настройках тоже."),
        ...writeComment("По закату или по часам, например с 21:00?", true),
      ],
    },
    // Анна's own Idea, Борис's question awaiting her answer: no chip for the author (#192).
    {
      name: "idea-awaiting",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...twoIdeas,
        ideaStatus("Подарки ко дням рождения детей", "discussing"),
        ideaComment(
          "Подарки ко дням рождения детей",
          "boris@example.com",
          "За сколько напоминать: за неделю или за месяц?",
          { asksAuthor: true },
        ),
        { click: "text=В работе · 1" },
        ...openIdea("Подарки ко дням рождения детей"),
        { waitFor: "text=Ждёт ответа" },
      ],
    },
    // «Готово» → «Не будем»: the sheet «Почему не будем?», the reason typed (#192).
    {
      name: "idea-decline-sheet",
      group: "Ideas",
      path: "/ideas",
      fullPage: false,
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...suggestIdea("Общий чат"),
        ...openIdea("Общий чат"),
        { click: 'role=group[name="Статус"] >> role=button[name="Готово"]' },
        {
          click:
            'role=dialog[name="Перевести в «Готово»?"] >> role=button[name="Не будем"]',
        },
        {
          fill: 'role=dialog[name="Почему не будем?"] >> role=textbox[name="Причина"]',
          value: "Для переписки уже есть мессенджеры.",
        },
        { wait: 300 },
      ],
    },
    // Declined with a reason: «Не будем» in place of «Готово», the reason as a comment (#192).
    {
      name: "idea-declined-reason",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        ...suggestIdea("Общий чат"),
        ...openIdea("Общий чат"),
        { click: 'role=group[name="Статус"] >> role=button[name="Готово"]' },
        {
          click:
            'role=dialog[name="Перевести в «Готово»?"] >> role=button[name="Не будем"]',
        },
        {
          fill: 'role=dialog[name="Почему не будем?"] >> role=textbox[name="Причина"]',
          value: "Для переписки уже есть мессенджеры.",
        },
        {
          click:
            'role=dialog[name="Почему не будем?"] >> role=button[name="Готово"]',
        },
        {
          waitFor: 'role=group[name="Статус"] >> role=button[name="Не будем"]',
        },
      ],
    },
    // The list: comment counts (one, two, five) and «Ждёт ответа» (#192).
    {
      name: "ideas-comments",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        borisIdea,
        ...twoIdeas,
        ideaComment(
          "Тёмная тема по расписанию",
          "boris@example.com",
          "Можно по часам.",
          { minutesAgo: 50 },
        ),
        ...[1, 2].map((n) =>
          ideaComment(
            "Напоминать, когда заканчивается лекарство",
            "boris@example.com",
            `Мысль ${n}`,
            { minutesAgo: 40 - n },
          ),
        ),
        ...[1, 2, 3, 4].map((n) =>
          ideaComment(
            "Подарки ко дням рождения детей",
            "anna@example.com",
            `Заметка ${n}`,
            { minutesAgo: 30 - n },
          ),
        ),
        ideaComment(
          "Подарки ко дням рождения детей",
          "boris@example.com",
          "За сколько напоминать?",
          { asksAuthor: true, minutesAgo: 1 },
        ),
        { waitFor: "text=Ждёт ответа" },
      ],
    },
    // Борис's Idea, as Анна sees it: text only (#191).
    {
      name: "idea-other",
      group: "Ideas",
      path: "/ideas",
      isolate: true,
      steps: [
        { waitFor: "text=Идей пока нет" },
        borisIdea,
        { click: "role=link[name=/^Тёмная тема/]" },
        { waitFor: 'role=heading[level=1][name="Тёмная тема по расписанию"]' },
      ],
    },
    // «Ссылки» (#262), a trial Module: its tile on Home once «Главный экран» turns it on.
    {
      name: "home-links",
      group: "Links",
      path: "/settings/modules",
      isolate: true,
      steps: [
        showModule("Ссылки"),
        ...backToHome,
        { waitFor: 'role=region[name="Разделы"] >> role=link[name="Ссылки"]' },
      ],
    },
    // Folders pinned and not, one of Борис's among them.
    {
      name: "links",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [fillLinks],
    },
    // Only «Моё», which every Member starts with.
    {
      name: "links-starting",
      group: "Links",
      path: "/links",
      steps: [{ waitFor: "role=link[name=/^Моё/]" }],
    },
    // No Folder at all: the offer to make one.
    {
      name: "links-none",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...noFolder],
    },
    // The search: each Link found names its Folder.
    {
      name: "links-search",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        { fill: 'role=searchbox[name="Поиск"]', value: "example" },
        { waitFor: "role=link[name=/Зелёный шарф/]" },
      ],
    },
    // The search with nothing found.
    {
      name: "links-search-nothing",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        { fill: 'role=searchbox[name="Поиск"]', value: "самокат" },
        { waitFor: "text=Ничего не нашлось" },
      ],
    },
    // A Folder: a Link of each source; a title, a note or the address as its name.
    {
      name: "folder",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder],
    },
    // The same with previews (#263): two pictures, a page's title for a Link without its own, and
    // the Instagram Link, whose page gives nothing.
    {
      name: "folder-pictures",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaPictures,
        { waitFor: 'role=link[name=/^Зелёная миля/] >> img[style*="visible"]' },
      ],
    },
    // Descriptions (#281): one line of a post and of a long page title, after the title; two Links without.
    {
      name: "folder-descriptions",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        linkDescriptions,
        { click: "role=link[name=/^Кино/]" },
        { waitFor: "role=link[name=/^Дюны на закате/]" },
      ],
    },
    // A Link found by a word of its description only.
    {
      name: "links-search-description",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        linkDescriptions,
        { fill: 'role=searchbox[name="Поиск"]', value: "палатку" },
        { waitFor: "role=link[name=/^Дюны на закате/]" },
      ],
    },
    // A Link found by the text of a later post of its Kept page only (#316).
    {
      name: "links-search-kept",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        keptPages,
        { click: 'role=banner >> role=link[name="Ссылки"]' },
        { fill: 'role=searchbox[name="Поиск"]', value: "котелок" },
        { waitFor: "role=link[name=/^Что взять/]" },
      ],
    },
    // A Link found whose picture can't be loaded shows its source's icon.
    {
      name: "links-search-picture-missing",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        linkPreviews,
        { fill: 'role=searchbox[name="Поиск"]', value: "поезд" },
        { waitFor: section("Найдено") },
      ],
    },
    // A Folder without Links.
    {
      name: "folder-empty",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        { click: "role=link[name=/^Рецепты/]" },
        { waitFor: "text=В этой папке пока нет ссылок" },
      ],
    },
    // A Shared Folder's «⋯»: unpinning, «Без уведомлений» and «Настройки».
    {
      name: "folder-menu",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...cinemaFolder,
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Без уведомлений"]' },
      ],
    },
    // The same Folder Muted (#264): its «⋯» offers «Включить уведомления».
    {
      name: "folder-muted",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...cinemaFolder,
        LIST_MENU,
        { click: 'role=menuitem[name="Без уведомлений"]' },
        LIST_MENU,
        { waitFor: 'role=menuitem[name="Включить уведомления"]' },
      ],
    },
    // «Настройки папки» for its Owner.
    {
      name: "folder-settings",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        LIST_MENU,
        { click: 'role=menuitem[name="Настройки"]' },
        { waitFor: 'role=button[name="Удалить папку"]' },
      ],
    },
    // Deleting a Folder names how many Links go with it.
    {
      name: "folder-delete-confirm",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...cinemaFolder,
        LIST_MENU,
        { click: 'role=menuitem[name="Настройки"]' },
        { click: 'role=button[name="Удалить папку"]' },
        { waitFor: "text=Удалить папку „Кино“ и 4 ссылки в ней?" },
        { wait: 400 },
      ],
    },
    // «Новая папка» with a name, a picked picture and «Личная».
    {
      name: "folder-new",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { click: 'role=button[name="Новая папка"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Подарки",
        },
        { click: 'role=dialog >> role=button[name="Иконка"]' },
        { click: 'role=radio[name="Подарок"]' },
        { click: 'role=dialog[name="Иконка"] >> role=button[name="Готово"]' },
        { click: 'role=dialog >> text="Личная"' },
        { wait: 400 },
      ],
    },
    // «Новая ссылка» filled in, «Моё» offered.
    {
      name: "link-new",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { waitFor: "role=link[name=/^Моё/]" },
        NEW_LINK,
        {
          fill: 'role=dialog >> role=textbox[name="Адрес"]',
          value: "https://youtu.be/dune",
        },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Дюна, трейлер",
        },
        {
          fill: 'role=dialog >> role=textbox[name="Заметка"]',
          value: "Посмотреть вместе",
        },
        { wait: 400 },
      ],
    },
    // Not a web address: refused under the fields.
    {
      name: "link-new-refused",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { waitFor: "role=link[name=/^Моё/]" },
        NEW_LINK,
        {
          fill: 'role=dialog >> role=textbox[name="Адрес"]',
          value: "дюна трейлер",
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "text=Нужен адрес сайта" },
        { wait: 400 },
      ],
    },
    // With no Folder the sheet offers to make one.
    {
      name: "link-new-no-folder",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...noFolder,
        NEW_LINK,
        { waitFor: 'role=dialog >> role=button[name="Новая папка"]' },
        { wait: 400 },
      ],
    },
    // The Folder offered goes while the sheet is open: another one has to be chosen.
    {
      name: "link-new-folder-gone",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        fillLinks,
        NEW_LINK,
        {
          fill: 'role=dialog >> role=textbox[name="Адрес"]',
          value: "https://youtu.be/dune",
        },
        async (page, { sql }) => {
          await sql("UPDATE folder SET deleted = true WHERE starting;");
          // The connection back, the app pulls.
          await page.context().setOffline(true);
          await page.context().setOffline(false);
          await page
            .locator("option", { hasText: "Выберите папку" })
            .waitFor({ state: "attached" });
        },
        { click: 'role=dialog >> role=button[name="Готово"]' },
        { waitFor: "role=dialog >> role=alert" },
        { wait: 400 },
      ],
    },
    // A Link with everything.
    {
      name: "link",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        { waitFor: 'role=combobox[name="Папка"]' },
        { waitFor: "text=/^Добавила Анна/" },
      ],
    },
    // A Link without a title of its own: its page's in «Название», to edit (#282), and its picture (#263).
    {
      name: "link-picture",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaPictures,
        { click: "role=link[name=/^Зелёная миля/]" },
        { waitFor: 'role=main >> img[style*="visible"]' },
      ],
    },
    // A Link with a long description, whole (#281), between its title and its note.
    {
      name: "link-description",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        fillLinks,
        linkDescriptions,
        { click: "role=link[name=/^Кино/]" },
        { click: "role=link[name=/^Дюны на закате/]" },
        { waitFor: 'role=textbox[name="Описание"]' },
        { waitFor: "text=/^Добавил Борис/" },
      ],
    },
    // A title over its limit isn't saved, and says so under the fields (#282).
    {
      name: "link-title-too-long",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        { fill: 'role=textbox[name="Название"]', value: "Дюна ".repeat(61) },
        { click: 'role=textbox[name="Описание"]' },
        { waitFor: "text=Слишком длинно" },
      ],
    },
    // A Link of only an address, a long one; its empty «Описание» and «Заметка» are one line high.
    {
      name: "link-address-only",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/zelyonaya/]" },
        { waitFor: 'role=combobox[name="Папка"]' },
        textsGrowFromOneLine,
      ],
    },
    // Анна's Link moved into «Моё», where its back goes now.
    {
      name: "link-moved",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        { select: 'role=combobox[name="Папка"]', value: "Моё" },
        { waitFor: 'role=banner >> role=link[name="Моё"]' },
      ],
    },
    // Kept videos (#267): two rows of a Folder that say so, one from the phone.
    {
      name: "folder-videos",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        ...videoFromPhone,
        { click: "role=link[name=/^Дюна/]" },
        ...addVideo,
        { click: 'role=banner >> role=link[name="Кино"]' },
        { waitFor: "text=youtube.com · видео" },
      ],
    },
    // A Link with a video, played and at its ninth second.
    {
      name: "link-video",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        ...addVideo,
        playAndSeek,
        { waitFor: "text=/^Добавила Анна/" },
      ],
    },
    // A video from the phone: no address.
    {
      name: "link-video-phone",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        ...videoFromPhone,
        { click: "role=link[name=/С телефона/]" },
        { waitFor: 'role=heading[name="Видео"]' },
        { waitFor: "text=/^Добавила Анна/" },
      ],
    },
    // What a downloader does with the videos of a Folder's Links (#268), in its rows…
    {
      name: "folder-downloads",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder, downloads],
    },
    {
      name: "folder-download-waiting",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder, downloads, waitingForHome],
    },
    // …and on the screen of each.
    linkDownload("link-downloading", "/^Дюна/", "Скачиваем видео…"),
    linkDownload(
      "link-download-waiting",
      "/^Дюна/",
      "Видео скачается позже",
      waitingForHome,
    ),
    linkDownload(
      "link-download-failed",
      "/^Как снимали/",
      "Не получилось скачать",
    ),
    linkDownload(
      "link-download-too-large",
      "/^Афиша/",
      "Видео слишком большое",
    ),
    linkDownload("link-download-long", "/zelyonaya/", "Скачать"),
    // What the server keeps of a Link's page (#308): in a Folder's rows, on the Link's screen, to read.
    {
      name: "folder-kept-pages",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder, keptPages],
    },
    keptPageLink("link-kept-post", "/^Когда сажать/", "dom.i.sad"),
    keptPageLink("link-kept-thread", "/^Что взять/", "Читать полностью"),
    keptPageLink("link-kept-saving", "/^Маршрут/", "Сохраняем пост…"),
    keptPageLink("link-kept-later", "/^Как собрать/", "Пост сохранится позже"),
    keptPageLink("link-kept-failed", "/^Чем кормить/", "Не получилось скачать"),
    keptPageLink(
      "link-kept-incomplete",
      "/^Закваска/",
      "Сохранено не полностью",
    ),
    keptPageLink(
      "link-reading",
      "/^Что взять/",
      "Читать полностью",
      { click: 'role=link[name="Читать полностью"]' },
      { waitFor: 'role=heading[level=1][name="olga.hike · 25 постов"]' },
    ),
    // «⋯» of a Link and its Kept page (#315): with one, the question, without one, a failed second try.
    keptPageLink(
      "link-kept-menu",
      "/^Когда сажать/",
      "dom.i.sad",
      ...keptPageMenu,
    ),
    keptPageLink(
      "link-kept-delete",
      "/^Когда сажать/",
      "dom.i.sad",
      ...askToDeleteKeptPage,
    ),
    keptPageLink(
      "link-kept-deleted-menu",
      "/^Когда сажать/",
      "dom.i.sad",
      ...askToDeleteKeptPage,
      { click: 'role=dialog >> role=button[name="Удалить"]' },
      { waitFor: 'role=textbox[name="Описание"]' },
      LIST_MENU,
      { waitFor: 'role=menuitem[name="Скачать"]' },
    ),
    keptPageLink(
      "link-kept-again-failed",
      "/^Когда сажать/",
      "dom.i.sad",
      gotAgainInVain,
    ),
    // The pictures of a post (#310): in rows, on the Link's screen, under their posts to read.
    {
      name: "folder-post-pictures",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder, postPictures],
    },
    postPicturesLink("link-post-carousel", "/^Зимние мульт/", picturesDrawn),
    {
      ...postPicturesLink(
        "link-post-video-cover",
        "/^Зимние мульт/",
        swipeStrip,
        picturesDrawn,
      ),
      // Chrome moves a strip back to its start for a full-page shot.
      fullPage: false,
    },
    // A picture full screen (#311), and one not seen yet, without a connection.
    {
      ...postPicturesLink(
        "link-picture-viewer",
        "/^Зимние мульт/",
        picturesDrawn,
        viewPictures,
      ),
      fullPage: false,
    },
    {
      name: "link-post-picture-offline",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        postPictures,
        noConnection,
        { click: "role=link[name=/^Лес за городом/]" },
        { waitFor: "text=Фото появится, когда будет интернет" },
      ],
    },
    {
      name: "link-picture-viewer-offline",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...cinemaFolder,
        postPictures,
        { click: "role=link[name=/^Зимние мульт/]" },
        picturesDrawn,
        noConnection,
        { click: 'role=button[name="Фото 1 из 16"]' },
        { waitFor: 'role=dialog[name="Фото 1 из 15"]' },
        { press: "End" },
        { waitFor: "role=dialog >> text=Фото появится, когда будет интернет" },
        { wait: 400 },
      ],
    },
    postPicturesLink("link-post-picture", "/^Лес за городом/", picturesDrawn),
    postPicturesLink("link-post-without-text", "/^Каток/", picturesDrawn),
    postPicturesLink(
      "link-post-telegram",
      "/^Библиотека на Лесной/",
      picturesDrawn,
    ),
    postPicturesLink(
      "link-reading-pictures",
      "/^Зимний поход/",
      { click: 'role=link[name="Читать полностью"]' },
      { waitFor: 'role=heading[level=1][name="olga.hike · 3 поста"]' },
      picturesDrawn,
    ),
    // Articles (#319): in rows, «⋯» of one nobody asked for, on the Link's screen and to read, being
    // kept, failed, and a page without one; and a YouTube Link, which isn't offered it: no «⋯».
    {
      name: "folder-kept-articles",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [...cinemaFolder, keptArticles],
    },
    articleLink("link-article-menu", "/^Горка/", LIST_MENU, {
      waitFor: SAVE_ARTICLE,
    }),
    articleLink("link-article", "/^Как выбрать/", {
      waitFor: "text=Читать полностью",
    }),
    articleLink(
      "link-article-reading",
      "/^Как выбрать/",
      { click: 'role=link[name="Читать полностью"]' },
      { waitFor: 'role=heading[level=1][name="Вера Колесова"]' },
      picturesDrawn,
    ),
    articleLink("link-article-saving", "/^Рассада/", {
      waitFor: "text=Сохраняем текст…",
    }),
    articleLink("link-article-failed", "/^Почему первый/", {
      waitFor: "text=Попробовать ещё раз",
    }),
    articleLink(
      "link-article-nothing",
      "/^Горка/",
      LIST_MENU,
      { click: SAVE_ARTICLE },
      { waitFor: "text=Не нашли здесь статью" },
    ),
    articleLink("link-article-youtube", "/^Дюна/"),
    // The video of a Threads post (#314): on top of the Link's screen, at its post to read, alone
    // and among pictures; and while the server still gets it.
    postPicturesLink("link-post-video", "/^Первые лыжи/", ...addPostVideo(26)),
    postPicturesLink(
      "link-post-video-reading",
      "/^Первые лыжи/",
      ...addPostVideo(26),
      ...readWithVideo,
      playAndSeek,
    ),
    {
      ...postPicturesLink(
        "link-post-video-among-pictures",
        "/^Снежная крепость/",
        ...addPostVideo(27),
        ...readWithVideo,
        (page) => page.getByRole("group", { name: "Фотографии" }).focus(),
        (page) => page.keyboard.press("ArrowRight"),
        { waitFor: "text=2/3" },
        { wait: 600 },
      ),
      // Chrome moves a strip back to its start for a full-page shot.
      fullPage: false,
    },
    // The bucket has lost it: that is said at its post.
    postPicturesLink(
      "link-post-video-unavailable",
      "/^Первые лыжи/",
      ...addPostVideo(26),
      (_, { sql }) =>
        sql(
          "UPDATE link SET video_id = gen_random_uuid() WHERE video_id IS NOT NULL;",
        ),
      openToRead,
      { waitFor: "text=Видео недоступно" },
    ),
    postPicturesLink(
      "link-post-video-downloading",
      "/^Снежная крепость/",
      async (page, { sql }) => {
        await sql(
          "UPDATE link SET video_state = 'DOWNLOADING' WHERE id = '11c00000-0000-4000-8000-000000000027';",
        );
        await page.reload();
      },
      { waitFor: "text=Скачиваем видео…" },
      picturesDrawn,
    ),
    // «⋯» of a Link the downloader never tried.
    {
      name: "link-download-menu",
      group: "Links",
      path: "/links",
      fullPage: false,
      isolate: true,
      steps: [
        ...cinemaFolder,
        downloads,
        async (page, { sql }) => {
          await sql("UPDATE link SET video_state = NULL;");
          await page.reload();
        },
        { click: "role=link[name=/^Дюна/]" },
        { click: 'role=banner >> role=button[name="Ещё"]' },
        { waitFor: 'role=menuitem[name="Скачать"]' },
        { wait: 400 },
      ],
    },
    // The bucket has lost the video.
    {
      name: "link-video-unavailable",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        ...addVideo,
        async (page, { sql }) => {
          await sql(
            "UPDATE link SET video_id = gen_random_uuid() WHERE video_id IS NOT NULL;",
          );
          await page.reload();
        },
        { waitFor: "text=Видео недоступно" },
      ],
    },
    // Offline: the rest of the Link is there.
    {
      name: "link-video-offline",
      group: "Links",
      path: "/links",
      isolate: true,
      steps: [
        ...cinemaFolder,
        { click: "role=link[name=/^Дюна/]" },
        ...addVideo,
        { click: 'role=banner >> role=link[name="Кино"]' },
        { waitFor: "text=youtube.com · видео" },
        async (page) => {
          // Chrome still has what it showed of the video in the page's memory.
          await page.reload();
          await page.getByRole("link", { name: /^Дюна/ }).waitFor();
          await page.context().setOffline(true);
          await page.getByRole("link", { name: /^Дюна/ }).click();
        },
        { waitFor: "text=Чтобы посмотреть видео, нужен интернет" },
      ],
    },
    // Device copies (#290): a video not here yet, being saved, waiting for a connection, refused, here.
    {
      name: "link-device-none",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        { waitFor: 'role=button[name="Сохранить на устройство"]' },
        (page) =>
          page
            .getByRole("button", { name: "Удалить видео" })
            .scrollIntoViewIfNeeded(),
      ],
    },
    {
      name: "link-device-saving",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        videoReads(),
        { click: 'role=button[name="Сохранить на устройство"]' },
        { waitFor: 'role=progressbar[name="Сохраняем на устройство"]' },
        (page) =>
          page
            .getByRole("button", { name: "Удалить видео" })
            .scrollIntoViewIfNeeded(),
      ],
    },
    {
      name: "link-device-waiting",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        videoReads(),
        { click: 'role=button[name="Сохранить на устройство"]' },
        { waitFor: "role=progressbar" },
        { click: 'role=banner >> role=link[name="Кино"]' },
        ...videoFromPhone,
        { click: "role=link[name=/С телефона/]" },
        { click: 'role=button[name="Сохранить на устройство"]' },
        { waitFor: "text=В очереди" },
      ],
    },
    {
      name: "link-device-paused",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        (page) => page.context().setOffline(true),
        { click: 'role=button[name="Сохранить на устройство"]' },
        { waitFor: "text=Продолжим, когда появится интернет" },
        (page) =>
          page
            .getByRole("button", { name: "Удалить видео" })
            .scrollIntoViewIfNeeded(),
      ],
    },
    {
      name: "link-device-failed",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        videoReads(500),
        { click: 'role=button[name="Сохранить на устройство"]' },
        { waitFor: "text=Не получилось сохранить" },
        (page) =>
          page
            .getByRole("button", { name: "Удалить видео" })
            .scrollIntoViewIfNeeded(),
      ],
    },
    {
      name: "link-device-here",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        ...saveOnDevice,
        (page) =>
          page
            .getByRole("button", { name: "Удалить видео" })
            .scrollIntoViewIfNeeded(),
      ],
    },
    {
      name: "link-video-offline-hint",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        { click: 'role=banner >> role=link[name="Кино"]' },
        { waitFor: "text=youtube.com · видео" },
        async (page) => {
          await page.reload();
          await page.getByRole("link", { name: /^Дюна/ }).waitFor();
          await page.context().setOffline(true);
          await page.getByRole("link", { name: /^Дюна/ }).click();
        },
        {
          waitFor: "text=/^Чтобы посмотреть видео, нужен интернет. Сохраните/",
        },
      ],
    },
    {
      name: "link-video-delete",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      fullPage: false,
      steps: [
        ...filmWithVideo,
        { click: 'role=button[name="Удалить видео"]' },
        { waitFor: "text=Видео удалится у всей семьи. Сама ссылка останется." },
      ],
    },
    {
      name: "folder-device",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        ...saveOnDevice,
        { click: 'role=banner >> role=link[name="Кино"]' },
        { waitFor: "role=link[name=/на этом устройстве/]" },
      ],
    },
    {
      name: "settings-device-videos-row",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        ...saveOnDevice,
        (page) => page.goto(new URL("/links", page.url()).href),
        { waitFor: "role=link[name=/^Видео на устройстве/]" },
      ],
    },
    {
      name: "settings-device-videos",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      steps: [
        ...filmWithVideo,
        ...saveOnDevice,
        (page) => page.goto(new URL("/links/videos", page.url()).href),
        { waitFor: 'role=button[name="Убрать все"]' },
      ],
    },
    {
      name: "settings-device-videos-none",
      group: "Links",
      path: "/links/videos",
      isolate: true,
      initScript: underWorker,
      steps: [
        { waitFor: "text=Здесь будут видео, сохранённые на это устройство" },
      ],
    },
    {
      name: "logout-device-videos",
      group: "Links",
      path: "/links",
      isolate: true,
      initScript: underWorker,
      fullPage: false,
      steps: [
        ...filmWithVideo,
        ...saveOnDevice,
        (page) => page.goto(new URL("/settings/profile", page.url()).href),
        { waitFor: 'role=button[name="Выйти"]' },
        { click: 'role=button[name="Выйти"]' },
        { waitFor: "text=/^Сохранённые на устройстве видео удалятся/" },
      ],
    },
    // «Новая ссылка» with a video instead of an address.
    {
      name: "link-new-video",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { waitFor: "role=link[name=/^Моё/]" },
        NEW_LINK,
        (page) => page.getByLabel("Видео с телефона").setInputFiles(VIDEO_FILE),
        { waitFor: 'role=dialog >> role=button[name="Без видео"]' },
        { wait: 400 },
      ],
    },
    // …uploading, with the server's answer held back…
    {
      name: "link-new-video-uploading",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { waitFor: "role=link[name=/^Моё/]" },
        (page) =>
          page.route("**/api/links/videos", (route) =>
            route.request().method() === "POST" ? undefined : route.continue(),
          ),
        ...sendVideo(VIDEO_FILE),
        { waitFor: 'role=progressbar[name="Загружаем видео"]' },
      ],
    },
    // …and one of another codec, refused by the server.
    {
      name: "link-new-video-refused",
      group: "Links",
      path: "/links",
      fullPage: false,
      steps: [
        { waitFor: "role=link[name=/^Моё/]" },
        ...sendVideo({
          ...VIDEO_FILE,
          buffer: Buffer.from(
            VIDEO.toString("latin1").replace("avc1", "mp4v"),
            "latin1",
          ),
        }),
        { waitFor: "text=/^Подойдёт только видео/" },
      ],
    },
    // Recipes «Рецепты» (#252): both tabs, empty, filled, nothing found and filtered.
    {
      name: "recipes-empty",
      group: "Recipes",
      path: "/recipes",
      steps: [{ waitFor: "text=Сюда попадает всё, что вы сохраняете." }],
    },
    {
      name: "recipes-saved",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [...allRecipes, { waitFor: section("Не разобраны") }],
    },
    {
      name: "recipes-favourites-empty",
      group: "Recipes",
      path: "/recipes",
      steps: [
        { click: "text=Избранные" },
        { waitFor: "text=Здесь будут рецепты, которые вам понравились." },
      ],
    },
    {
      name: "recipes-favourites",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        { click: "text=Избранные" },
        { waitFor: 'role=list[name="Избранные"] >> role=link[name=/^Плов/]' },
      ],
    },
    {
      name: "recipes-filtered",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        { fill: 'role=searchbox[name="Поиск"]', value: "нут" },
        { click: 'role=button[name="До 30 мин"]' },
        { waitFor: 'role=button[name="До 30 мин"][pressed=true]' },
        { waitFor: "role=link[name=/^Овощное рагу/]" },
      ],
    },
    {
      name: "recipes-nothing-found",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        { fill: 'role=searchbox[name="Поиск"]', value: "пицца" },
        { waitFor: "text=Ничего не нашлось" },
      ],
    },
    {
      name: "recipes-new",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      steps: [
        { click: 'role=banner >> role=button[name="Новый рецепт"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Шакшука",
        },
        { wait: 400 },
      ],
    },
    // Both tabs with covers, among Recipes with the default picture (#253).
    {
      name: "recipes-saved-covers",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: coveredRecipes,
    },
    {
      name: "recipes-favourites-covers",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...coveredRecipes,
        { click: "text=Избранные" },
        {
          waitFor:
            'role=list[name="Избранные"] >> role=link[name=/^Плов/] >> img[src^="blob:"]',
        },
      ],
    },
    // A Recipe with a cover, its form, and the form after a file that is no photo (#253).
    {
      name: "recipe-cover",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...coveredRecipes,
        ...openRecipe("Борщ"),
        { waitFor: 'role=main >> img[src^="blob:"]' },
      ],
    },
    {
      name: "recipe-edit-cover",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...coveredRecipes,
        ...editRecipe("Борщ"),
        { waitFor: 'role=main >> img[src^="blob:"]' },
      ],
    },
    {
      name: "recipe-edit-cover-refused",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        ...editRecipe("Котлеты из индейки"),
        chooseCover({
          name: "рецепт.gif",
          mimeType: "image/gif",
          buffer: Buffer.from("GIF89a"),
        }),
        { waitFor: "text=Подойдёт только фото в формате JPEG или PNG" },
      ],
    },
    // A Recipe: with everything, for five servings instead of four, with only a name, none (#252).
    {
      name: "recipe",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [...allRecipes, ...openRecipe("Борщ")],
    },
    {
      name: "recipe-servings",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        ...openRecipe("Борщ"),
        { click: 'role=button[name="Больше порций"]' },
        { waitFor: "text=625" },
      ],
    },
    {
      name: "recipe-name-only",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [...allRecipes, ...openRecipe("Бабушкин пирог с яблоками")],
    },
    {
      name: "recipe-unknown",
      group: "Recipes",
      path: "/recipes/4ec19e00-0000-4000-8000-999999999999",
      steps: [{ waitFor: "text=Такого рецепта нет" }],
    },
    // «В покупки» (#255): the sheet with no List chosen yet, «Обычно есть дома» open with a product
    // already on the List, no Shopping list at all, and the toast after adding.
    {
      name: "recipe-to-shopping",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        ...toShopping("Борщ"),
        { waitFor: 'role=checkbox[name="Говядина"]' },
        { wait: 400 },
      ],
    },
    {
      name: "recipe-to-shopping-at-home",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        onGroceries(["капуста", "лук"]),
        ...toShopping("Борщ"),
        toGroceries,
        { waitFor: "text=уже в списке" },
        { click: 'role=dialog >> role=button[name="Показать"]' },
        { waitFor: 'role=checkbox[name="Соль"]' },
        { wait: 400 },
      ],
    },
    // Everything under «Купить» unticked: nothing to add, only choices to remember.
    {
      name: "recipe-to-shopping-remember",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        ...toShopping("Борщ"),
        { waitFor: 'role=checkbox[name="Говядина"]' },
        async (page) => {
          const toBuy = page.getByRole("region", { name: "Купить" });
          for (const row of await toBuy.locator("label").all())
            await row.click();
        },
        { waitFor: 'role=dialog >> role=button[name="Готово"]' },
        { wait: 400 },
      ],
    },
    {
      name: "recipe-to-shopping-no-list",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        async (page, { sql }) => {
          await sql("UPDATE list SET deleted = TRUE WHERE kind = 'SHOPPING';");
          await page.reload();
          await page.waitForSelector("role=searchbox");
        },
        ...toShopping("Борщ"),
        { waitFor: "text=Списка покупок пока нет" },
        { wait: 400 },
      ],
    },
    {
      name: "recipe-shopping-added",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        ...toShopping("Борщ"),
        toGroceries,
        { click: 'role=dialog >> role=button[name="Добавить"]' },
        { waitFor: "role=alert" },
        { wait: 400 },
      ],
    },
    // «Из рецептов» above a Shopping list (#256): one chip, several with a long name, after × with
    // «Отменить», after × of the only one, and with the Module off: the Items alone.
    {
      name: "list-recipe-chip",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        recipesModuleOn,
        ...dinnersOnGroceries(["Борщ"]),
        CHIPS,
        { wait: 400 },
      ],
    },
    {
      name: "list-recipe-chips",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        recipesModuleOn,
        ...dinnersOnGroceries(DINNERS.map(({ name }) => name)),
        CHIPS,
        { wait: 400 },
      ],
    },
    {
      name: "list-recipe-chips-removed",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        recipesModuleOn,
        ...dinnersOnGroceries(["Борщ", "Плов", "Сырники"]),
        CHIPS,
        takeBack("Борщ"),
        { waitFor: 'role=alert >> role=button[name="Отменить"]' },
        { wait: 400 },
      ],
    },
    {
      name: "list-recipe-chip-last-removed",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        recipesModuleOn,
        ...dinnersOnGroceries(["Сырники"]),
        CHIPS,
        takeBack("Сырники"),
        { waitFor: 'role=alert >> role=button[name="Отменить"]' },
        { wait: 400 },
      ],
    },
    {
      name: "list-recipes-module-off",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...dinnersOnGroceries(["Борщ"]),
        { waitFor: 'role=textbox[name="Товар «Говядина»"]' },
        { wait: 400 },
      ],
    },
    // Its form: filled, with only a name, reordering the Ingredients, and one's sheet (#252).
    {
      name: "recipe-edit",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [...allRecipes, ...editRecipe("Борщ")],
    },
    {
      name: "recipe-edit-name-only",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [...allRecipes, ...editRecipe("Бабушкин пирог с яблоками")],
    },
    {
      name: "recipe-edit-order",
      group: "Recipes",
      path: "/recipes",
      isolate: true,
      steps: [
        ...allRecipes,
        ...editRecipe("Борщ"),
        editIn("Ингредиенты"),
        { waitFor: 'role=button[name="Переместить «Лук»"]' },
      ],
    },
    {
      name: "recipe-edit-ingredient",
      group: "Recipes",
      path: "/recipes",
      fullPage: false,
      isolate: true,
      steps: [
        ...allRecipes,
        ...editRecipe("Борщ"),
        { click: "role=button[name=/^Лук/]" },
        { waitFor: 'role=dialog[name="Ингредиент"]' },
        { wait: 400 },
      ],
    },
    {
      name: "new-child-sheet",
      path: "/settings/family",
      fullPage: false,
      steps: [
        ...addMenu("Добавить ребёнка"),
        { fill: 'role=dialog >> role=textbox[name="Имя"]', value: "Ваня" },
        { click: 'role=dialog >> role=radio[name="Оранжевый"]' },
        { click: 'role=dialog >> role=radio[name="Мальчик"]' },
        { wait: 400 },
      ],
    },
    {
      name: "new-field-sheet",
      path: "/settings/family",
      fullPage: false,
      steps: [
        ...toFields,
        { click: 'role=button[name="Добавить поле"]' },
        {
          fill: 'role=dialog >> role=textbox[name="Название"]',
          value: "Группа крови",
        },
        { click: "role=dialog >> text=Дата" },
        { wait: 300 },
      ],
    },
    {
      name: "unknown-address",
      path: "/no-such-screen",
      steps: [{ waitFor: "text=Такой страницы нет" }],
    },
    {
      name: "unknown-address-updating",
      path: "/no-such-screen",
      initScript: updateInstalling,
      steps: [{ waitFor: "text=Обновляем приложение…" }],
    },
    {
      name: "unknown-address-late",
      description: "The new version hasn't arrived in 15 seconds",
      path: "/no-such-screen",
      // UPDATE_WAIT_MS in web/src/shared/pwa/appUpdates.ts.
      initScript: updateInstalling + shortenTimer(15_000),
      steps: [{ waitFor: "text=Не удалось обновить" }],
    },
    {
      name: "screen-error",
      description: "A screen that throws: an Assistant it has no name for",
      path: "/settings/assistants/actions",
      initScript: answerFetch("/api/assistants/actions", {
        actions: [
          {
            id: "1",
            assistant: "UNKNOWN",
            at: "2026-12-20T10:00:00Z",
            summary: "",
            url: "/",
          },
        ],
        more: false,
      }),
      steps: [{ waitFor: "text=Что-то пошло не так" }],
    },
  ],
};
