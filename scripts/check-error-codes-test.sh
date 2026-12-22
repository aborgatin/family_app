#!/usr/bin/env bash
# Self-test for scripts/check-error-codes.sh. Builds throwaway trees in a temp directory with the
# files the guard reads, so it never touches this checkout. Run from anywhere:
#
#   scripts/check-error-codes-test.sh
set -euo pipefail

guard="$(cd "$(dirname "$0")" && pwd)/check-error-codes.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0

# A tree whose server sends list.owner_only (built over two lines), auth.required, internal.error
# (SERVER_ONLY) and the field code `required`; the client maps all but internal.error, plus
# network.unavailable (CLIENT_ONLY). The error texts file has a text for every key.
new_tree() {
  local tree="$tmp/$1"
  mkdir -p "$tree/backend/src/main/java/app" "$tree/web/src/shared/api" "$tree/web/src/shared/sync" \
    "$tree/web/src/shared/i18n/locales"
  cat >"$tree/backend/src/main/java/app/ListService.java" <<'EOF'
class ListService {
  ApiException ownerOnly() {
    return new ApiException(
        HttpStatus.FORBIDDEN, "list.owner_only");
  }
  String page() { return "index.html"; }
}
EOF
  cat >"$tree/backend/src/main/java/app/Errors.java" <<'EOF'
class Errors {
  ApiException a() { return new ApiException(HttpStatus.UNAUTHORIZED, "auth.required"); }
  ApiException b() { return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "internal.error"); }
}
EOF
  cat >"$tree/backend/src/main/java/app/FieldErrors.java" <<'EOF'
class FieldErrors {
  public static final String REQUIRED = "required";
}
EOF
  cat >"$tree/web/src/shared/api/errorMessages.ts" <<'EOF'
const ERROR_KEYS = {
  'network.unavailable': 'errors.networkUnavailable',
  'auth.required': 'errors.authRequired',
};
const FIELD_ERROR_KEYS = {
  required: 'errors.field.required',
};
EOF
  cat >"$tree/web/src/shared/sync/saveRejection.ts" <<'EOF'
const REJECTION_KEYS = {
  'list.owner_only': 'sync.rejected.listOwnerOnly',
} as const;
EOF
  cat >"$tree/web/src/shared/i18n/locales/ru.errors.json" <<'EOF'
{
  "errors": { "networkUnavailable": "Нет связи", "authRequired": "Войдите", "field": { "required": "Нужно" } },
  "sync": { "rejected": { "listOwnerOnly": "Только владелец" } }
}
EOF
  echo "$tree"
}

expect() { # expect pass|fail <name> <tree>
  local want="$1" name="$2" tree="$3" out status=0
  out="$("$guard" "$tree" 2>&1)" || status=$?
  if { [[ "$want" == pass ]] && ((status == 0)); } || { [[ "$want" == fail ]] && ((status != 0)); }; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $want, exit $status"
    sed 's/^/     | /' <<<"$out"
    failures=$((failures + 1))
  fi
}

tree="$(new_tree mapped)"
expect pass "every code mapped (multi-line ApiException, file names ignored, SERVER_ONLY, CLIENT_ONLY)" "$tree"

tree="$(new_tree wrapped)"
cat >"$tree/web/src/shared/sync/saveRejection.ts" <<'EOF'
const REJECTION_KEYS = {
  'list.owner_only':
    'sync.rejected.listOwnerOnly',
} as const;
EOF
expect pass "a map entry Prettier wrapped onto two lines" "$tree"

tree="$(new_tree unmapped)"
cat >>"$tree/backend/src/main/java/app/Errors.java" <<'EOF'
class More { ApiException c() { return new ApiException(HttpStatus.FORBIDDEN, "list.kind_immutable"); } }
EOF
expect fail "a server code with no client message" "$tree"

tree="$(new_tree property-names)"
cat >"$tree/backend/src/main/java/app/SchedulerConfig.java" <<'EOF'
@ConditionalOnProperty(name = "app.scheduler.enabled", matchIfMissing = true)
@ConditionalOnProperty(
    name = "app.reminders.enabled",
    havingValue = "true")
@ConfigurationProperties("app.push")
class SchedulerConfig {}
EOF
expect pass "Spring property names in annotations are not codes" "$tree"

tree="$(new_tree field-names)"
cat >"$tree/backend/src/main/java/app/SubscriptionRequest.java" <<'EOF'
class SubscriptionRequest {
  void check(FieldErrors errors) {
    byte[] point = errors.requiredParsed("device.point", point, BASE64_URL::decode);
    String name = errors.optionalText("device.label", label, 100);
    errors.add(
        "device.secret", FieldErrors.REQUIRED);
    new FieldErrors().add("device.name", FieldErrors.REQUIRED).add("device.kind", FieldErrors.REQUIRED);
    throw FieldErrors.of("device.id", FieldErrors.REQUIRED);
  }
}
EOF
expect pass "dotted field names passed to FieldErrors are not codes" "$tree"

tree="$(new_tree field-name-code)"
cat >"$tree/backend/src/main/java/app/SubscriptionRequest.java" <<'EOF'
class SubscriptionRequest {
  void check(FieldErrors errors) { errors.add("device.secret", "secret.too_short"); }
}
EOF
expect fail "a dotted code passed to FieldErrors next to its field name" "$tree"

tree="$(new_tree field-name-elsewhere)"
cat >"$tree/backend/src/main/java/app/SubscriptionRequest.java" <<'EOF'
class SubscriptionRequest {
  void check(FieldErrors errors, Answers answers) {
    errors.add("device.secret", FieldErrors.REQUIRED);
    answers.add("device.gone", HttpStatus.GONE);
  }
}
EOF
expect fail "a dotted code passed to another object in a file that uses FieldErrors" "$tree"

tree="$(new_tree field-name-same-variable)"
cat >"$tree/backend/src/main/java/app/SubscriptionRequest.java" <<'EOF'
class SubscriptionRequest {
  void check(FieldErrors errors) { errors.add("device.secret", FieldErrors.REQUIRED); }
  Result gone(ToolErrors errors) { return errors.result("device.gone", Map.of()); }
}
EOF
expect fail "a dotted code passed to another type's variable named like the FieldErrors one" "$tree"

tree="$(new_tree unmapped-field)"
cat >"$tree/backend/src/main/java/app/FieldErrors.java" <<'EOF'
class FieldErrors {
  public static final String REQUIRED = "required";
  public static final String TOO_LONG = "too_long";
}
EOF
expect fail "a field code with no client message" "$tree"

tree="$(new_tree stale)"
cat >"$tree/web/src/shared/api/errorMessages.ts" <<'EOF'
const ERROR_KEYS = {
  'network.unavailable': 'errors.networkUnavailable',
  'auth.required': 'errors.authRequired',
  'child.deleted': 'errors.childDeleted',
};
const FIELD_ERROR_KEYS = {
  required: 'errors.field.required',
};
EOF
expect fail "a client code the server never sends" "$tree"

tree="$(new_tree no-text)"
cat >"$tree/web/src/shared/i18n/locales/ru.errors.json" <<'EOF'
{ "errors": { "networkUnavailable": "Нет связи", "authRequired": "Войдите", "field": { "required": "Нужно" } } }
EOF
echo '{ "sync": { "rejected": { "listOwnerOnly": "Только владелец" } } }' \
  >"$tree/web/src/shared/i18n/locales/ru.json"
expect fail "a mapped key whose text is in ru.json, not in ru.errors.json" "$tree"

tree="$(new_tree plural-text)"
cat >"$tree/web/src/shared/i18n/locales/ru.errors.json" <<'EOF'
{
  "errors": {
    "networkUnavailable": "Нет связи",
    "authRequired_one": "Через {{count}} минуту",
    "authRequired_other": "Через {{count}} минуты",
    "field": { "required": "Нужно" }
  },
  "sync": { "rejected": { "listOwnerOnly": "Только владелец" } }
}
EOF
expect fail "a mapped key with only plural forms, which the backend does not read" "$tree"

tree="$(new_tree mcp-registry)"
mkdir -p "$tree/backend/src/main/java/app/mcp/server" "$tree/backend/src/main/java/app/mcp/oauth"
cat >"$tree/backend/src/main/java/app/mcp/server/ToolErrors.java" <<'EOF2'
public final class ToolErrors {
  public static final String OWNER_ONLY = "list.owner_only";
}
EOF2
cat >"$tree/backend/src/main/java/app/mcp/oauth/Consent.java" <<'EOF2'
@ConditionalOnProperty(name = "mcp.prune.enabled")
class Consent {
  ApiException a() { return new ApiException(HttpStatus.FORBIDDEN, ToolErrors.OWNER_ONLY); }
  String generic() { return "errors.generic"; }
}
EOF2
expect pass "mcp codes from the registry; property names and MCP_NOT_CODES are no codes" "$tree"

cat >"$tree/backend/src/main/java/app/mcp/oauth/Consent.java" <<'EOF2'
class Consent {
  ApiException a() { return new ApiException(HttpStatus.FORBIDDEN, "list.owner_only"); }
}
EOF2
expect fail "a bare code string in the mcp module, outside ToolErrors" "$tree"

if ((failures > 0)); then
  echo "check-error-codes-test: $failures case(s) failed" >&2
  exit 1
fi
echo "check-error-codes-test: all cases passed"
