# Architecture Decision Records

One file per significant decision: context, decision, consequences. Add a new file (next number)
instead of editing an accepted decision; mark the old one as superseded.

| # | Decision | Status |
|---|---|---|
| [0001](0001-pwa-first-client.md) | PWA first, native iOS/macOS later if needed | Accepted |
| [0002](0002-postgresql.md) | PostgreSQL as the database | Accepted |
| [0003](0003-sync-model.md) | Offline-first sync: outbox + versions, last-write-wins | Accepted |
| [0004](0004-single-family-deployment.md) | One installation per family | Accepted |
| [0005](0005-configuration-vs-code.md) | What is configurable vs hardcoded | Accepted (store types superseded by 0006) |
| [0006](0006-shopping-lists-replace-store-types.md) | Shopping lists replace store types; categories belong to a list | Accepted |
| [0007](0007-typed-child-fields-timeline-values.md) | Typed Child fields; values stored as a timeline | Accepted |
| [0008](0008-ios-style-ui-kit.md) | iOS-style UI from our own shared/ui kit; iPhone first, Mac-ready | Accepted |
| [0009](0009-repeat-by-server-made-copy.md) | Repeat: the server adds a copy when the item is marked Done | Accepted |
| [0010](0010-files-in-object-storage-without-backup.md) | Files in object storage, encrypted by the server, not backed up | Accepted (backup amended by 0014, videos by 0015) |
| [0011](0011-habits-are-their-own-model.md) | Habits are their own model with Check-ins, not repeating todo items | Accepted |
| [0012](0012-assistants-connect-through-app-oauth.md) | Assistants connect through OAuth served by the app and write through the sync push | Accepted |
| [0013](0013-ideas-live-in-the-app.md) | Ideas live in the app; the public repository gets only the developer's own words | Accepted |
| [0014](0014-document-files-mirrored-to-b2.md) | Document files mirrored nightly to B2; deletions kept 30 days | Accepted |
| [0015](0015-videos-encrypted-in-chunks.md) | Kept videos encrypted in chunks, in a bucket of their own, not backed up | Accepted |
| [0016](0016-recipe-covers-beside-documents.md) | Recipe covers in the Documents bucket, backed up with it, and kept on devices | Accepted |
| [0017](0017-lessons-computed-from-the-schedule.md) | Lessons are computed from the schedule; only exceptions are stored | Accepted |
