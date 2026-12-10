#!/usr/bin/env bash
# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Stonechat test rig. One command: `stonechat/testrig/rig.sh all`.
# See README.md in this folder.
#
#   all       prepare, up, checks, measure memory (3 points), down. What CI runs.
#   prepare   pull images, write configs and registration under .rig/
#   up        start homeserver, proxy and bridge, wait until they answer
#   checks    create a test user, log in to the test bridge, run the protocol checks
#   measure   print memory use of each container (argument: label of the measuring point)
#   report    print the findings and the memory table as markdown
#   logs      print the container logs
#   down      stop everything and delete the rig's volumes
#
# Environment:
#   RIG_HS_CONFIG   "default" (Tuwunel's own memory settings) or "low" (caches and pool turned down)
#   BRIDGE_IMAGE    use this bridge image instead of trying the published ones
#   TUWUNEL_IMAGE   use this homeserver image instead of the default candidates
#   RIG_BRIDGE_SOURCE  "build" (default: build dummybridge from source) or "published" (ghcr image, from 2024)
#   RIG_KEEP        set to 1 to leave the rig running after `all`
set -euo pipefail

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
RIG="$HERE/.rig"
RES="$RIG/results"
HS_CONFIG="${RIG_HS_CONFIG:-default}"
COMPOSE=(docker compose -f "$HERE/docker-compose.yml" --env-file "$RIG/env")
HS_URL="http://localhost:8008"
BRIDGE_URL="http://localhost:29320"

log() { printf '\n=== %s\n' "$*"; }

ctx() { # ctx key value: one line of run context, printed in the report
  mkdir -p "$RES"
  printf '%s\t%s\n' "$1" "$2" >> "$RES/context.tsv"
}

wait_http() { # wait_http url seconds
  local url=$1 deadline=$((SECONDS + $2))
  until curl -fsS -o /dev/null --max-time 5 "$url" 2>/dev/null; do
    if (( SECONDS > deadline )); then echo "Timed out waiting for $url" >&2; return 1; fi
    sleep 2
  done
}

# Pull the first candidate that works. For the bridge, a candidate also has to contain the binary.
pick_image() { # pick_image kind candidates...
  local kind=$1; shift
  local img
  for img in "$@"; do
    echo "Trying $kind image $img" >&2
    if docker pull -q "$img" >/dev/null 2>&1; then
      if [[ $kind == bridge ]] && ! docker run --rm --entrypoint /usr/bin/dummybridge "$img" --version >/dev/null 2>&1; then
        echo "  pulled, but it has no /usr/bin/dummybridge" >&2
        continue
      fi
      echo "$img"; return 0
    fi
    echo "  could not pull $img" >&2
  done
  return 1
}

build_bridge_from_source() {
  # Last resort: build beeper/dummybridge from source (the repository has no published licence;
  # we only build it here and never copy its code into this repository).
  mkdir -p "$RIG/src"
  rm -rf "$RIG/src/dummybridge"
  git clone --depth 1 https://github.com/beeper/dummybridge "$RIG/src/dummybridge" >&2
  git -C "$RIG/src/dummybridge" log -1 --format='%H %cs' >&2
  # M15: the cookie flows open pages on random.mau.fi, which CI cannot reach. Point them at the rig's own pages
  # (served by the proxy on 127.0.0.1:29330, see config/nginx.conf) and read the cookies on "localhost". Only the
  # rig's copy of the source is changed; nothing of it is kept in this repository or in the app.
  local login_go="$RIG/src/dummybridge/pkg/connector/login.go"
  sed -i -E \
    -e 's#https://random\.mau\.fi/dummy/pages/#http://localhost:29330/pages/#g' \
    -e 's#CookieDomain:([[:space:]]*)"random\.mau\.fi"#CookieDomain:\1"localhost"#g' \
    "$login_go"
  echo "--- patched cookie flows (M15):" >&2
  grep -nE 'localhost:29330|CookieDomain' "$login_go" >&2 || echo "  (nothing matched: the cookie flows still point at random.mau.fi)" >&2
  if ! docker build --progress=plain -f "$RIG/src/dummybridge/cmd/dummybridge/Dockerfile" -t rig-dummybridge:local "$RIG/src/dummybridge" > "$RIG/build-bridge.log" 2>&1; then
    tail -n 60 "$RIG/build-bridge.log" >&2
    return 1
  fi
  echo rig-dummybridge:local
}

cmd_prepare() {
  log "prepare (homeserver config: $HS_CONFIG)"
  rm -rf "$RIG"
  mkdir -p "$RIG/bridge" "$RIG/appservices" "$RES"

  local tw_img br_img
  if [[ -n "${TUWUNEL_IMAGE:-}" ]]; then
    tw_img=$TUWUNEL_IMAGE; docker pull -q "$tw_img" >/dev/null
  else
    # Pinned to the release the config names were checked against; fall back to what is published.
    tw_img=$(pick_image homeserver \
      ghcr.io/matrix-construct/tuwunel:v2.1.0 \
      docker.io/jevolk/tuwunel:v2.1.0 \
      ghcr.io/matrix-construct/tuwunel:latest \
      docker.io/jevolk/tuwunel:latest)
  fi
  local br_source="${RIG_BRIDGE_SOURCE:-build}" br_note=""
  if [[ -n "${BRIDGE_IMAGE:-}" ]]; then
    br_img=$BRIDGE_IMAGE; br_source="given"; docker pull -q "$br_img" >/dev/null 2>&1 || true
  elif [[ $br_source == build ]]; then
    # The published image is old (see the log of M02), so build the current source by default.
    if br_img=$(build_bridge_from_source); then
      br_note=$(git -C "$RIG/src/dummybridge" log -1 --format='commit %h, %cs')
    else
      echo "Building dummybridge failed, falling back to the published image" >&2
      br_source="published (build failed)"
      br_img=$(pick_image bridge ghcr.io/beeper/dummybridge:latest ghcr.io/beeper/dummybridge/go:latest)
    fi
  else
    br_source=published
    br_img=$(pick_image bridge ghcr.io/beeper/dummybridge:latest ghcr.io/beeper/dummybridge/go:latest)
  fi
  docker pull -q nginx:1.27-alpine >/dev/null
  echo "homeserver image: $tw_img"
  echo "bridge image:     $br_img"

  # Per-run secrets. They only exist in .rig/ (ignored by git) and in the runner's memory.
  {
    echo "TUWUNEL_IMAGE=$tw_img"
    echo "BRIDGE_IMAGE=$br_img"
    echo "RIG_REG_TOKEN=$(openssl rand -hex 16)"
  } > "$RIG/env"
  printf 'RIG_USER_PASSWORD=%s\n' "$(openssl rand -hex 12)" >> "$RIG/env"

  cp "$HERE/config/tuwunel.$HS_CONFIG.toml" "$RIG/tuwunel.toml"

  # Minimal bridge config. mautrix fills every other key from its own example config on start.
  cat > "$RIG/bridge/config.yaml" <<'YAML'
network:
    automation:
        portals:
            count: 3
            members: 1
            messages: 2
bridge:
    personal_filtering_spaces: true
    permissions:
        "example.org": user
homeserver:
    address: http://tuwunel:6167
    domain: example.org
    software: standard
appservice:
    address: http://bridge:29320
    public_address: http://localhost:29320
    hostname: 0.0.0.0
    port: 29320
    id: dummybridge
    bot:
        username: dummybridgebot
        displayname: Dummy bridge bot
database:
    type: sqlite3-fk-wal
    uri: file:/data/dummybridge.db?_txlock=immediate
provisioning:
    shared_secret: generate
    allow_matrix_auth: true
YAML

  # Generate the registration (also writes the generated tokens into the config), then hand the
  # files back to the runner user and give Tuwunel the registration.
  docker run --rm -v "$RIG/bridge:/data" "$br_img" /usr/bin/dummybridge -c /data/config.yaml -r /data/registration.yaml -g
  docker run --rm -v "$RIG/bridge:/data" --entrypoint sh "$br_img" -c "chown -R $(id -u):$(id -g) /data"
  cp "$RIG/bridge/registration.yaml" "$RIG/appservices/dummybridge.yaml"
  echo "--- registration (tokens hidden) ---"
  sed -E 's/(as_token|hs_token): .*/\1: <hidden>/' "$RIG/bridge/registration.yaml"

  ctx "Homeserver image" "$tw_img ($(docker image inspect -f '{{index .RepoDigests 0}}' "$tw_img" 2>/dev/null || echo 'no digest'))"
  ctx "Bridge image" "$br_img ($(docker image inspect -f '{{index .RepoDigests 0}}' "$br_img" 2>/dev/null || echo 'built locally, no digest'))"
  ctx "Bridge source" "$br_source${br_note:+, $br_note}"
  ctx "Bridge version" "$(docker run --rm --entrypoint /usr/bin/dummybridge "$br_img" --version 2>&1 | head -1)"
  ctx "Proxy image" "nginx:1.27-alpine"
  ctx "Homeserver config" "$HS_CONFIG"
  ctx "Bridge database" "sqlite3-fk-wal (inside the bridge container, no separate database server)"
  ctx "personal_filtering_spaces" "$(grep -m1 'personal_filtering_spaces' "$RIG/bridge/config.yaml" | awk '{print $2}')"
  ctx "Runner CPU cores" "$(nproc)"
  ctx "Runner memory" "$(awk '/MemTotal/ {printf "%.1f GiB", $2/1048576}' /proc/meminfo)"
  ctx "Runner OS" "$(. /etc/os-release 2>/dev/null && echo "$PRETTY_NAME"), kernel $(uname -r)"
  ctx "Docker" "$(docker version -f '{{.Server.Version}}' 2>/dev/null || echo unknown)"
}

cmd_up() {
  log "up"
  "${COMPOSE[@]}" up -d tuwunel proxy
  if ! wait_http "$HS_URL/_matrix/client/versions" 180; then
    "${COMPOSE[@]}" logs --no-color tuwunel | tail -n 80
    return 1
  fi
  # M15: the proxy also serves the cookie flows' sign-in pages.
  if ! wait_http "http://localhost:29330/pages/cookies.html" 30; then
    echo "the rig's sign-in pages do not answer" >&2
    "${COMPOSE[@]}" logs --no-color proxy | tail -n 40
    return 1
  fi
  echo "homeserver answers. Settings it reports for its pool and caches:"
  "${COMPOSE[@]}" logs --no-color tuwunel 2>&1 | grep -iE 'pool|worker|cache|rocksdb|warn' | head -n 20 || true
  ctx "Homeserver version" "$(curl -fsS --max-time 5 "$HS_URL/_tuwunel/server_version" 2>/dev/null | tr -d '\n' || echo 'not reported')"
  "${COMPOSE[@]}" up -d bridge
  if ! wait_http "$BRIDGE_URL/_matrix/mau/live" 120; then
    "${COMPOSE[@]}" logs --no-color bridge | tail -n 120
    "${COMPOSE[@]}" logs --no-color tuwunel | tail -n 60
    return 1
  fi
  echo "bridge answers"
  sleep 5  # let the bridge finish registering its bot
  "${COMPOSE[@]}" ps
}

cmd_checks() {
  log "protocol checks"
  # shellcheck disable=SC1091
  set -a; . "$RIG/env"; set +a
  python3 -I "$HERE/scripts/rig_checks.py" \
    --homeserver "$HS_URL" --server-name example.org \
    --results "$RES" --label "$HS_CONFIG" \
    --bridge-config "$RIG/bridge/config.yaml"
}

cmd_measure() {
  "$HERE/scripts/measure_memory.sh" "${1:?label of the measuring point}" "$RES/memory.tsv"
}

cmd_report() {
  python3 -I "$HERE/scripts/report.py" "$RES" "$HS_CONFIG"
}

cmd_logs() {
  "${COMPOSE[@]}" logs --no-color --tail 200 || true
}

cmd_down() {
  log "down"
  "${COMPOSE[@]}" down -v --remove-orphans || true
}

cmd_all() {
  local status=0
  cmd_prepare
  # Always write the logs and tear down, also when a step fails.
  trap 'cmd_logs > "$RES/container-logs.txt" 2>&1 || true; if [[ "${RIG_KEEP:-0}" != 1 ]]; then cmd_down; fi' EXIT
  cmd_up
  cmd_measure startup
  cmd_checks || status=$?
  cmd_measure after_setup
  echo "Waiting one minute with nothing happening..."
  sleep 60
  cmd_measure idle_1min
  cmd_report || true
  return $status
}

sub=${1:-all}
shift || true
case "$sub" in
  all|prepare|up|checks|measure|report|logs|down) "cmd_$sub" "$@" ;;
  *) echo "usage: rig.sh {all|prepare|up|checks|measure|report|logs|down}" >&2; exit 2 ;;
esac
