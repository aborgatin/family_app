# The iOS Shortcut «В Семью»

An installed web app can't be in the iPhone's share sheet, so a Link is saved from there by an iOS
Shortcut that calls the app with a **Shortcut key** ([`GLOSSARY.md`](../GLOSSARY.md); spec #235,
#266). This is how to build it and how to put it on a second phone. The endpoints and their
security: [`backend.md`](architecture/backend.md#links).

In the steps `<address>` stands for the installation's own address and `<key>` for the phone's key.
Neither belongs in this file, an Issue or a screenshot. The actions have the names of the English
Shortcuts app.

## What the server answers

Every answer is JSON with a `message`, a short Russian text to show as it is, errors included. The
Shortcut never looks at the status or the error's `code`: **if `folders` is there it goes on,
otherwise it shows `message` and stops**.

| Call | Sends | Answers |
| --- | --- | --- |
| `GET <address>/api/shortcut/folders` | | `{"folders": ["Моё", "Кино"], "message": "Куда сохранить?"}`, the Folder used last first |
| `POST <address>/api/shortcut/links` | JSON `shared` (what the share sheet gave: an address, or a text with one address in it), `folder` (one of `folders`, unchanged), `note` (may be empty or left out) | `{"message": "Сохранено в «Кино»"}` |

Both need the header `Authorization` with the value `Bearer <key>`.

## Building it

First make a key for this phone: «Настройки» → «Команда «В Семью»» → «Новый ключ», and copy it: it
is shown only once. The row is there while «Ссылки» is on («Главный экран»). Then, in Shortcuts, a
new Shortcut named «В Семью»:

1. **What it accepts.** In the Shortcut's details turn on *Show in Share Sheet*. In the first
   block, *Receive … from Share Sheet*, leave only *URLs* and *Text*; *If there's no input*: *Stop
   and Respond*, with «Откройте «Поделиться» в другом приложении».
2. *Text*: `<key>`, nothing else, no spaces or line breaks around it. Rename its result to `Key`.
3. *Text*: the variable *Shortcut Input*. It turns whatever was shared into text. Rename its result
   to `Shared`.
4. **The Folders.** *Get Contents of URL*: `<address>/api/shortcut/folders`, method *GET*, one
   header `Authorization` with `Bearer `, a space, then the variable `Key`.
5. *Get Dictionary Value*: *Value* for `folders` in *Contents of URL*. Rename its result to
   `Folders`.
6. *If* `Folders` *does not have any value*:
   - *Get Dictionary Value*: *Value* for `message` in *Contents of URL* (step 4's);
   - *Show Alert* with that value, *Show Cancel Button* off;
   - *Stop This Shortcut*;
   - *End If* (remove *Otherwise*).
7. **The choice.** *Choose from List*: `Folders`, prompt «Куда сохранить?», *Select Multiple* off.
   The first is the Folder used last.
8. **The note.** *Ask for Input*: *Text*, prompt «Заметка (можно пропустить)», the default answer
   empty. *Done* with nothing typed skips it; *Cancel* stops the Shortcut and saves nothing.
9. **Saving.** *Get Contents of URL*: `<address>/api/shortcut/links`, method *POST*, the same
   header as in step 4, *Request Body*: *JSON* with three *Text* fields: `shared` = `Shared`,
   `folder` = *Chosen Item*, `note` = *Provided Input*.
10. **The text at the end.** *Get Dictionary Value*: *Value* for `message` in *Contents of URL*
    (step 9's), then *Show Notification* with it (*Show Alert*, if notifications of Shortcuts are
    off).

Try it from Safari, from an app that shares a text with an address in it, with a note and without.
On the first run iOS asks whether the Shortcut may connect to `<address>`: allow it always.

Two Folders with the same name are told apart in the list («Кино · личная», «Кино · общая»); send
the chosen text back as it came.

## On a second phone

Each phone has a key of its own, so that a lost one is revoked alone.

1. On the first phone, in the Shortcut's details, *Setup*: add an import question for the *Text* of
   step 2, «Ключ этого телефона», with an empty default answer. **Check that the default is empty**:
   otherwise the first phone's key goes along with the Shortcut.
2. Share the Shortcut to the other phone only (AirDrop, or its iCloud link: whoever has the link
   sees `<address>`).
3. On the second phone, its Member makes a key in their own «Семья» and pastes it when the import
   asks.

## When it stops working

«Ключ не подходит или отозван»: make a new key and put it into step 2. A key ends when its Member
revokes it, or resets their password. A lost phone: revoke its key in «Семья» on any other device,
also with «Ссылки» turned off.
