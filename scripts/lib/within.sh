# within <seconds> <command...>: whether the command succeeds in that time, tried every 0.1 s.
# Sourced by the self-tests that wait for a background process.
within() {
  local end=$((SECONDS + $1))
  shift
  until "$@" 2>/dev/null; do
    ((SECONDS < end)) || return 1
    sleep 0.1
  done
}
