# 0014 — Document files mirrored nightly to B2, deletions kept 30 days

- **Status:** Accepted
- **Date:** 2026-12-22
- **Amends:** [ADR-0010](0010-files-in-object-storage-without-backup.md) ("Files are not backed up
  for now")

## Context
Document files on Medical cards live in one Cloudflare R2 bucket (ADR-0010) with no second copy:
losing the bucket, the Cloudflare account or a single object loses them, while the nightly database
backup still points at them. ADR-0010 named the fix as an addition: copy the bucket to B2 with
rclone (ticket #143).

## Decision
- The nightly `deploy/backup.sh` also mirrors the Documents bucket (`BACKUP_DOCUMENTS_SOURCE`) to a
  **B2 bucket of its own** (`BACKUP_DOCUMENTS_TARGET`), separate from the database backup bucket, in
  the same EU Central account.
- **Objects are copied as they are**: same keys, same bytes. The app already encrypts every file
  with AES-256-GCM before upload, so B2 holds only ciphertext; no rclone crypt on top. A restore is
  a plain copy back, and the files open with the same `DOCUMENTS_ENCRYPTION_KEY`.
- **Mirror, with deletions recoverable for 30 days.** `rclone sync` with B2's default
  `hard_delete = false`: an object removed in R2 is only *hidden* in B2, and an overwritten one
  keeps its old version. A B2 lifecycle rule deletes hidden versions 30 days after hiding.
- The B2 application key has **no `deleteFiles`** (list, read, write): a compromised server can hide
  files but never erase them; only the lifecycle rule erases them.
- The backup reads R2 with **its own Object Read token** for the Documents bucket only, not the
  app's read-write token. A restore writes with the app's token (`DOCUMENTS_S3_*`).
- **Same failure rules as the database targets**: the documents step runs every night; a failure
  of either step does not stop the other, is logged by name (`backup failed: documents`), and makes
  the run exit non-zero.
- No app code changes: a Document whose object is missing is still shown as unavailable.

## Considered options
- **Plain copy (never delete in B2):** keeps every Document ever deleted, forever, against the
  Member's intent to delete it.
- **Plain mirror with hard deletes:** an accidental delete reaches the copy the same night.
- **rclone crypt over the copy:** a second key to keep, and a restore that is no longer a plain
  copy, for files that are already encrypted.

## Consequences
- A Document deleted in the app can be restored from B2 for 30 days (`deploy/restore.sh
  --documents --at <time> <document id>`); after that it is gone, as the Member meant.
- Two more secrets for the operator: the B2 key and the read-only R2 token (in `rclone.conf`).
- Losing `DOCUMENTS_ENCRYPTION_KEY` still loses every file: the copy is ciphertext too.
