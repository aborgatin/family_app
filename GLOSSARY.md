# Family App

A private app for one family: shopping lists, todos, wish lists, children's pages, medical cards, each adult's own goals and the family's ideas for the app, used by the adults of the family.
Canonical names are English (code, API, tickets); the UI is Russian only, so each term also gives its Russian UI label.

Format: **Term** — UI label «…». "—" means the term never appears in the UI.

## Family & people

**Family** — «Семья»:
The single family served by one installation of the app.
_Avoid_: Tenant, household, account

**Member** — «Взрослый» (plural «Взрослые»):
An adult of the Family who has a login and uses the app.
_Avoid_: User, parent, adult, account, family member (in Russian «член семьи» also suggests children)

**Grammatical gender** — «Пол» (asked as the choice «Мужской» / «Женский»):
A Member's choice of masculine or feminine verb forms, used to write sentences about their actions in correct Russian («Даша добавила…»). The Member is asked their sex, which decides the verb forms; in code the term stays Grammatical gender.
_Avoid_: Gender, sex

**Child** — «Ребёнок» (plural «Дети»):
A child of the Family, represented as a profile without a login.
_Avoid_: Kid, daughter, dependent, child user

**Invite** — «Приглашение»:
A link a Member sends to another adult so they can register and become a Member.
_Avoid_: Invitation code, referral, share link

**Password reset** — «Сброс пароля»:
A one-time link, created by the operator's server command, with which a Member who forgot their password sets a new one; using it logs the Member out on every other device and ends their Assistant connections.
_Avoid_: Password recovery, forgot-password token, reset code

## Lists & items

**List** — «Список»:
A named collection of Items of one List kind.
_Avoid_: Checklist, board, collection

**List kind** — —:
What a List is for: shopping, todo or wish. Fixed in code, not configurable.
_Avoid_: List type, template, mode

**Item** — «Товар» (shopping) / «Задача» (todo) / «Желание» (wish):
One entry in a List. Say "shopping item", "todo item" or "wish item" when the kind matters.
_Avoid_: Task, product, wish, entry, todo (as a noun for an item)

**Description** — «Описание»:
Optional plain text under an Item's name, of any length: details, links.
_Avoid_: Note (but a Recipe's and a Link's note, and a Link's description, are their own terms, see Recipe and Link), comment, details (but an Idea's details are its own term, see Idea)

**Done** — «Куплено» (shopping) / «Выполнено» (todo) / «Исполнено» (wish):
The checked-off state of an Item, recorded together with who marked it done.
_Avoid_: Completed, bought, checked, finished, closed

**Visibility** — «Личный» / «Общий»:
Whether a List is Private (seen only by its Owner) or Shared (seen by all Members). Only the Owner changes it, in either direction: a List can be prepared as Private and shared later, and a Shared List made Private disappears for the other Member.
_Avoid_: Family (as a visibility), public, personal, access

**Owner** — «Владелец»:
The Member a List belongs to; the only one who sees it when it is Private, and the only one who changes its Visibility or deletes it. The other Member may still rename a Shared List and work with its Items.
_Avoid_: Author, creator (for lists)

**Creator** — «Добавил(а)»:
The Member who added an Item.
_Avoid_: Author (but an Idea's author is its own term, see Idea), added by, owner (for items)

**Wish list** — «Список желаний»:
A List of kind wish; always Shared. Whose wishes it holds is said by its name («Желания Даши»), unless it is a Child list.
_Avoid_: Wishlist, gift list, registry

**List icon** — «Иконка»:
The picture and colour a List is shown with, picked from a fixed set; the same for every Member, changed by whoever may rename the List. A new List starts with its List kind's icon.
_Avoid_: Emoji, avatar, list colour, logo

**Pin** — «Закрепить на главной» (the pinned Lists: «Закреплённые»):
A Member's own choice to show a List they see on Home; each Member pins their own Lists, and a Pin of a List that becomes Private for them is hidden until it is Shared again.
_Avoid_: Favourite, star, bookmark, shortcut

## Shopping

**Shopping list** — «Список покупок»:
A List of kind shopping, named after where you buy (e.g. «Супермаркет», «Аптека»); a Family can have several.
_Avoid_: Store, store type, shop, cart, basket

**Category** — «Категория»:
A group within one Shopping list (e.g. «Еда», «Бытовая химия»); its position sets the order the list is shown in, matching the walk through the store.
_Avoid_: Aisle, department, section, store type

**Unnamed category** — «Без категории» (only where Categories are edited; the Shopping list shows it with no title):
The one Category every Shopping list has without a name. It holds the Items that have no named Category, takes its place in the order like any Category, and can never be renamed or deleted.
_Avoid_: Default category, uncategorised, other

**Bought section** — «Куплено»:
The part of a Shopping list holding its Done items until someone clears them. A list that keeps bought in place has none.
_Avoid_: Done section, history, archive, cart

**Clear** — «Очистить»:
Removing all Done items from a Shopping list's Bought section at once. Only a Shopping list has it: a Done todo item is kept until someone deletes it.
_Avoid_: Reset, archive, empty

**Keep bought in place** — «Переносить купленное вниз» (off):
A Shopping list's choice, the same for every Member, to leave its Done items where they are, in their Category, instead of moving them to the Bought section, so a list such as gifts shows what each Category holds and what is already bought. Such a list has no Bought section and no Clear: its Done items stay until someone deletes them or the list stops keeping them in place, and then they all move to the Bought section. Off for every list unless someone turns it on.
_Avoid_: Done in place, pin done, keep checked, sticky items

**Item history** — —:
The item names remembered per Shopping list, kept after their Items are cleared; the source of autocomplete. It remembers each name's last spelling and the Category it last had there (for a Recipe's Ingredients only; adding by hand ignores it), no Description. Names compare as Ingredients' do. Any Member who sees the list can remove a name from it (a typo); the name comes back the next time it is used.
_Avoid_: Catalog, product database, dictionary, suggestions

## Todos

**Hide done** — «Скрыть»:
Moving all Done items of a Todo list's «Выполнено» to «Выполненные ранее» at once, for both Members, so «Выполнено» stays short. Nothing is deleted; an item ticked Done again later is back in «Выполнено». Only a Todo list has it, as only a Shopping list has Clear.
_Avoid_: Archive, clear (for todo items), collapse, dismiss

**Todo list** — «TODO-список» (as a List kind: «TODO»):
A List of kind todo. Its Items are still «Задача».
_Avoid_: Task list, checklist, tasks, «Список дел»

**Assignee** — «Ответственный»:
The Member responsible for a todo item on a Shared list; never a Child. Optional; making the list Private removes it from every item.
_Avoid_: Executor, performer, owner

**Due date** — «Срок»:
The optional day a todo item should be done by, with an optional time of day; it triggers a Reminder. The day and the time are as written, the same wherever a Member is: not a moment in a time zone. An open item is **overdue** once its Due date has passed: without a time from the next day, with a time once that time passes.
_Avoid_: Deadline, due time (as a name for the whole Due date; the optional part is its time of day)

**Repeat** — «Повтор»:
An optional rule (daily, weekly, monthly or yearly) that makes a todo item recur; it needs a Due date. Marking the item Done keeps it as Done and adds an open copy carrying the Repeat, due at the next occurrence counted from the old Due date and lying in the future. A Done item put back to open has no Repeat.
_Avoid_: Recurrence, recurring, schedule, cycle

## Children

**Child color** — «Цвет»:
The color a Child is shown in, picked from the fixed Child color palette. The palette is code (one list shared by the API and the web app), not Family data.
_Avoid_: Theme, tag color, label

**Child avatar** — «Аватар»:
The drawing a Child is shown with, picked from the fixed Avatar set (a few girls' hairstyles and a boy), drawn in their Child color. The set is code, like the Child color palette, not Family data. Optional: a Child without one is shown by their initial.
_Avoid_: Picture, icon, figure, photo, sex

**Child page** — «Страница ребёнка»:
The page for one Child, holding their Child profile and their Child lists. It starts with no lists; Members create, rename and delete them there as they do any List.
_Avoid_: Child dashboard, kid page

**Child list** — —:
A Todo list or Wish list that is about a Child, created on their Child page and tied to that Child for good; always Shared. Its Owner is the Member who created it, not the Child. Deleting the Child deletes it.
_Avoid_: Child's own list, kid list

**Child profile** — «Профиль»:
The card on a Child page showing that Child's value for every Child field.
_Avoid_: Profile card, child card, child info

**Child field** — «Поле профиля»:
A field the Family defines once in Settings (shoe size, allergies, teacher's phone, …) that every Child profile has; each Child has their own value for it.
_Avoid_: Custom field, attribute, property, profile field

**Child field value** — —:
A Child's value for one Child field, shown and edited on their Child profile. Changing it keeps the earlier values, each with when it was saved; the Child profile shows the latest one. A value can be cleared.
_Avoid_: Field value, answer, value history

**Value type** — «Тип» («Текст» / «Дата»):
What kind of value a Child field holds; chosen when the field is created and never changed. Fixed in code, not configurable.
_Avoid_: Field type, data type, format

## Medical

**Medical card** — «Медкарта»:
The medical record of one Member or one Child, holding their Illnesses, Conditions and Documents. A Member's card is always seen only by that Member; a Child's card is seen by both Members.
_Avoid_: Health record, medical profile, health card

**Medical record** — «Запись медкарты»:
Any one thing on a Medical card: an Illness, a Condition, an Illness event or a Document.
_Avoid_: Entry, item

**Document** — «Документ»:
One file on a Medical card (a doctor's report, a test result), as a PDF or a photo, with a title and the date it is from; added to the card directly or to an Illness event.
_Avoid_: Attachment, file, scan, record

**Illness** — «Болезнь»:
A bout of being ill (a cold, an otitis): a group of Illness events on a Medical card, for a Child or a Member. It lasts from its first event to its last. One made by adding a Medicine dose or Temperature is named after the day it was created («Болезнь 2 декабря 2026») until renamed; one can also be added by hand («+ Новая болезнь»). It stays, even with no events, until deleted.
_Avoid_: Episode, case, sickness, disease

**Condition** — «Диагноз/наблюдение»:
A long-running health matter on a Medical card (vision, teeth, asthma, a chronic illness), holding Note events only. Always added by hand, and never offered when a Medicine dose or Temperature picks or changes its Illness. It never becomes an Illness, nor an Illness a Condition.
_Avoid_: Chronic illness, diagnosis, observation, topic, area

**Ended** — «Завершена» / «Завершено»:
An Illness or Condition a Member has marked as over («Завершить»). It moves to the card's «Завершённые» section and is no longer offered for new events, but stays fully editable; «Возобновить» brings it back.
_Avoid_: Closed, archived, recovered, finished, cured

**Illness event** — «Событие»:
One dated entry in an Illness or Condition: a Medicine dose, a Temperature or a Note event. Its date has an optional time of day, both as written, not a moment in a time zone. Any event can carry a Description and one Document, and can be moved to another Illness (a Note event to a Condition too).
_Avoid_: Record, entry, log item

**Medicine dose** — «Приём лекарства»:
An Illness event saying that a Medicine was given, how much (as free text, «5 мл»), and optionally the temperature at that moment. Added from the card, it joins the latest Illness that is not Ended if that had an event in the last 48 hours, and otherwise starts a new Illness, unless the Member picks another one.
_Avoid_: Intake, medication, dosage (for the event)

**Temperature** — «Температура»:
An Illness event recording a measured body temperature, with no Medicine given; it joins or starts an Illness as a Medicine dose does.
_Avoid_: Fever, reading, measurement

**Note event** — «Заметка»:
An Illness event with a free title («Вырвало», «Сходили к доктору»), added from inside an Illness or Condition.
_Avoid_: Custom record, comment, symptom

**Medicine** — «Лекарство»:
A medicine in the Family's list, named with its strength as one line of text («Ибупрофен 20 мг/мл»). It holds no dosing data: the amount suggested for a person is the amount of their latest Medicine dose of it.
_Avoid_: Drug, medication, preparation

## Lessons

**Course** — «Занятие» (plural «Занятия»):
One subject one Child or one Member is taught, with its own weekly schedule (one or more weekdays, or none) and its own count of paid Lessons left. Two people taught the same subject have two Courses. A Child's Course is seen and changed by both Members, a Member's own always only by that Member. A Course can be finished and resumed, keeping its history.
_Avoid_: Subject, class, activity, lesson (for the whole Course)

**Lesson** — «Урок»:
One meeting of a Course on one day, from its schedule or added by hand; it has no time of day. It uses up one paid Lesson once its day is over. A moved Lesson does so on its new day; a cancelled one doesn't, unless the Member who cancels it says it still counts.
_Avoid_: Class, session, occurrence, «Занятие» (for one meeting)

**Package** — «Обычно платим»:
What the Family usually pays for in one Course: a number of Lessons and, optionally, a sum in euros or roubles. It only fills in the next Payment and is quoted by the Reminder of a Course due a Payment; changing it changes no earlier Payment.
_Avoid_: Subscription, plan, tariff

**Payment** — «Оплата»:
A record that a number of Lessons of one Course was paid for on a day, with an optional sum kept in its own currency; it adds those Lessons to the paid ones left. It shows the Member who recorded it. When more Lessons were used than paid for, the Course is in **debt** «долг», counted in Lessons, never in money.
_Avoid_: Transaction, invoice, top-up

**Due a Payment** — «Пора платить»:
Said of a Course from the day of a Lesson that is to be paid for: the first one not paid for or, if the Course is set so, the last paid one. It stays due from then on, between Lessons too, until it is paid for. It never becomes due on a day without a Lesson, however few paid ones are left, and after a Break, or once a finished Course is resumed, it is due only from the next Lesson.
_Avoid_: Low balance, expired, overdue (that is a Due date's)

**Break** — «Перерыв»:
Days, with or without a known end, when a Course has no Lessons from its schedule; the count of paid Lessons left stays as it is, and the Course sends no Reminder and is not in Today.
_Avoid_: Pause, holiday, vacation

## Goals

Everything in this section belongs to one Member and is seen only by that Member.

**Goals switch** — «Цели и сферы»:
A Member's own choice, off until they turn it on, to use Life areas, Goals, Habits and Monthly reviews. While it is off they are hidden and send nothing, but none is deleted; turning it on again brings everything back.
_Avoid_: Module flag, feature toggle

**Life area** — «Сфера»:
One part of a Member's life they rate and set Goals in (health, family, work, money, …). A Member starts with a Russian starter set and renames, reorders, deletes and adds to it. A Goal or Habit in no Life area is shown under «Без сферы» (also where deleting its Life area leaves it); «Без сферы» is not a Life area itself.
_Avoid_: Area (that word is a Condition's avoided synonym), category, domain, sphere

**Anchor** — «Подсказка»:
A Life area's optional text in the Member's own words saying what a rating means for it («8 — тренируюсь 3 раза в неделю»).
_Avoid_: Description, hint, scale

**Area rating** — «Оценка»:
How satisfied a Member is with one Life area in one calendar month, from 1 to 10; at most one per Life area per month, and saving again replaces it. A month may leave Life areas unrated. In code the number itself is the rating's `value` (`area_rating.value`); the rating is never called a value.
_Avoid_: Score, grade, mark, value

**Monthly review** — «Итоги месяца»:
A Member's look back at one calendar month: their Area ratings for it, what changed in it, and three optional answers (what worked, what didn't, the focus for next month). Only the month just ended and the current month can be reviewed. The archive «Итоги» lists the reviewed months, newest first; older ones open read-only there (not the archive of a Bought section).
_Avoid_: Retro, reflection, report, check-in

**Goal** — «Цель»:
Something a Member means to reach within one calendar year, optionally in a Life area, with a reason why. Carrying it over to the next year copies it; it never spans years.
_Avoid_: Objective, target, resolution, OKR

**Goal status** — «В работе» / «Достигнута» / «На паузе» / «Отменена»:
Whether a Goal is active, achieved, paused or dropped; only the Member changes it, never the app on its own.
_Avoid_: Done, ended, completed, closed (for goals)

**Progress kind** — «Как считать»:
How a Goal's progress is counted: Number (a value moving from a start towards a target, either way), From habit (Check-ins of one Habit in the Goal's year), By tasks (the share of Done items in its Goal list) or None (status only). Chosen when the Goal is created; it changes only when the app turns a From habit Goal into a Number one because its Habit was deleted.
_Avoid_: Goal type, metric, measure

**Year marker** — —:
The upright line across a Goal's progress bar showing how far through the Goal's year we are, so the Member sees whether the Goal keeps pace: for the current year the day of the year over the days in it, by the device's date; a past year at the end, the next year at the start.
_Avoid_: Time marker, today line, pace

**Goal list** — —:
The Todo list every Goal has, holding the steps towards it; tied to that Goal for good and deleted with it. A step with a Due date is the Goal's checkpoint. Its items never Repeat: an action repeated on a schedule is a Habit.
_Avoid_: Checkpoint list, milestones, subtasks

**Habit** — «Привычка»:
Something a Member means to do N times per day, week or month, optionally in a Life area. It can be stopped and resumed, keeping its Check-ins. Not a todo item with a Repeat: it keeps a history of Check-ins instead of copies.
_Avoid_: Routine, recurring task, ritual

**Check-in** — «Отметка»:
A record that a Habit was done on one day; at most one per Habit per day, and past days can be checked in too.
_Avoid_: Log, tick, completion, skip

**Streak** — «Серия»:
How many periods in a row, up to now, a Habit was done its N times. The current period does not break it until it is over; the first period that falls short ends it. A period the Habit was stopped on any day of counts neither way, and its first period (of its earliest Check-in or of its creation, whichever is earlier) counts only if it was done.
_Avoid_: Chain, run, strength

## Recipes

Everything in this section belongs to the Family: both Members see, change and delete all of it.

**Recipe** — «Рецепт»:
A dish the Family saved, with everything but its name optional: a **cover** (its one photo), minutes, servings, Ingredients, steps, a source (a link, or text such as a book page), a **note** («Заметка»), the Make-ahead mark and estimates of kcal and protein per serving, always shown with ≈. For Recipes, note is the term, not an Item's Description.
_Avoid_: Dish, meal, card

**Ingredient** — «Ингредиент»:
One thing a Recipe needs: a name as you would buy it («Лук»), and an optional amount, unit and remark («мелко нарезать»). Only the name ever reaches a Shopping list. Two names are the same when they differ only in case, ё/е or the spaces around them.
_Avoid_: Product, component, item (an Item is what it becomes in a Shopping list)

**Saved** — «Сохранённые»:
Where every new Recipe lands and stays until a Member makes it a Favourite; the Family's backlog, not a promise to cook it. Those that are only a link are shown last, under «Не разобраны».
_Avoid_: Backlog, inbox, to try, archive

**Favourite** — «Избранные»:
A Recipe a Member moved out of Saved because the Family likes it; the same for both Members, unlike a Pin. The same button moves it back to Saved.
_Avoid_: Pin, star, rating, ours

**Usually at home** — «Обычно есть дома»:
The Ingredient names the Family seldom has to buy, left out when a Recipe goes to a Shopping list unless a Member ticks them. It starts with Defaults (salt, oil, common spices) and learns from both Members: unticking a name under «Купить» puts it here, ticking it here takes it out. It says nothing about what is at home now.
_Avoid_: Pantry, stock, staples, inventory

**From recipes** — «Из рецептов»:
The Recipes a Shopping list has open Items for, a chip each above it. An Item is **typed** when somebody asked for it by its name, before a Recipe did or since, and otherwise there only for its Recipes. A chip's × **takes back** the open Items there only for that Recipe; typed and bought ones, and those another Recipe needs, stay. Only a Member with the Module on sees the chips.
_Avoid_: Tag, label, recipe group, manual (for typed)

**Make-ahead** — «Заготовка»:
A Member's mark on a Recipe that is worth cooking in advance and keeping for later; Recipes can be filtered by it.
_Avoid_: Meal prep, freezer, batch cooking (a Batch is a Notification's)

## Links

**Link** — «Ссылка»:
A web address a Member saved in a Folder, with a title and a **description** («Описание»: what the page or post says beyond its title), both its page's, shortened and cleaned, until a Member writes their own, and an optional **note** («Заметка») on why it was saved; the Member who saved it is its Creator. Its address never changes. A video saved from a phone is a Link without an address: its source reads «С телефона», and without a title it is called «Видео». It has no "read" state. A Link's description is the source's words, its note the Family's; neither is an Item's Description.
_Avoid_: Bookmark, URL, post, Issue link (an Idea's), Invite

**Folder** — «Папка»:
A named collection of Links, never of Items. As a List does, it has an Owner, a Visibility, an icon with a colour, and each Member's own Pin and Mute; its Pin shows it first in «Ссылки», not on Home. Every Member starts with a Private one, «Моё», which they may delete.
_Avoid_: List, collection, category, album, tag

**Kept video** — —:
The file of a Link's video held by the app itself, downloaded from the source or uploaded from a phone, so it plays without the source's app. It stays until a Member deletes it («Удалить видео») or its Link (of a Link without an address, only the Link can be deleted); a Link whose video couldn't be got is still a Link.
_Avoid_: Archive, download, media, cached video, Document

**Kept page** — —:
What the page of a Link says and shows, held by the app itself so it is read without the source's app or an account there: a post, a thread (its author's first post and their own continuations, without anyone's replies) or an article, with its author, text and pictures in the source's order. It stays as it was when the source changes or removes the page, until a Member gets it again («Скачать заново») or deletes it («Удалить сохранённое»), which leaves the Link. One got only in part says «Сохранено не полностью»; the app may still try for the rest a while, and what it then gets takes its place.
_Avoid_: Archive, snapshot, copy, HTML, PDF, reader view, saved post

**Device copy** — «На этом устройстве»:
A copy of a Kept video that a Member saved on one device («Сохранить на устройство»), so it plays there without a connection. It belongs to that device alone: no other device and no other Member sees it, and removing it leaves the Kept video. It goes with its Kept video, when its Link is no longer visible to the Member, and on logout; the device itself may also drop it when short of space.
_Avoid_: Download, offline video, cached video, saved video

**Downloader** — —:
The program that gets a Link's Kept video from its source, one after another and without a login; the one on the server tries first, up to ten minutes of video unless a Member asks («Скачать»). When the page has no video, the Link says nothing of it; a video refused by the source says «Не получилось скачать». Without a connection to the source it tries again later. It isn't asked for a Threads video, which the app gets itself with the Kept page.
_Avoid_: Bot, scraper, crawler, worker, yt-dlp

**Home downloader** — —:
The same Downloader on a computer at home, for what a source refuses to the server; optional. It also brings the page of a post or an article for its Kept page, which the app then reads itself. Until that computer is awake and takes the job, for up to seven days, the Link says «Видео скачается позже», «Пост сохранится позже» or «Текст сохранится позже».
_Avoid_: Local downloader, laptop, proxy, second downloader

**Shortcut key** — —:
The key with which the iOS Shortcut «В Семью» on one device saves Links as its Member. It can only name that Member's Folders, add a Link and upload a video; the Member creates and revokes it in Settings, and a Password reset ends them all.
_Avoid_: Token, API key, password, Assistant connection

## Assistants

**Assistant** — «Ассистент»; shown by its own name («Claude», «ChatGPT»):
An AI chat app from a fixed list that a Member can let act as them in the app. Its local coding tool counts as the same Assistant (Claude Code is Claude).
_Avoid_: Bot, AI, agent, integration, connector, client

**Assistant connection** — «Подключение ассистента»:
A Member's permission for one Assistant, signed in to their own account of it, to act as them: it sees what they see and can add and change, but never deletes, except undoing its own Assistant import within 7 days. One per Assistant per Member, whatever the devices; it ends when the Member disconnects it or resets their password. It reaches Medical cards only if the Member allowed that when connecting.
_Avoid_: Token, session, integration, authorization, link

**Assistant action** — «Действие ассистента»:
One change an Assistant made as a Member, recorded with which Assistant made it, for that Member to look through.
_Avoid_: Log entry, audit record, activity

**Assistant import** — «Импорт»:
The Medical records or Recipes an Assistant added in one go for a Member (an Illness's history, a folder of Documents, a chat full of recipes). Only that Assistant can undo it, whole, within 7 days; what was changed since stays. It sends no Notifications.
_Avoid_: Batch (that is a Notification's), bulk upload, migration

## Ideas

**Idea** — «Идея»:
A Member's suggestion for the app itself (a wish or something broken), with a short title, optional details («Подробнее») and its Discussion; seen by all Members. Its **author** is the Member who suggested it; only the author changes its title and details or deletes it, and only while it is New. A comment's author is the Member who wrote it. For Ideas, author and details are the terms, not an Item's Creator and Description.
_Avoid_: Feedback, request, ticket, issue (the issue an Idea's Issue link points to is a spec written from it, not the Idea), suggestion

**Idea status** — «Новая» / «Обсуждаем» / «В работе» / «Готово» / «Не будем»:
Where an Idea stands: new, being discussed, being built, shipped, or declined. Any Member changes it; the reason an Idea is declined is said in its Discussion.
_Avoid_: State, stage, resolution

**Issue link** — «Issue #N» («Issue» when the link has no number):
The link from an Idea to the spec written from it, which says what will be built. Any Member sets or changes it; it changes nothing about the Idea itself, its status and Discussion stay the Idea's own.
_Avoid_: Ticket, spec link, task, the issue (as a name for the Idea)

**Discussion** — «Обсуждение»:
The thread of comments under one Idea, written by Members and by Assistants as their Member; comments are only ever added.
_Avoid_: Chat, thread, replies, conversation

**Question to the author** — «Вопрос к автору»:
A comment in a Discussion marked as asking the Idea's author something; only a Member other than the author can ask one. The Idea is **awaiting an answer** «Ждёт ответа» until its author writes a comment after the latest such question.
_Avoid_: Clarification, request for info, needs-info

**New Ideas switch** — «Новые идеи»:
A Member's own choice, off until they turn it on, to be told of every new Idea by another Member. It changes nothing else in the app, and it has effect only while the Member's Notifications are on.
_Avoid_: Developer switch, developer role, admin, maintainer

## Home

**Module** — «Раздел» (Home's tiles: «Разделы»):
A part of the app with its own screens, reached from a tile on Home: Lists, Medical cards, Goals, Ideas and Lessons today, Links and Recipes as Trial Modules; trips shown greyed (named «скоро» for screen readers) until they ship. A Module is upcoming, a Trial Module or live. Each Member picks the tiles on their own Home by their Module choices.
_Avoid_: Feature, section (in code), app

**Trial Module** — «Пробуем»:
A shipped Module still being tried out: every Member may turn it on, but it is off, with no tile at all, until they do. Once it is good it becomes live, and shows for everyone who never chose.
_Avoid_: Beta, experiment, feature flag, hidden module

**Home block** — «Блок»:
One of the parts of Home below the Children that a Member arranges on the screen «Главный экран»: the Modules («Разделы»), Today («Сегодня») and the pinned Lists («Закреплённые»). «Дети» is not one: it always stays on top.
_Avoid_: Section, widget, panel

**Home block choice** — «Блоки» (on the screen «Главный экран»):
A Member's own choice about one Home block: whether their Home shows it, and its place among the others, each stored only once the Member sets it, as a Module choice is. Hiding a block takes it off Home only: its Pins, due dates, Reminders and Module choices stay, and come back with it.
_Avoid_: Layout, home configuration

**Module choice** — «Разделы» (on the screen «Главный экран»):
A Member's own choice about one Module on their Home: whether it shows, and its place among the others, each stored only once the Member sets it. The Lists' tile and the Home block «Закреплённые» can't both be hidden: one stays as the way to every List and to a new one. Hiding a Module takes only its tile away: its data, links, Notifications and Reminders stay, except that a Trial Module sends no Notifications to a Member who hasn't turned it on. Only the Member's own app changes it, never an Assistant.
_Avoid_: Module setting, layout, home configuration

**Today** — «Сегодня»:
What needs this Member's attention today, on Home: the open todo items due today or overdue that are assigned to them or to nobody, from every List they see (a Goal list's only while its Goal is active), and, while the Goals switch is on, the Habits not done yet, last month if it has no Area rating in the first week of a month, and the nearest step of an active Goal, even one not due yet; and each Course due a Payment, a Child's or their own, from the start of the Lesson's day, though not during a Break or once the Course is finished. A Payment dated the day of the latest Lesson or later takes the Course off, even one smaller than the debt; one dated earlier does only if it leaves enough Lessons paid for. Each Member has their own.
_Avoid_: Agenda, dashboard, inbox, upcoming

## Settings

**Settings** — «Настройки»:
The screen, available to every Member, where a Member sets up their own profile, Notifications, Assistants and theme, and, with the other Member, what the Family shares: Members, Children, Child fields and Medicines.
_Avoid_: Admin, admin panel, configuration

**Defaults** — —:
The Russian starter set (Shopping lists with Categories, Child fields, the names Usually at home) a fresh installation is seeded with.
_Avoid_: Seed, fixtures, presets

## Notifications

**Push message** — —:
What the server sends to a Member's device through Web Push: a Notification, a Reminder or an Announcement. Only the transport; code names it `Push…` (`Pushes`, `PushGateway`, `PushSubscription`). A device receives them through a push subscription, which belongs to the login session that registered it.
_Avoid_: Alert, notification (for the transport)

**Notification** — «Уведомление»:
A push message telling a Member about another Member's change: to a Shared list (Items added to it, or a todo item assigned to them) or a Shared Folder (Links added to it, only while the Member has the Trial Module «Ссылки» on), always sent as a Batch; or a Medicine dose logged on a Child's Medical card, sent at once, one per dose, naming no medicine, unless the dose is part of an Assistant import or dated more than a day back; or an Idea event, sent at once: a new Idea to each Member with the New Ideas switch on, a comment to everyone taking part in its Discussion, a Question to the author, a decline (with its reason, instead of a status push) and a change of Idea status to its author. A change an Assistant made says so («Саша через Claude добавил…»). Never sent for one's own changes.
_Avoid_: Alert, push, message, reminder

**Reminder** — «Напоминание»:
A push message telling a Member that a todo item's Due date has arrived: at its time, or in the morning of the day when it has none. It goes to the Assignee, or, without one, to everyone who sees the List (the Owner of a private list, both Members on a Shared one). One per Due date; an item Done before then gets none. An item in a Goal list gets one only while its Goal is active and the Goals switch is on; none missed meanwhile is sent later. Also the push on the morning of the 1st telling a Member with the Goals switch on that the month just ended has no Area rating yet («Пора оценить ноябрь»), and the push on the morning of a Lesson's day when its Course is due a Payment, to both Members for a Child's Course and to the Member alone for their own.
_Avoid_: Notification, alert, due notification

**Announcement** — «Что нового»:
A push message telling every Member about a new feature of the app («Новое: медицинские карты»), written by the operator as part of a release and sent once, soon after that release is installed; a release with two or more sends one Update summary instead. A Member who joins later never gets earlier ones, and nobody gets the ones that existed when the Family's installation was set up, but every Member finds them all in the Announcement list.
_Avoid_: Release note, changelog, update, news

**Update summary** — —:
The one push message sent instead of a release's Announcements when there are two or more of them («Приложение обновилось»); a tap opens the Announcement list.
_Avoid_: Digest, release push, summary notification, Batch (a Batch is of Notifications)

**Announcement list** — «Что нового»:
The screen, reached from Settings, showing every Announcement the installation has, grouped by the day it arrived, newest first; a tap on one opens the screen it is about.
_Avoid_: Changelog, release notes, news feed, history

**Batch** — —:
Several changes by one Member to one List or one Folder combined into a single Notification ("Даша добавила 7 товаров в Супермаркет", «Даша добавила 3 ссылки в «Кино»»), sent once that Member has paused; Items and Links no longer there by then are left out.
_Avoid_: Digest, summary, bundle

**Mute** — «Без уведомлений»:
A Member's choice to get no Notifications about Items added to one Shared list, or Links added to one Shared Folder; Reminders and Items assigned to them still arrive. It goes when the List or Folder is deleted or made Private.
_Avoid_: Unsubscribe, silence, snooze

**Notifications switch** — «Уведомления»:
A Member's global on/off for all push messages: Notifications, Reminders and Announcements alike.
_Avoid_: Do not disturb, push setting

## Sync

**Outbox** — —:
The queue of changes made on a device that the server has not yet accepted.
_Avoid_: Queue, pending changes, offline cache

**Version** — —:
A server-assigned, ever-increasing number stamped on every changed record; devices pull "everything since version N".
_Avoid_: Revision, timestamp, sequence

**Last write wins** — —:
The conflict rule: when two devices change the same field of the same record, the change the server receives later is kept, whenever it was made on the device. Changes to different fields of one record are both kept. A change to a record that was deleted meanwhile is dropped: deleting wins.
_Avoid_: Merge, conflict resolution

## Future

Trips (R4) will add their own terms when designed; a trip's packing list reuses List and Item.
