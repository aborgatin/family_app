#!/usr/bin/env bash
# Error-code guard (CODING_STANDARDS I3): every error code the server can send has a message in the
# web client, and the client maps no code the server no longer sends. Fails when
#   - a code in backend/src/main has no line in the client's maps: ERROR_KEYS / FIELD_ERROR_KEYS
#     (web/src/shared/api/errorMessages.ts) or REJECTION_KEYS (web/src/shared/sync/saveRejection.ts),
#     and isn't in SERVER_ONLY or MCP_NOT_CODES below, or
#   - a client map has a code the server never sends and that isn't in CLIENT_ONLY below, or
#   - a key the client's maps name has no text in web/src/shared/i18n/locales/ru.errors.json, the one
#     text file the backend reads too (WebErrorMessages): in ru.json the web would show it, but an
#     Assistant would get no message, or
#   - a code in the mcp module (any folder named mcp under backend/src/main/java) is written as a bare
#     string outside its one registry, ToolErrors.java, unless it is in MCP_NOT_CODES below.
# Server codes are the dotted string literals in backend/src/main ("list.owner_only", wherever the
# ApiException is built; dotted_literals below lists what it skips) plus the field codes
# declared in FieldErrors.java ("required", ...).
# Runs in CI (job `migrations`) and in scripts/check.sh, from any directory:
#
#   scripts/check-error-codes.sh          # this checkout
#   scripts/check-error-codes.sh <root>   # another tree laid out the same way (the self-test)
#
# Self-test: scripts/check-error-codes-test.sh
set -euo pipefail
export LC_ALL=C # sort and comm agree on order on macOS and Linux

root="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
main="$root/backend/src/main"
maps=("$root/web/src/shared/api/errorMessages.ts" "$root/web/src/shared/sync/saveRejection.ts")
texts="$root/web/src/shared/i18n/locales/ru.errors.json"

# Codes the server sends that rightly show the generic message: a client bug or a server fault the
# Member can do nothing about. One per line: code, then the reason.
SERVER_ONLY="
internal.error       server fault: the generic message is all the Member can use
request.invalid      malformed request: a client bug, not something the Member can fix
method.not_allowed   wrong HTTP method: a client bug
sync.table_unknown   push to an unknown table: a client bug
medical.scope_required  an MCP tool result for an Assistant, never an answer the web app gets
mcp.rate_limited     an MCP tool result for an Assistant (its message is in mcp.server.ToolErrors)
item.not_found       an MCP tool result for an Assistant (update_item of an unknown Item; mcp.server.ToolErrors)
goals.disabled       an MCP tool result for an Assistant (its message is in mcp.server.ToolErrors)
goal.not_number      an MCP tool result for an Assistant (set_goal_value; its message is in mcp.server.ToolErrors)
document.unreadable  an MCP tool result for an Assistant (get_document of a broken or locked PDF; mcp.server.ToolErrors)
medical.medicine_not_found  an MCP tool result for an Assistant (log_dose naming no Medicine or several; mcp.server.ToolErrors)
idea.not_found       an MCP tool result for an Assistant (an Idea that is not there or deleted; mcp.server.ToolErrors)
lessons.lesson_not_found  an MCP tool result for an Assistant (change_lesson of a Lesson the Course doesn't have; mcp.server.ToolErrors)
lessons.course_finished  an MCP tool result for an Assistant (add_lesson to a finished Course; mcp.server.ToolErrors)
assistant_import.not_found  an MCP tool result for an Assistant (undo_import of an import that is not theirs; mcp.server.ToolErrors)
assistant_import.expired  an MCP tool result for an Assistant (undo_import after 7 days; mcp.server.ToolErrors)
assistant_upload.gone  the 410 of an Assistant's used or expired upload URL (curl -T), never an answer the web app gets
shortcut_key.invalid        an answer to the iOS Shortcut only, with its text (links.shortcut.ShortcutMessages)
shortcut.rate_limited       an answer to the iOS Shortcut only (ShortcutMessages)
shortcut.no_folders         an answer to the iOS Shortcut only (ShortcutMessages)
shortcut.folder_gone        an answer to the iOS Shortcut only (ShortcutMessages)
shortcut.several_addresses  an answer to the iOS Shortcut only (ShortcutMessages)
downloader_key.invalid      an answer to the downloader only, the program in downloader/ (links.downloader)
downloader_job.gone         an answer to the downloader only: the job is no longer its (links.DownloaderController)
"

# Codes only the client produces (no server literal). Same format.
CLIENT_ONLY="
network.unavailable  the client's own code for a request that never reached the server
address.invalid      a Link's address refused in its field before it is saved (features/links/linkAddress.ts); the server's is link.address_invalid
"

# Dotted literals in the mcp module outside ToolErrors.java that are not error codes. The client-message
# check skips them too, anywhere in backend/src/main. Same format.
MCP_NOT_CODES="
errors.generic       the web's generic i18n key, which WebErrorMessages skips
"

# Mapped keys the backend finds no text for: only the web shows them. Same format, with the key.
WEB_ONLY_KEYS="
errors.authTooManyAttempts  plural forms (_one, _few…), which WebErrorMessages doesn't read; the login, never an Assistant's
"

codes_of() { awk 'NF { print $1 }' <<<"$1" | sort -u; }

# Dotted literals as `file<TAB>code`, minus file names ("index.html") and minus the Spring property
# names in @ConditionalOnProperty(...) and @ConfigurationProperties(...), and minus the field names
# given to FieldErrors: the first argument of its methods that take one (a new one goes into $call
# below), called on a variable declared `FieldErrors x` in the same file, on `new FieldErrors()` or on
# the class (`FieldErrors.of`), chained calls too. All of them even when wrapped.
dotted_literals() {
  find "$@" -name '*.java' -exec perl -0777 -ne '
    s/\@(?:ConditionalOnProperty|ConfigurationProperties)\s*\((?:[^()"]|"[^"]*")*\)//g;
    my $errors = join "|", "FieldErrors", "new\\s+FieldErrors\\s*\\(\\s*\\)",
      /\bFieldErrors\s+(\w+)\s*[=;,)]/g;
    my $call = qr/\s*\.\s*(?:add|has|of|choice|uuid|date|parsed|required[A-Z]\w*|optionalText)\s*\(/;
    1 while s/(\b(?:$errors)(?:$call[^()]*\))*$call\s*)"[^".]*\.[^"]*"/$1""/g;
    print "$ARGV\t$1\n" while /"([a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+)"/g' {} + |
    grep -vE '\.(html|js|css|json|sql|txt|png|jpg|svg|ico)$' || true
}

server_codes() {
  {
    dotted_literals "$main" | cut -f2
    # Field codes, dotted or not, declared in FieldErrors.
    find "$main" -name FieldErrors.java -exec \
      sed -nE 's/.*static final String [A-Z_]+ = "([a-z_.]+)";.*/\1/p' {} + || true
  } | sort -u
}

# Map entries `'list.owner_only': 'sync.rejected.listOwnerOnly',` or `required: 'errors.…',` as
# `code<TAB>key`, also when Prettier wraps the value onto the next line (\x27 is a single quote).
client_entries() {
  perl -0777 -ne 'print "$1\t$2\n" while /^[ \t]*\x27?([a-z][a-z0-9_.]*)\x27?:\s*\x27([A-Za-z0-9_.]+)\x27,?[ \t]*$/mg' \
    "${maps[@]}"
}

client_codes() { client_entries | cut -f1 | sort -u; }

# The dotted key of every text in the error texts file.
text_keys() {
  perl -MJSON::PP -0777 -ne '
    sub walk { my ($at, $node) = @_;
      if (ref $node) { walk($at eq "" ? $_ : "$at.$_", $node->{$_}) for keys %$node }
      else { print "$at\n" } }
    walk("", decode_json($_))' "$texts" | sort -u
}

server="$(server_codes)"
client="$(client_codes)"
failures=0

unmapped="$(comm -23 <(echo "$server") <(echo "$client") | comm -23 - <(codes_of "$SERVER_ONLY$MCP_NOT_CODES"))"
if [[ -n "$unmapped" ]]; then
  echo "check-error-codes: the server sends codes the web client has no message for (I3):" >&2
  sed 's/^/  /' <<<"$unmapped" >&2
  echo "  Add each to ERROR_KEYS / FIELD_ERROR_KEYS (shared/api/errorMessages.ts) or" >&2
  echo "  REJECTION_KEYS (shared/sync/saveRejection.ts) with an i18n key, or to SERVER_ONLY in" >&2
  echo "  $0 with the reason the generic message is right." >&2
  echo "  Not a code? A field name given to a FieldErrors method: add the method to \$call in" >&2
  echo "  dotted_literals. Another literal in the mcp module: add it to MCP_NOT_CODES." >&2
  failures=1
fi

stale="$(comm -13 <(echo "$server") <(echo "$client") | comm -23 - <(codes_of "$CLIENT_ONLY"))"
if [[ -n "$stale" ]]; then
  echo "check-error-codes: the web client maps codes the server never sends:" >&2
  sed 's/^/  /' <<<"$stale" >&2
  echo "  Remove the line (and its i18n key), or add the code to CLIENT_ONLY in $0." >&2
  failures=1
fi

keys_without_text="$(comm -23 <(client_entries | cut -f2 | sort -u) <(text_keys) |
  comm -23 - <(codes_of "$WEB_ONLY_KEYS"))"
if [[ -n "$keys_without_text" ]]; then
  echo "check-error-codes: the web client's maps name keys with no text in ${texts#"$root"/}:" >&2
  sed 's/^/  /' <<<"$keys_without_text" >&2
  echo "  Put the text there, not in ru.json: the backend reads it for the Assistants. Only plural forms, on a" >&2
  echo "  screen only the web has? Add the key to WEB_ONLY_KEYS in $0 with the reason." >&2
  failures=1
fi

mcp_dirs=()
while IFS= read -r dir; do mcp_dirs+=("$dir"); done < <(find "$main/java" -type d -name mcp)
if ((${#mcp_dirs[@]} > 0)); then
  bare="$(dotted_literals "${mcp_dirs[@]}" |
    awk -F'\t' -v not="$(codes_of "$MCP_NOT_CODES" | tr '\n' ' ')" '
      BEGIN { n = split(not, list, " "); for (i = 1; i <= n; i++) skip[list[i]] = 1 }
      $1 !~ /\/ToolErrors\.java$/ && !($2 in skip) { print "  " $1 ": \"" $2 "\"" }')"
  if [[ -n "$bare" ]]; then
    echo "check-error-codes: error codes in the mcp module written outside its registry, ToolErrors.java:" >&2
    sed "s|$root/||" <<<"$bare" >&2
    echo "  Declare each as a constant in ToolErrors and use that, or add a literal that is not a" >&2
    echo "  code to MCP_NOT_CODES in $0 with the reason." >&2
    failures=1
  fi
fi

((failures == 0)) && echo "check-error-codes: every server error code has a client message"
exit "$failures"
