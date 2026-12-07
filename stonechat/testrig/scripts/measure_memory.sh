#!/usr/bin/env bash
# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Print and record the memory use of each rig container at one measuring point.
# Usage: measure_memory.sh <label> <tsv file>
# Two figures per container:
#   docker stats   what `docker stats --no-stream` reports (cgroup memory, minus page cache)
#   VmRSS          resident memory of the container's main process, read from the runner's /proc
# For a container that runs several processes, trust the docker stats value.
set -euo pipefail

label=${1:?label}
out=${2:?tsv file}
mkdir -p "$(dirname "$out")"

for name in rig-tuwunel rig-bridge rig-proxy; do
  if [[ "$(docker inspect -f '{{.State.Running}}' "$name" 2>/dev/null || echo false)" != true ]]; then
    printf '%s\t%s\t%s\t%s\n' "$label" "$name" "not running" "-" | tee -a "$out"
    continue
  fi
  stats=$(docker stats --no-stream --format '{{.MemUsage}}' "$name" | awk -F' / ' '{print $1}')
  pid=$(docker inspect -f '{{.State.Pid}}' "$name")
  rss_kb=$(awk '/^VmRSS:/ {print $2}' "/proc/$pid/status" 2>/dev/null || true)
  if [[ -n "$rss_kb" ]]; then
    rss=$(awk -v k="$rss_kb" 'BEGIN {printf "%.1f MiB", k/1024}')
  else
    rss="unreadable"
  fi
  printf '%s\t%s\t%s\t%s\n' "$label" "$name" "$stats" "$rss" | tee -a "$out"
done
