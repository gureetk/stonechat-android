#!/usr/bin/env bash
# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Runs on the booted emulator (started by reactivecircus/android-emulator-runner in the "smoke" job).
# Installs the APK, runs the Maestro flows one by one and, after every flow, prints what is on screen as
# text. A failed run can only be diagnosed from the job log, so this prints a lot on purpose.
#
# Inputs (environment): SMOKE_APK_DIR (folder with the APK), SMOKE_USERNAME, SMOKE_PASSWORD,
# SMOKE_HOMESERVER_URL, SMOKE_SPACE_NAME, SMOKE_CHAT1.., and optionally SMOKE_INVITEE_USERNAME.
set -u

APP=ca.gureet.stonechat.debug
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
OUT="${SMOKE_OUT:-$PWD/smoke-out}"
MAESTRO="$HOME/.maestro/bin/maestro"
mkdir -p "$OUT"
cd "$OUT" || exit 1

APK=$(ls "$SMOKE_APK_DIR"/*.apk | head -1)
echo "=== installing $APK"
adb install -r "$APK" || exit 1
# A granted permission keeps the system dialog away from the first-run flow.
adb shell pm grant "$APP" android.permission.POST_NOTIFICATIONS || echo "(could not grant POST_NOTIFICATIONS)"

adb logcat -c
# Kept outside the uploaded folder: the unfiltered log can hold tokens of the (throwaway) rig user.
LOG=/tmp/smoke-logcat.txt
adb logcat -v time > "$LOG" 2>&1 &
LOGCAT_PID=$!

ENV_ARGS=()
while IFS='=' read -r key _; do
  case "$key" in SMOKE_APK_DIR|SMOKE_OUT|SMOKE_USERNAME|SMOKE_INVITEE_USERNAME) ;; SMOKE_*) ENV_ARGS+=(-e "$key=${!key}") ;; esac
done < <(env)

dump_screen() { # dump_screen label
  echo "--- screen after $1"
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui-$1.xml" > /dev/null 2>&1
  python3 -I "$HERE/screen_text.py" "$OUT/ui-$1.xml"
}

run_flows() { # run_flows label flows...  (extra env, such as another username, comes from the caller)
  local label=$1; shift
  local f rc
  for f in "$@"; do
    echo
    echo "=== [$label] flow $f"
    "$MAESTRO" test "${RUN_ENV[@]}" --debug-output "/tmp/maestro-$label-$f" "$HERE/flows/$f.yaml"
    rc=$?
    dump_screen "$label-$f"
    if [ $rc -ne 0 ]; then
      echo "=== [$label] flow $f FAILED (exit $rc)"
      return $rc
    fi
    echo "=== [$label] flow $f passed"
  done
}

RUN_ENV=("${ENV_ARGS[@]}" -e "SMOKE_USERNAME=$SMOKE_USERNAME")
run_flows smoker 01_signin 02_firstrun 03_home 04_spaces
MAIN=$?

STRETCH=skipped
if [ $MAIN -eq 0 ] && [ -n "${SMOKE_INVITEE_USERNAME:-}" ]; then
  # The only-invited user: no space filter should appear. Not fatal until the main flow has been green once.
  RUN_ENV=("${ENV_ARGS[@]}" -e "SMOKE_USERNAME=$SMOKE_INVITEE_USERNAME")
  if run_flows invitee 01_signin 02_firstrun 05_no_space_filter; then STRETCH=passed; else STRETCH=failed; fi
fi

echo
kill "$LOGCAT_PID" 2>/dev/null
# Never print lines that could hold a token or password.
SAFE='access_token|authorization|password'
echo "=== app log: errors, warnings and crashes (last 80)"
grep -E " [EW]/(org.matrix.rust.sdk|AndroidRuntime)|FATAL" "$LOG" | grep -viE "$SAFE" | grep -vP "^\S+ \S+ \w/\S+\s*\(\s*\d+\): \tat " | cut -c1-300 | tail -n 60
echo
echo "=== app log: sign-in, sync and space lines of the SDK (last 120)"
grep -E "org.matrix.rust.sdk" "$LOG" | grep -iE "10\.0\.2\.2|homeserver|login|sliding|sync|space|well-known|unreach|refus|cleartext" \
  | grep -vE "Lifecycle|Saving nav state|Disposed NavKey" | grep -viE "$SAFE" | tail -n 120
echo
echo "=== result: main flow exit $MAIN, only-invited user: $STRETCH"
exit $MAIN
