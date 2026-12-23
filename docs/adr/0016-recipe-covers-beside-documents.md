# 0016 — Recipe covers in the Documents bucket, so they are backed up, and kept on devices

- **Status:** Accepted
- **Date:** 2026-12-22

## Context
A Recipe (spec #218) has at most one cover photo. Covers are not like the files of ADR-0010, which
are opened on demand: a screen shows many at once, and they must be there offline, in the kitchen
and in a shop. They are also small, being resized on upload to at most a few hundred KB, and often
the Family's own photos, which no source can give back.

## Decision
- **Covers are objects in the Documents bucket**, under a prefix of their own (`recipe-covers/`),
  encrypted by the server the same way and with the same key as Document files (ADR-0010).
- **They are backed up**, with nothing to set up: the nightly mirror (ADR-0014) copies the whole
  bucket, and keeps a deleted cover for 30 days.
- **An object never changes.** A new cover is a new object under a new id, and the Recipe names the
  id of its current one. A device can keep a cover for as long as the Recipe names it, without ever
  asking whether it is still fresh.
- **The Recipe syncs, the picture doesn't.** The id arrives with the Recipe through the sync; the
  device then fetches the picture ahead of time and keeps it, not only once it was looked at, while
  the Member has the Module on.
- Only the resized picture is stored, not the original.
- Replacing or removing a cover, and deleting its Recipe, delete the object.

## Considered options
- **In PostgreSQL:** backed up with everything else, but every nightly dump is a full copy, kept for
  90 days in two places: 300 covers of 200 KB would add about 10 GB of the same pictures.
- **A bucket of their own:** a cleaner split, but one more bucket, token and mirror for the operator
  to set up, for some tens of megabytes.
- **Not backed up, as videos (ADR-0015):** a lost video is mostly a lost copy; a lost cover is the
  Family's own photo.

## Consequences
- The bucket's name and its `DOCUMENTS_*` settings now say less than they hold. Renaming them would
  mean work on the server for no gain.
- The file store and its encryption, today inside `medical`, become a shared piece that `medical`
  and `recipes` both use.
- `deploy/restore.sh --documents` without an id brings covers back too; restoring one cover by its
  id is not covered by the script.
- A device that hasn't fetched a cover yet, or can't, shows the default one.
