# 0015 — Kept videos encrypted in chunks, in a bucket of their own, not backed up

- **Status:** Accepted
- **Date:** 2026-12-22
- **Amends:** [ADR-0010](0010-files-in-object-storage-without-backup.md) (how a file is encrypted,
  and which bucket it is in, for videos only)

## Context
Links (spec #235) keep a video's file, so it plays in the app without the source's app. The file is
downloaded, or uploaded from a phone's Photos, so it can be a family video and must be encrypted by
the server as Documents are (ADR-0010).

iPhones play video by byte ranges: a few bytes first, then pieces from anywhere in the file.
Documents are one AES-256-GCM message each, which can only be checked and decrypted whole. For a
video that means fetching and decrypting the whole file for every range, on a small VPS.

## Decision
- **A video is encrypted in chunks** of 1 MiB of plaintext, each its own AES-256-GCM message with
  its own random nonce, stored one after another in one object. Every chunk but the last has the
  same size, so the place of any byte is arithmetic: the server reads only the chunks a range
  touches, with a ranged read from the bucket, and decrypts them one at a time.
- **Each chunk is bound to its place**: the associated data is the object key, the chunk's number
  and whether it is the last. A chunk moved, swapped, or taken from another video, and a file cut
  short, fail to decrypt instead of playing.
- The database row keeps the plaintext size and the chunk size, so a range is answered without
  reading the object first, and the chunk size can change later for new videos.
- **A bucket of its own** in Cloudflare R2, with its own API token and its own encryption key,
  separate from Documents and from the backups.
- **Not backed up.** The nightly mirror (ADR-0014) covers the Documents bucket only.
- Deleting a Link, its Folder or only the video deletes the object.
- Documents keep their format: they are small and opened whole.

## Considered options
- **Whole-file AES-GCM, as Documents:** no new code, but every range costs the whole file.
- **AES-CTR:** any byte can be decrypted alone, but nothing notices a changed or swapped file.
- **Encryption by the storage provider, played from a signed link:** the server does no work, but
  the provider can read family videos, against ADR-0010.
- **HLS, each segment encrypted as a Document:** made for streaming, but every video would have to
  be cut up on the server and become dozens of objects to store and delete together.
- **The Documents bucket:** no set-up, but the mirror copies that whole bucket, so gigabytes of
  mostly replaceable video would go to B2 as well.

## Consequences
- Losing the bucket or its key loses every kept video; the Links stay, and a missing file is shown
  as unavailable, never a crash. A downloaded one can be tried again, unless its source is gone. One
  uploaded from Photos can't: the app's file is not a replacement for the original.
- The operator sets up one more bucket, token and key.
- Videos can't use the Documents' upload, which holds the whole file in memory and stops at 20 MB:
  theirs encrypts chunk by chunk as the bytes arrive, and never writes plaintext to disk.
- Seeking reads up to one chunk more than asked at each end of a range.
- Backing videos up later is a second mirror, as ADR-0014 did for Documents, not a redesign.
