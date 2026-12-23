#!/usr/bin/env bash
# Deploy stack test (spec #5, Deployment): runs the production Compose stack from /deploy
# (app + PostgreSQL 18 + Caddy) with DOMAIN=localhost, so Caddy serves HTTPS with its local CA,
# and checks it over real HTTPS, then restarts it with `down && up` and checks data survived.
# Caddy is published on free host ports on 127.0.0.1 (a compose override for this test only), not
# on 80/443 as in production: a CI runner, or a local web server, may already hold those (#153).
# The optional downloader runs too, its image built here under the same tag.
# Used by the CI "image" job; runs locally too:
#
#   docker build -t ghcr.io/aborgatin/family_app:local . && scripts/deploy-stack-test.sh local
#
# The argument is the APP_IMAGE_TAG; the image must exist locally or on GHCR.
set -euo pipefail

tag="${1:?usage: $0 <app-image-tag>}"
deploy_dir="$(cd "$(dirname "$0")/../deploy" && pwd)"
work="$(mktemp -d)"
project="family-app-stack-test-$$"
# Set by start_stack from the host ports Docker picked, e.g. https://localhost:55001.
base=""
http_base=""
https_port=""

downloader_key="stack-test-downloader-key-$RANDOM$RANDOM$RANDOM$RANDOM"

cat >"$work/.env" <<EOF
DOMAIN=localhost
ACME_EMAIL=ops@example.com
APP_IMAGE_TAG=$tag
POSTGRES_DB=family
POSTGRES_USER=family
POSTGRES_PASSWORD=stack-test
TZ=Europe/Berlin
# Low per-IP limit so check_login_limits_see_the_client_ip trips it quickly.
LOGIN_LIMIT_PER_IP=3
LOGIN_LIMIT_PER_EMAIL=100
# No other sites: the real ones would ask Let's Encrypt for their certificates.
SITES_DIR=$work/sites
DOWNLOADER_SERVER_KEY=$downloader_key
EOF
mkdir -p "$work/sites" "$work/ca"
# In a container `localhost` is the container itself, so the downloader reaches the app by another
# name, as it reaches it by DOMAIN in production.
cat >"$work/sites/downloader.caddy" <<'EOF'
family.test {
	tls internal
	reverse_proxy app:8080
}
EOF
cat "$(dirname "$0")/lib/dev-secrets.env" >>"$work/.env"

# Replaces Caddy's production ports with free ones Docker picks. HTTP/3 (443/udp) is not tested.
cat >"$work/ports.yml" <<'EOF'
services:
  caddy:
    ports: !override
      - "127.0.0.1::80"
      - "127.0.0.1::443"
    networks:
      public:
        aliases: [family.test]
  downloader:
    environment:
      DOWNLOADER_APP_URL: https://family.test
      SSL_CERT_FILE: /ca/root.crt
    volumes:
      - ${STACK_TEST_CA}:/ca:ro
EOF
export STACK_TEST_CA="$work/ca"

compose() {
  docker compose --project-name "$project" --project-directory "$deploy_dir" \
    --env-file "$work/.env" -f "$deploy_dir/docker-compose.yml" -f "$work/ports.yml" "$@"
}

cleanup() {
  compose --profile downloader down --volumes --remove-orphans >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

fail() {
  echo "FAIL: $*" >&2
  echo "--- compose logs ---" >&2
  compose logs --no-color --tail 100 >&2 || true
  # Again after the logs, so the last lines of the output say what failed.
  echo "FAIL: $*" >&2
  exit 1
}

# The host port Docker published Caddy's container port on, e.g. 55001.
caddy_host_port() {
  local address
  address="$(compose port caddy "$1")" || fail "Caddy does not publish port $1"
  echo "${address##*:}"
}

# Docker picks new host ports on every start.
start_stack() {
  compose up -d --wait --wait-timeout 180 || fail "stack did not become healthy"
  https_port="$(caddy_host_port 443)"
  base="https://localhost:$https_port"
  http_base="http://localhost:$(caddy_host_port 80)"
  echo "Caddy at $base and $http_base"
}

psql_value() {
  compose exec -T postgres psql -U family -d family -tAc "$1"
}

# s_client exits non-zero on some OpenSSL/LibreSSL versions even after printing the certificate.
cert_fingerprint() {
  {
    openssl s_client -connect "127.0.0.1:$https_port" -servername localhost </dev/null 2>/dev/null ||
      true
  } |
    openssl x509 -noout -fingerprint -sha256 || fail "could not read Caddy's certificate"
}

# Caddy may need a moment to issue the local certificate after the containers are healthy.
wait_for_https() {
  local health=""
  for _ in $(seq 1 30); do
    health="$(curl -ksS "$base/actuator/health" 2>/dev/null || true)"
    case "$health" in *'"status":"UP"'*) return 0 ;; esac
    sleep 2
  done
  fail "$base/actuator/health never reported UP (last: ${health:-no response})"
}

check_https_health() {
  wait_for_https
  echo "ok   app reachable over HTTPS through Caddy"
}

check_http_redirects_to_https() {
  local location
  location="$(curl -sS -o /dev/null -w '%{redirect_url}' "$http_base/")"
  case "$location" in
    https://localhost/*) echo "ok   HTTP redirects to HTTPS" ;;
    *) fail "HTTP did not redirect to HTTPS (got '${location}')" ;;
  esac
}

# Exactly one header, from Caddy (#182): the bundle, the API and the OAuth server's metadata.
check_hsts() {
  local path headers count
  for path in / /api/auth/session /.well-known/oauth-authorization-server; do
    headers="$(curl -ksSI "$base$path")"
    count="$(grep -ci '^strict-transport-security: max-age=' <<<"$headers" || true)"
    [ "$count" = 1 ] || fail "$path: $count Strict-Transport-Security headers, expected 1"
  done
  echo "ok   one HSTS header, from Caddy"
}

# Checked on the bundle's script: Caddy leaves responses under 512 bytes uncompressed. Headers are
# captured before grepping: `curl | grep -q` fails under pipefail when grep exits on the first match
# while curl is still writing (curl exit 23).
check_compression() {
  local encoding script headers
  script="$(curl -ksS "$base/" | grep -o 'src="/assets/[^"]*\.js"' | sed -n 1p | cut -d'"' -f2)"
  [ -n "$script" ] || fail "index.html references no /assets/*.js script"
  for encoding in gzip zstd; do
    headers="$(curl -ksS -o /dev/null -D - -H "Accept-Encoding: $encoding" "$base$script")"
    grep -qi "^content-encoding: $encoding" <<<"$headers" ||
      fail "response not compressed with $encoding"
  done
  echo "ok   responses compressed with gzip and zstd"
}

check_only_caddy_publishes_ports() {
  local service published
  for service in app postgres; do
    published="$(docker ps --filter "label=com.docker.compose.project=$project" \
      --filter "label=com.docker.compose.service=$service" --format '{{.Ports}}')"
    case "$published" in
      *'->'*) fail "$service publishes a port: $published" ;;
    esac
  done
  echo "ok   only Caddy publishes ports"
}

# One failed login through Caddy; prints the HTTP status. Extra arguments go to the login curl
# (e.g. a spoofed header). Each call is a new browser: fresh cookies and CSRF token.
failed_login_status() {
  local jar token
  jar="$(mktemp "$work/cookies.XXXXXX")"
  curl -ksS -c "$jar" -o /dev/null "$base/api/auth/session" || fail "GET /api/auth/session failed"
  token="$(awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar")"
  [ -n "$token" ] || fail "no XSRF-TOKEN cookie from /api/auth/session"
  curl -ksS -b "$jar" -o /dev/null -w '%{http_code}' -X POST "$base/api/auth/login" \
    -H "X-XSRF-TOKEN: $token" -H 'Content-Type: application/json' "$@" \
    --data "{\"email\":\"nobody-$RANDOM@example.com\",\"password\":\"wrong-password\"}"
}

# Login limits count per client IP (spec #5), so behind Caddy the app must see each client's own
# address, not Caddy's, and must not let a client pick its address with X-Forwarded-For.
check_login_limits_see_the_client_ip() {
  local i status
  for i in 1 2 3; do
    status="$(failed_login_status)"
    [ "$status" = 401 ] || fail "failed login $i answered $status, expected 401"
  done
  status="$(failed_login_status)"
  [ "$status" = 429 ] || fail "login after 3 failures from one IP answered $status, expected 429"
  status="$(failed_login_status -H 'X-Forwarded-For: 198.51.100.23')"
  [ "$status" = 429 ] || fail "a spoofed X-Forwarded-For escaped the per-IP limit ($status)"

  # A second client with another address, also going through Caddy: if the app saw Caddy's
  # address for every request, this client would share the host's exhausted limit.
  status="$(docker run --rm --network "${project}_internal" --entrypoint sh \
    curlimages/curl:8.11.1 -c '
      set -e
      curl -ksS --resolve localhost:443:172.28.14.10 -c /tmp/jar -o /dev/null \
        https://localhost/api/auth/session
      token="$(awk "\$6 == \"XSRF-TOKEN\" { print \$7 }" /tmp/jar)"
      curl -ksS --resolve localhost:443:172.28.14.10 -b /tmp/jar -o /dev/null -w "%{http_code}" \
        -X POST https://localhost/api/auth/login -H "X-XSRF-TOKEN: $token" \
        -H "Content-Type: application/json" \
        --data "{\"email\":\"nobody@example.com\",\"password\":\"wrong-password\"}"
    ')" || fail "second client could not reach the app through Caddy"
  [ "$status" = 401 ] ||
    fail "a client on another IP got $status, expected 401: the app does not see real client IPs"
  echo "ok   login limits see the real client IP behind Caddy"
}

# The operator's password reset command, run the documented way next to the live app: it prints a
# link on DOMAIN that works through Caddy, and fails clearly for an unknown email.
check_password_reset_command() {
  local jar token output link status
  jar="$(mktemp "$work/cookies.XXXXXX")"
  curl -ksS -c "$jar" -o /dev/null "$base/api/auth/session" || fail "GET /api/auth/session failed"
  token="$(awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar")"
  status="$(curl -ksS -b "$jar" -o /dev/null -w '%{http_code}' -X POST "$base/api/auth/bootstrap" \
    -H "X-XSRF-TOKEN: $token" -H 'Content-Type: application/json' \
    --data '{"email":"anna@example.com","password":"secret123","displayName":"Anna","grammaticalGender":"FEMININE"}')"
  [ "$status" = 201 ] || fail "bootstrap answered $status, expected 201"

  output="$(compose run --rm -T app reset-password anna@example.com 2>&1)" ||
    fail "reset-password failed: $output"
  link="$(printf '%s\n' "$output" | grep -o 'https://localhost/reset-password/[A-Za-z0-9_-]*' || true)"
  [ -n "$link" ] || fail "reset-password printed no link: $output"
  status="$(curl -ksS -o /dev/null -w '%{http_code}' "$base/api/password-resets/by-token/${link##*/}")"
  [ "$status" = 200 ] || fail "the printed reset link answered $status, expected 200"

  if output="$(compose run --rm -T app reset-password nobody@example.com 2>&1)"; then
    fail "reset-password succeeded for an unknown email: $output"
  fi
  case "$output" in
    *"No Member has the email nobody@example.com"*) ;;
    *) fail "reset-password gave no clear message for an unknown email: $output" ;;
  esac
  echo "ok   reset-password command prints a working link and refuses unknown emails"
}

# Production keeps Document files in the bucket (ADR-0010), never in a folder inside the container,
# which DOCUMENTS_FOLDER would select (deployment.md "Document files").
check_documents_in_the_bucket() {
  local logs
  logs="$(compose logs --no-color app)"
  grep -q 'Files are stored in the bucket' <<<"$logs" ||
    fail "the app does not store Document files in the bucket"
  grep -q 'Videos are stored in the bucket dev-videos' <<<"$logs" ||
    fail "the app does not store Links' videos in their own bucket"
  echo "ok   Document files and videos go to their buckets"
}

# The downloader (#268), started on the running stack as an operator does: with its key it gets a job
# through Caddy and ends it; it reaches neither the database nor the app but by the public address.
# The job's address is of no site yt-dlp knows, so nothing outside is called.
check_downloader() {
  local link state status host
  [ -z "$(compose ps -q downloader)" ] || fail "the downloader runs without its profile"
  compose cp caddy:/data/caddy/pki/authorities/local/root.crt "$work/ca/root.crt" >/dev/null 2>&1 ||
    fail "could not copy the certificate of Caddy's local CA"
  chmod -R a+rX "$work"
  link="0b5e55ed-0000-4000-8000-000000000001"
  psql_value "
    INSERT INTO link (id, folder_id, creator_id, address, created_at, video_state)
    SELECT '$link', f.id, f.owner_id, 'https://family.test/no-video', now(), 'CHECKING'
    FROM folder f LIMIT 1;
    INSERT INTO video_download (link_id, address, any_length, wanted_at)
    VALUES ('$link', 'https://family.test/no-video', false, now());" >/dev/null ||
    fail "could not write a job for the downloader"
  compose --profile downloader up -d --no-recreate downloader >/dev/null 2>&1 ||
    fail "the downloader did not start"
  state=""
  for _ in $(seq 1 30); do
    state="$(psql_value "SELECT video_state FROM link WHERE id = '$link'")"
    [ "$state" = NOT_VIDEO ] && break
    sleep 2
  done
  [ "$state" = NOT_VIDEO ] || fail "the downloader did not end its job (state: ${state:-none})"
  echo "ok   the downloader takes a job over HTTPS and ends it"

  for host in postgres:5432 app:8080 "$(container_ip postgres):5432" "$(container_ip app):8080"; do
    if compose exec -T downloader python -c '
import socket, sys
host, port = sys.argv[1].rsplit(":", 1)
socket.create_connection((host, int(port)), 3)' "$host" >/dev/null 2>&1; then
      fail "the downloader reaches $host"
    fi
  done
  compose exec -T downloader python -c '
import socket
socket.create_connection(("family.test", 443), 3)' || fail "the downloader does not reach Caddy"
  echo "ok   the downloader reaches neither the database nor the app, only Caddy"

  status="$(curl -ksS -o /dev/null -w '%{http_code}' -X POST "$base/api/downloader/jobs" \
    -H "Authorization: Bearer wrong-$downloader_key")"
  [ "$status" = 401 ] || fail "a wrong downloader key answered $status, expected 401"
  if compose --profile downloader logs --no-color | grep -c -e "$downloader_key" -e no-video >"$work/said"; then
    fail "the downloader's key or a job's address is in the logs"
  fi
  compose --profile downloader rm -sf downloader >/dev/null 2>&1 || fail "the downloader did not stop"
  echo "ok   the downloader's key and addresses are in no log"
}

container_ip() {
  docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}' "$(compose ps -q "$1")" |
    awk '{ print $1 }'
}

# An Assistant's upload URL (#180) holds its secret in the path: neither Caddy nor the app may log
# it. A PUT the app answers (410: no such upload) is in no log; then, with the app stopped, Caddy's
# error log (502) names the request with its path redacted. Stops the app: run it last.
check_upload_path_not_logged() {
  local token status logs
  token="stack-test-$RANDOM$RANDOM$RANDOM"
  status="$(curl -ksS -o /dev/null -w '%{http_code}' -T "$deploy_dir/Caddyfile" \
    "$base/api/assistants/uploads/$token")"
  [ "$status" = "410" ] || fail "an unknown upload URL answered $status, expected 410"
  compose stop app >/dev/null 2>&1 || fail "compose stop app failed"
  status="$(curl -ksS -o /dev/null -w '%{http_code}' -T "$deploy_dir/Caddyfile" \
    "$base/api/assistants/uploads/$token")"
  [ "$status" = "502" ] || fail "an upload with the app stopped answered $status, expected 502"
  sleep 1
  logs="$(compose logs --no-color caddy app)"
  if grep -q "$token" <<<"$logs"; then
    fail "an upload URL's token is in the logs"
  fi
  grep -q '/api/assistants/uploads/(redacted)' <<<"$logs" ||
    fail "Caddy's error log has no redacted upload request"
  echo "ok   upload URLs are in no log"
}

# The stack needs its fixed subnet: say what holds it, rather than fail later in `compose up`.
# shellcheck source=scripts/lib/stack-subnet.sh
. "$(dirname "$0")/lib/stack-subnet.sh"
stack_subnet_free "$deploy_dir" || { echo "FAIL: the stack's subnet is taken" >&2; exit 1; }

docker build --quiet -t "ghcr.io/aborgatin/family_app-downloader:$tag" "$deploy_dir/../downloader" >/dev/null ||
  { echo "FAIL: the downloader's image did not build" >&2; exit 1; }

echo "starting stack ($project, image tag $tag)"
start_stack
check_https_health
check_http_redirects_to_https
check_hsts
check_compression
check_only_caddy_publishes_ports
check_login_limits_see_the_client_ip
check_password_reset_command
check_documents_in_the_bucket
check_downloader

psql_value "CREATE TABLE stack_test_marker (note text); INSERT INTO stack_test_marker VALUES ('kept');" >/dev/null ||
  fail "could not write a marker row"
fingerprint_before="$(cert_fingerprint)"

echo "restarting stack with down && up"
compose down || fail "compose down failed"
start_stack
wait_for_https

[ "$(psql_value 'SELECT note FROM stack_test_marker')" = "kept" ] || fail "database data lost across down && up"
echo "ok   database data survives down && up"
[ "$(cert_fingerprint)" = "$fingerprint_before" ] || fail "Caddy certificate changed across down && up"
echo "ok   Caddy certificate survives down && up"
check_upload_path_not_logged

echo "deploy stack test passed"
