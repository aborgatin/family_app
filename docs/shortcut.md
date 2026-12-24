# The iOS Shortcut «В Семью»

An installed web app can't be in the iPhone's share sheet, so a Link is saved from there by an iOS
Shortcut that calls the app with a **Shortcut key** ([`GLOSSARY.md`](../GLOSSARY.md); spec #235,
#266). This is how to build it and how to put it on a second phone. The endpoints and their
security: [`backend.md`](architecture/backend.md#links).

In the steps `<address>` stands for the installation's own address and `<key>` for the phone's key.
Neither belongs in this file, an Issue or a screenshot. The actions have the names of the English
Shortcuts app.

These steps were written without an iPhone. What only a phone can confirm is marked **(try: …)**;
#270 tries each and corrects the step.

## What the server answers

Every answer is JSON with a `message`, a short Russian text to show as it is, errors included. The
Shortcut never looks at the status or the error's `code`: **if `folders` is there it goes on,
otherwise it shows `message` and stops**.

| Call | Sends | Answers |
| --- | --- | --- |
| `GET <address>/api/shortcut/folders` | | `{"folders": ["Моё", "Кино"], "message": "Куда сохранить?"}`, the Folder used last first |
| `POST <address>/api/shortcut/videos` | a form with `folder` and `note` as below, and `file`, the video | `{"message": "Сохранено в «Кино»"}` |
| `POST <address>/api/shortcut/links` | JSON `shared` (what the share sheet gave: an address, or a text with one address in it), `folder` (one of `folders`, unchanged), `note` (may be empty or left out) | `{"message": "Сохранено в «Кино»"}` |

All need the header `Authorization` with the value `Bearer <key>`.

## Building it

First make a key for this phone: «Настройки» → «Команда «В Семью»» → «Новый ключ», and copy it: it
is shown only once. The row is there while «Ссылки» is on («Главный экран»). Then, in Shortcuts, a
new Shortcut named «В Семью»:

1. **What it accepts.** In the Shortcut's details turn on *Show in Share Sheet*. In the first
   block, *Receive … from Share Sheet*, leave only *URLs* and *Text*; *If there's no input*: *Stop
   and Respond*, with «Откройте «Поделиться» в другом приложении». **(try: Safari, YouTube and
   Instagram all offer «В Семью» with only these two)**
2. *Text*: `<key>`, nothing else, no spaces or line breaks around it. Rename its result to `Key`.
3. *Text*: the variable *Shortcut Input*. It turns whatever was shared into text. Rename its result
   to `Shared`. **(try: an app that gives both a text and an address)**
4. **The Folders.** *Get Contents of URL*: `<address>/api/shortcut/folders`, method *GET*, one
   header `Authorization` with the word `Bearer`, one space, then the variable `Key`. **(try: with a
   revoked key, the server's `401` still reaches step 6 as an answer, not as an error of iOS)**
5. *Get Dictionary Value*: *Value* for `folders` in *Contents of URL*. Rename its result to
   `Folders`.
6. *If* `Folders` *does not have any value*:
   - *Get Dictionary Value*: *Value* for `message` in *Contents of URL* (step 4's);
   - *Show Alert* with that value, *Show Cancel Button* off;
   - *Stop This Shortcut*;
   - *End If* (remove *Otherwise*).

   **(try: airplane mode, where iOS should show its own error. While the app restarts, the answer
   may have no `message`, and the alert would be empty)**
7. **The choice.** *Choose from List*: `Folders`, prompt «Куда сохранить?», *Select Multiple* off.
   The first is the Folder used last. **(try: with one Folder only)**
8. **The note.** *Ask for Input*: *Text*, prompt «Заметка (можно пропустить)», the default answer
   empty. *Done* with nothing typed skips it; *Cancel* stops the Shortcut and saves nothing.
   **(try: both)**
9. **Saving.** *Get Contents of URL*: `<address>/api/shortcut/links`, method *POST*, the same
   header as in step 4, *Request Body*: *JSON* with three *Text* fields: `shared` = `Shared`,
   `folder` = *Chosen Item* (step 7's result), `note` = step 8's result **(try: its name, *Provided
   Input* or *Ask for Input*, depends on the iOS version)**.
10. **The text at the end.** *Get Dictionary Value*: *Value* for `message` in *Contents of URL*
    (step 9's), then *Show Notification* with it (*Show Alert*, if notifications of Shortcuts are
    off).

Try it from Safari, from an app that shares a text with an address in it, with a note and without.
On the first run iOS asks whether the Shortcut may connect to `<address>`: allow it always.

Two Folders with the same name are told apart in the list («Кино · личная», «Кино · общая»); send
the chosen text back as it came.

## A video from Photos

A second Shortcut, «Видео в Семью», with the same key: it is offered where a video is shared, «В
Семью» where an address is. The video becomes a Link without an address.

1. Duplicate «В Семью» and name the copy «Видео в Семью».
2. In its first block, *Receive … from Share Sheet*, leave only *Media*. **(try: Photos offers it
   for a video)** Remove step 3's *Text* (`Shared`).
3. Steps 2 and 4–8 stay as they are: the key, the Folders, the choice, the note.
4. After the note, **make the video smaller**: *Encode Media*: *Shortcut Input*, *Size* 1280×720,
   *Audio Only* off, *Speed* normal. Rename its result to `Video`. A minute is then some 40 MB, not
   up to 400. **(try: the result is an MP4 or MOV the server takes, also of an HDR and of a
   slow-motion video, and an upright one stays upright)**
5. In step 9's *Get Contents of URL*: `<address>/api/shortcut/videos`, *POST*, the same header, and
   *Request Body*: *Form* with, in this order, `folder` (*Text*, *Chosen Item*), `note` (*Text*,
   step 8's result) and `file` (*File*, `Video`). Add no `Content-Type` header: iOS writes it.
   **(try: a video of ten minutes: iOS may stop a Shortcut run from the share sheet that takes long
   or much memory; then open the app and use «Добавить видео» or «Новая ссылка» there)**
6. Step 10 stays. A photo, a video in another format, and one over the server's limit (1 GB) are
   refused with their own `message`.

## On a second phone

Each phone has a key of its own, so that a lost one is revoked alone.

1. On the first phone, duplicate the Shortcut and **delete the key from the *Text* of step 2 in the
   copy**. Share only the copy: a Shortcut is shared with the texts in it, so the original would
   give the first phone's key away.
2. In the copy's details, *Setup*: add an import question for that *Text*, «Ключ этого телефона»,
   with an empty default answer. **(try: the question is asked on import, also over AirDrop; if not,
   the key is pasted into step 2 by hand)**
3. Share the copy to the other phone only (AirDrop, or its iCloud link: whoever has the link sees
   `<address>`), then delete it. «Видео в Семью» goes the same way.
4. On the second phone, its Member makes a key in their own «Семья», pastes it when the import asks,
   and names the Shortcut «В Семью».

## When it stops working

«Ключ не подходит или отозван»: make a new key and put it into step 2. A key ends when its Member
revokes it, or resets their password. A lost phone: revoke its key in «Семья» on any other device,
also with «Ссылки» turned off.
