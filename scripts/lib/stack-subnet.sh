# The production stack's fixed subnet, sourced by the tests that start it (deploy-stack-test.sh,
# backup-restore-test.sh). deploy/docker-compose.yml pins its network's subnet, since the app trusts
# Caddy's fixed address on it (TRUSTED_PROXIES), so only one such stack fits on a Docker at a time:
# a stack left behind, or another worktree's test, makes `compose up` fail with "Pool overlaps".
#
#   stack_subnet_free <deploy dir>   fails, naming the network that holds the subnet and how to free it

stack_subnet_free() {
  local subnet network project running
  subnet="$(sed -n 's/^ *- subnet: *//p' "$1/docker-compose.yml")"
  [ -n "$subnet" ] || return 0
  network="$(docker network ls -q | xargs docker network inspect \
    -f '{{.Name}} {{range .IPAM.Config}}{{.Subnet}} {{end}}' 2>/dev/null |
    awk -v subnet="$subnet" '{ for (i = 2; i <= NF; i++) if ($i == subnet) print $1 }' | sed -n 1p)"
  [ -n "$network" ] || return 0
  project="$(docker network inspect -f '{{index .Labels "com.docker.compose.project"}}' "$network")"
  running="$(docker ps -q --filter "network=$network" | awk 'END { print NR }')"
  echo "The Docker network $network (Compose project ${project:-none}, $running containers running)" \
    "holds $subnet, which deploy/docker-compose.yml needs." >&2
  if [ "$running" -gt 0 ]; then
    echo "If it is another worktree's test, wait for it to finish." >&2
  fi
  if [ -n "$project" ]; then
    echo "A stack left behind: remove it with  docker compose -p $project down  (its volumes stay)." >&2
  else
    echo "Remove it with  docker network rm $network" >&2
  fi
  return 1
}
