#!/usr/bin/env bash
# Backup and restore test (spec #5, Backups): runs the production Compose stack from /deploy (app +
# PostgreSQL 18; Caddy is not started, so no host ports are needed) and a throwaway SFTP server
# whose folders stand in for the backup targets (B2 and R2 in production; rclone reaches every kind
# the same way), and MinIO standing in for the R2 bucket of Document files. It drives
# deploy/backup.sh and deploy/restore.sh the way the operator does: create data and upload a
# Document, back up, lose the Document's object and restore it, wipe the database volume, restore,
# check the data is back.
#
#   scripts/backup-restore-test.sh <app-image-tag>
#
# The argument is the APP_IMAGE_TAG; the image must exist locally or on GHCR.
set -euo pipefail

tag="${1:?usage: $0 <app-image-tag>}"
deploy_dir="$(cd "$(dirname "$0")/../deploy" && pwd)"
work="$(mktemp -d)"
project="family-app-backup-test-$$"
target_name="family-app-backup-target-$$"
target_image="family-app-backup-target:test"
network="family-app-backup-net-$$"
passphrase="backup-test-passphrase"
# The Documents bucket: MinIO, as in the backend tests (Minio.java), reached by the app on the
# Compose network and by rclone on $network. The app writes as the root user; the backup reads as a
# user that can only list and read the bucket, like the R2 token deployment.md asks for.
docstore_name="family-app-backup-docstore-$$"
docstore_image="pgsty/minio:RELEASE.2026-08-04T00-00-00Z"
docstore_user="docs-admin"
docstore_password="docs-admin-secret"
docs_bucket="family-documents"
curl_image="curlimages/curl:8.11.1"
rclone_image="$(sed -n 's/^rclone_image="\(.*\)"$/\1/p' "$deploy_dir/backup-common.sh")"

compose() {
  docker compose --project-name "$project" --project-directory "$deploy_dir" \
    --env-file "$work/.env" -f "$deploy_dir/docker-compose.yml" "$@"
}

cleanup() {
  docker rm -f "$docstore_name" >/dev/null 2>&1 || true
  compose down --volumes --remove-orphans >/dev/null 2>&1 || true
  docker rm -f "$target_name" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

fail() {
  echo "FAIL: $*" >&2
  echo "--- compose logs ---" >&2
  compose logs --no-color --tail 50 >&2 || true
  # Again after the logs, so the last lines of the output say what failed.
  echo "FAIL: $*" >&2
  exit 1
}

psql_value() {
  compose exec -T postgres psql -U family -d "${2:-family}" -tAc "$1"
}

# The SFTP server: a dedicated user with only our public key. rclone reaches it on its own Docker
# network (BACKUP_DOCKER_NETWORK) as `target:<folder>`.
start_target() {
  ssh-keygen -q -t ed25519 -N '' -C family-backup-test -f "$work/backup_key"
  docker build -q -t "$target_image" - >/dev/null <<'EOF'
FROM alpine:3.22
RUN apk add --no-cache openssh-server openssh-sftp-server \
 && adduser -D backup && passwd -u backup >/dev/null \
 && ssh-keygen -A \
 && mkdir -p /home/backup/.ssh \
 && chown -R backup:backup /home/backup
CMD ["/bin/sh", "-c", "cat /run/authorized_keys > /home/backup/.ssh/authorized_keys && chown backup:backup /home/backup/.ssh/authorized_keys && chmod 600 /home/backup/.ssh/authorized_keys && exec /usr/sbin/sshd -D -e"]
EOF
  docker network create "$network" >/dev/null
  docker run -d --name "$target_name" --network "$network" \
    -v "$work/backup_key.pub:/run/authorized_keys:ro" "$target_image" >/dev/null
  for _ in $(seq 1 30); do
    if docker exec "$target_name" nc -z 127.0.0.1 22 2>/dev/null; then
      return 0
    fi
    sleep 1
  done
  fail "SFTP target did not start"
}

# mc in the Documents bucket's container.
docstore_mc() {
  docker exec -i "$docstore_name" mc "$@"
}

# MinIO with the bucket, and the user `docs-reader` that can only list and read it.
start_docstore() {
  docker run -d --name "$docstore_name" --network "$network" \
    -e MINIO_ROOT_USER="$docstore_user" -e MINIO_ROOT_PASSWORD="$docstore_password" \
    "$docstore_image" server /data >/dev/null
  local ready=""
  for _ in $(seq 1 30); do
    if docstore_mc alias set local http://127.0.0.1:9000 "$docstore_user" "$docstore_password" \
      >/dev/null 2>&1; then
      ready=yes
      break
    fi
    sleep 1
  done
  [ -n "$ready" ] || fail "MinIO did not start"
  docstore_mc mb "local/$docs_bucket" >/dev/null || fail "could not create the Documents bucket"
  docker exec -i "$docstore_name" sh -c 'cat >/tmp/read.json' <<POLICY
{"Version": "2012-10-17", "Statement": [
  {"Effect": "Allow", "Action": ["s3:ListBucket", "s3:GetBucketLocation"],
   "Resource": ["arn:aws:s3:::$docs_bucket"]},
  {"Effect": "Allow", "Action": ["s3:GetObject"], "Resource": ["arn:aws:s3:::$docs_bucket/*"]}]}
POLICY
  { docstore_mc admin policy create local documents-read /tmp/read.json &&
    docstore_mc admin user add local docs-reader docs-reader-secret &&
    docstore_mc admin policy attach local documents-read --user docs-reader; } >/dev/null ||
    fail "could not create the read-only user of the Documents bucket"
}

# Deletes the Document's object from the bucket, as a lost object or a deleted Document leaves it.
docstore_rm() {
  docstore_mc rm "local/$docs_bucket/$key" >/dev/null || fail "could not delete $key from the bucket"
}

# The bucket's object $1, into the local file $2.
docstore_get() {
  docstore_mc cat "local/$docs_bucket/$1" >"$2" 2>/dev/null
}

# The app's API, as a phone uses it, from a container on the Compose network (the app publishes no
# port here). The cookies are Secure and this is plain http, so they go as headers.
#
#   api login                  registers the first Member; the session is kept in $work
#   api upload <id> <file>     adds Document <id> on their card from $work/<file>; prints the status
#   api file <id> <out>        Document <id>'s file into $work/<out>; prints the status
api() {
  docker run --rm -i --user "$(id -u):$(id -g)" --network "${project}_internal" \
    -v "$work:/work" --entrypoint sh "$curl_image" -s -- "$@" <<'API'
set -eu
base=http://app:8080
# The last non-empty value of cookie $1 in the response headers in file $2.
cookie() { sed -n "s/^[Ss]et-[Cc]ookie: $1=\([^;][^;]*\).*/\1/p" "$2" | tail -n1; }
case "$1" in
  login)
    curl -fsS -D /tmp/h -o /dev/null "$base/api/auth/session"
    xsrf="$(cookie XSRF-TOKEN /tmp/h)"
    curl -fsS -D /tmp/h -o /work/member.json -H "Cookie: XSRF-TOKEN=$xsrf" \
      -H "X-XSRF-TOKEN: $xsrf" -H 'Content-Type: application/json' \
      --data '{"email":"anna@example.com","password":"secret123","displayName":"Anna","grammaticalGender":"FEMININE"}' \
      "$base/api/auth/bootstrap"
    session="$(cookie SESSION /tmp/h)"
    curl -fsS -D /tmp/h -o /dev/null -H "Cookie: SESSION=$session" "$base/api/auth/session"
    xsrf="$(cookie XSRF-TOKEN /tmp/h)"
    echo "SESSION=$session; XSRF-TOKEN=$xsrf" >/work/cookies
    echo "$xsrf" >/work/xsrf
    ;;
  upload)
    member="$(sed 's/.*"id":"\([^"]*\)".*/\1/' /work/member.json)"
    curl -sS -o /work/upload.json -w '%{http_code}' -H "Cookie: $(cat /work/cookies)" \
      -H "X-XSRF-TOKEN: $(cat /work/xsrf)" -F "id=$2" -F "memberId=$member" \
      -F title=Analysis -F date=2026-12-01 -F "file=@/work/$3;type=application/pdf" \
      "$base/api/documents"
    ;;
  file)
    curl -sS -o "/work/$3" -w '%{http_code}' -H "Cookie: $(cat /work/cookies)" \
      "$base/api/documents/$2/file"
    ;;
esac
API
}

# rclone.conf: `target` is the SFTP server, `broken` a port on it where nothing listens, `docs` the
# Documents bucket as the read-only user.
write_rclone_conf() {
  local key_pem
  key_pem="$(awk '{printf "%s\\n", $0}' "$work/backup_key")"
  {
    printf '[target]\ntype = sftp\nhost = %s\nuser = backup\nkey_pem = %s\nknown_hosts_file = none\n\n' \
      "$target_name" "$key_pem"
    printf '[broken]\ntype = sftp\nhost = %s\nport = 1\nuser = backup\nkey_pem = %s\nknown_hosts_file = none\n\n' \
      "$target_name" "$key_pem"
    printf '[docs]\ntype = s3\nprovider = Minio\nendpoint = http://%s:9000\naccess_key_id = docs-reader\nsecret_access_key = docs-reader-secret\nno_check_bucket = true\n' \
      "$docstore_name"
  } >"$work/rclone.conf"
  chmod 600 "$work/rclone.conf"
}

write_env() {
  cat >"$work/.env" <<EOF
DOMAIN=localhost
ACME_EMAIL=ops@example.com
APP_IMAGE_TAG=$tag
POSTGRES_DB=family
POSTGRES_USER=family
POSTGRES_PASSWORD=backup-test
BACKUP_REMOTES="target:first target:second"
BACKUP_RCLONE_CONFIG=$work/rclone.conf
BACKUP_PASSPHRASE=$passphrase
BACKUP_DOCKER_NETWORK=$network
BACKUP_RETENTION_DAYS=90
BACKUP_TIME=03:30
TZ=Europe/Berlin
EOF
  cat "$deploy_dir/../scripts/lib/dev-secrets.env" >>"$work/.env"
  # After dev-secrets.env, so these win (the last line of a key counts).
  cat >>"$work/.env" <<EOF
DOCUMENTS_S3_ENDPOINT=http://$docstore_name:9000
DOCUMENTS_S3_BUCKET=$docs_bucket
DOCUMENTS_S3_ACCESS_KEY_ID=$docstore_user
DOCUMENTS_S3_SECRET_ACCESS_KEY=$docstore_password
BACKUP_DOCUMENTS_SOURCE=docs:$docs_bucket
BACKUP_DOCUMENTS_TARGET=target:doc-copy
EOF
}

# Files in one folder on the SFTP server, as stored (encrypted dumps end in .bin).
target_ls() {
  docker exec "$target_name" sh -c "ls -1 /home/backup/$1 2>/dev/null" || true
}

# An encrypted file named $2 in folder $1, put there through rclone's crypt as backup.sh does.
target_put_dump() {
  local password
  password="$(printf '%s' "$passphrase" | docker run --rm -i "$rclone_image" obscure -)"
  echo fake >"$work/fake.dump"
  docker run --rm --user "$(id -u):$(id -g)" --network "$network" -e HOME=/tmp \
    -e RCLONE_CONFIG=/work/rclone.conf -e RCLONE_CRYPT_REMOTE="target:$1" \
    -e RCLONE_CRYPT_PASSWORD="$password" -e RCLONE_CRYPT_FILENAME_ENCRYPTION=off \
    -v "$work:/work" "$rclone_image" copyto /work/fake.dump ":crypt:$2"
}

target_put_plain() {
  docker exec -u backup "$target_name" sh -c "mkdir -p /home/backup/$1 && echo fake > /home/backup/$1/$2"
}

# The scripts run as the operator runs them, pointed at this test's .env and Compose project.
backup() {
  ENV_FILE="$work/.env" COMPOSE_PROJECT_NAME="$project" "$deploy_dir/backup.sh" "$@"
}

restore() {
  ENV_FILE="$work/.env" COMPOSE_PROJECT_NAME="$project" "$deploy_dir/restore.sh" "$@"
}

# The stack, with the Documents bucket on its network so the app reaches it.
start_stack() {
  compose up -d --wait --wait-timeout 180 app >"$work/up.log" 2>&1 ||
    { tail -5 "$work/up.log" >&2; fail "app and postgres did not become healthy"; }
  docker network connect "${project}_internal" "$docstore_name" ||
    fail "could not connect the Documents bucket to the stack's network"
}

stop_stack() {
  docker network disconnect "${project}_internal" "$docstore_name" >/dev/null 2>&1 || true
  compose down --volumes >/dev/null 2>&1
}

# The stack needs its fixed subnet: say what holds it, rather than fail later in `compose up`.
# shellcheck source=scripts/lib/stack-subnet.sh
. "$(dirname "$0")/lib/stack-subnet.sh"
stack_subnet_free "$deploy_dir" || { echo "FAIL: the stack's subnet is taken" >&2; exit 1; }

echo "starting SFTP target, Documents bucket and stack ($project, image tag $tag)"
start_target
start_docstore
write_rclone_conf
write_env
start_stack

psql_value "CREATE TABLE backup_test_marker (note text); INSERT INTO backup_test_marker VALUES ('kept');" >/dev/null ||
  fail "could not write a marker row"
migrations="$(psql_value "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM flyway_schema_history")"

# Pruning: a dump older than BACKUP_RETENTION_DAYS goes, a recent one and unrelated files stay.
recent="family-$(date -u +%Y%m%dT%H%M%SZ | sed 's/T.*/T000000Z/').dump"
target_put_dump first family-20200101T033000Z.dump >/dev/null 2>&1 || fail "could not put an old dump on the target"
target_put_dump first "$recent" >/dev/null 2>&1 || fail "could not put a recent dump on the target"
target_put_plain first notes.txt

backup >"$work/backup.log" 2>&1 || { cat "$work/backup.log" >&2; fail "backup.sh exited non-zero"; }
first="$(target_ls first)"
new_dump="$(echo "$first" | sed -n 's/\.bin$//p' | grep -E '^family-[0-9]{8}T[0-9]{6}Z\.dump$' | grep -vx "$recent" | grep -v '^family-2020' || true)"
[ -n "$new_dump" ] || { cat "$work/backup.log" >&2; fail "no new dump on the first target (has: $first)"; }
target_ls second | grep -x "$new_dump.bin" >/dev/null || fail "no $new_dump on the second target"
echo "ok   backup uploads the dump to every target in BACKUP_REMOTES ($new_dump)"
[ "$(docker exec "$target_name" head -c 5 "/home/backup/first/$new_dump.bin")" != PGDMP ] ||
  fail "the dump on the target is not encrypted"
if docker exec "$target_name" grep -q backup_test_marker "/home/backup/first/$new_dump.bin"; then
  fail "the dump on the target contains plain text"
fi
echo "ok   dumps on the targets are encrypted"
echo "$first" | grep -x family-20200101T033000Z.dump.bin >/dev/null && fail "old dump was not pruned"
echo "$first" | grep -x "$recent.bin" >/dev/null || fail "recent dump was pruned"
echo "$first" | grep -x notes.txt >/dev/null || fail "unrelated file was pruned"
echo "ok   backup prunes dumps older than BACKUP_RETENTION_DAYS, keeps the rest"

# Failure: an unreachable target makes the backup exit non-zero with a log line naming it, and the
# other targets still get the dump.
if BACKUP_REMOTES="broken:first target:third" backup >"$work/fail.log" 2>&1; then
  fail "backup.sh exited 0 with an unreachable target"
fi
grep -q 'backup failed: broken:first' "$work/fail.log" ||
  { cat "$work/fail.log" >&2; fail "no 'backup failed: broken:first' log line"; }
target_ls third | grep -E '^family-[0-9]{8}T[0-9]{6}Z\.dump\.bin$' >/dev/null ||
  { cat "$work/fail.log" >&2; fail "the reachable target got no dump"; }
echo "ok   an unreachable target fails the backup, logged by name; the others still get the dump"

[ "$(backup --cron-entry)" = "30 3 * * * $deploy_dir/backup.sh >>$deploy_dir/backup.log 2>&1" ] ||
  fail "unexpected cron entry: $(backup --cron-entry)"
echo "ok   cron entry runs at BACKUP_TIME"

# Documents: the bucket is mirrored to BACKUP_DOCUMENTS_TARGET as it is: same keys, same bytes.
api login || fail "could not register the first Member"
doc_id="$(uuidgen | tr '[:upper:]' '[:lower:]')"
key="documents/$doc_id"
printf '%%PDF-1.4\n%% backup test %s\n%%%%EOF\n' "$doc_id" >"$work/doc.pdf"
status="$(api upload "$doc_id" doc.pdf)"
[ "$status" = 201 ] || fail "Document upload answered $status: $(cat "$work/upload.json")"
docstore_get "$key" "$work/source.bin" || fail "the Document's object is not in the bucket"
backup >"$work/docs.log" 2>&1 || { cat "$work/docs.log" >&2; fail "backup.sh exited non-zero"; }
docker exec "$target_name" cat "/home/backup/doc-copy/$key" >"$work/copy.bin" 2>/dev/null ||
  { cat "$work/docs.log" >&2; fail "no $key on the documents target"; }
cmp -s "$work/source.bin" "$work/copy.bin" || fail "the copy of $key differs from the bucket's object"
echo "ok   backup mirrors the Documents bucket to BACKUP_DOCUMENTS_TARGET: same keys, same bytes"

# A run with no new Documents changes nothing on the target: the copy is not written again.
copy_stat() {
  docker exec "$target_name" stat -c '%i %Y %Z' "/home/backup/doc-copy/$key"
}
before="$(copy_stat)"
sleep 1 # a rewrite would change the change time
backup >"$work/docs-again.log" 2>&1 || { cat "$work/docs-again.log" >&2; fail "second backup failed"; }
[ "$(copy_stat)" = "$before" ] ||
  { cat "$work/docs-again.log" >&2; fail "a run with no new Documents rewrote $key"; }
echo "ok   a run with no new Documents leaves the documents target as it is"

# The steps fail apart: a broken Documents source fails the run, logged by name, and the dump still
# goes out; a broken database target fails the run, and the Documents still go out.
if BACKUP_DOCUMENTS_SOURCE=broken:nowhere BACKUP_REMOTES=target:fourth backup >"$work/docs-fail.log" 2>&1; then
  fail "backup.sh exited 0 with an unreachable Documents source"
fi
grep 'backup failed: documents' "$work/docs-fail.log" >/dev/null ||
  { cat "$work/docs-fail.log" >&2; fail "no 'backup failed: documents' log line"; }
target_ls fourth | grep -E '^family-[0-9]{8}T[0-9]{6}Z\.dump\.bin$' >/dev/null ||
  { cat "$work/docs-fail.log" >&2; fail "a failing Documents step stopped the database backup"; }
if BACKUP_REMOTES=broken:first BACKUP_DOCUMENTS_TARGET=target:doc-copy-2 backup >"$work/db-fail.log" 2>&1; then
  fail "backup.sh exited 0 with an unreachable database target"
fi
grep 'backup failed: broken:first' "$work/db-fail.log" >/dev/null ||
  { cat "$work/db-fail.log" >&2; fail "no 'backup failed: broken:first' log line"; }
docker exec "$target_name" test -f "/home/backup/doc-copy-2/$key" ||
  { cat "$work/db-fail.log" >&2; fail "a failing database target stopped the Documents step"; }
echo "ok   the database and Documents steps fail apart, each logged by name"

# Restore: the object is lost from the bucket, the app shows the Document as unavailable; restoring
# it from the target (one file, then the whole bucket) makes it open again, the same file.
lose_object() {
  docstore_rm
  status="$(api file "$doc_id" opened.pdf)"
  [ "$status" != 200 ] || fail "the Document still opens without its object"
}
opens() {
  status="$(api file "$doc_id" opened.pdf)"
  [ "$status" = 200 ] || fail "the restored Document answered $status"
  cmp -s "$work/doc.pdf" "$work/opened.pdf" || fail "the restored Document is not the uploaded file"
}
lose_object
restore --documents "$doc_id" >"$work/doc-restore.log" 2>&1 ||
  { cat "$work/doc-restore.log" >&2; fail "restore --documents <id> failed"; }
opens
echo "ok   restore --documents <id> brings one Document's file back; it opens in the app"
lose_object
restore --documents >"$work/bucket-restore.log" 2>&1 ||
  { cat "$work/bucket-restore.log" >&2; fail "restore --documents failed"; }
opens
echo "ok   restore --documents brings the whole bucket back"
if restore --documents not-a-document-id >"$work/bad-id.log" 2>&1; then
  fail "restore --documents took a malformed id"
fi
grep 'not a Document id' "$work/bad-id.log" >/dev/null ||
  { cat "$work/bad-id.log" >&2; fail "restore --documents did not say the id is malformed"; }
echo "ok   restore --documents refuses a malformed id"

# Mirror: an object gone from the bucket goes from the target on the next run (B2 hides it, and the
# lifecycle rule deletes it 30 days later: bucket configuration, deployment.md).
docstore_rm
backup >"$work/docs-gone.log" 2>&1 || { cat "$work/docs-gone.log" >&2; fail "backup failed"; }
if docker exec "$target_name" test -e "/home/backup/doc-copy/$key"; then
  fail "an object deleted from the bucket is still on the documents target"
fi
echo "ok   an object deleted from the bucket leaves the documents target on the next run"

listed="$(restore --list)" || fail "restore --list failed"
echo "$listed" | grep -x "target:first $new_dump" >/dev/null ||
  fail "restore --list does not show $new_dump on target:first (got: $listed)"
echo "$listed" | grep -x "target:second $new_dump" >/dev/null ||
  fail "restore --list does not show $new_dump on target:second (got: $listed)"
echo "ok   restore --list shows the dumps on every target"

# The wrong passphrase can't read a dump.
if BACKUP_PASSPHRASE=wrong restore --scratch family_wrong_passphrase "$new_dump" >"$work/wrong.log" 2>&1; then
  fail "restore succeeded with the wrong BACKUP_PASSPHRASE"
fi
echo "ok   restore fails with the wrong BACKUP_PASSPHRASE"

# Restore into a scratch database leaves the live one alone; --from picks the target.
restore --from target:second --scratch family_restore_check "$new_dump" >"$work/scratch.log" 2>&1 ||
  { cat "$work/scratch.log" >&2; fail "restore into a scratch database failed"; }
grep -q "downloading $new_dump from target:second" "$work/scratch.log" ||
  { cat "$work/scratch.log" >&2; fail "restore --from did not download from target:second"; }
[ "$(psql_value 'SELECT note FROM backup_test_marker' family_restore_check)" = "kept" ] ||
  fail "scratch database lacks the backed-up data"
echo "ok   restore into a scratch database, from the target named with --from"

# Wipe: lose the database volume entirely, as if the server were rebuilt.
stop_stack || fail "compose down failed"
start_stack
[ -z "$(psql_value "SELECT to_regclass('backup_test_marker')")" ] || fail "database was not wiped"

# Overwriting the live database asks first; anything but the database name aborts.
if echo no | restore "$new_dump" >"$work/abort.log" 2>&1; then
  fail "restore went ahead without confirmation"
fi
grep -q 'not confirmed' "$work/abort.log" || { cat "$work/abort.log" >&2; fail "restore did not abort for lack of confirmation"; }
[ -z "$(psql_value "SELECT to_regclass('backup_test_marker')")" ] || fail "aborted restore changed the database"
echo "ok   restore asks for confirmation before overwriting the live database"

echo family | restore "$new_dump" >"$work/restore.log" 2>&1 ||
  { cat "$work/restore.log" >&2; fail "restore into the live database failed"; }
[ "$(psql_value 'SELECT note FROM backup_test_marker')" = "kept" ] || fail "data is not back after restore"
[ "$(psql_value "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM flyway_schema_history")" = "$migrations" ] ||
  fail "Flyway history differs after restore"
compose up -d --wait --wait-timeout 180 app >/dev/null 2>&1 || fail "app is not healthy after restore"
echo "ok   wipe, restore: data is back and the app is healthy"

echo "backup/restore test passed"
