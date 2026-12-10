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
# SMOKE_HOMESERVER_URL, SMOKE_SPACE_NAME, SMOKE_CHAT1.., M7's SMOKE_NETWORK_NAME, SMOKE_FIX_* and SMOKE_BOT_NAME, and optionally SMOKE_INVITEE_USERNAME and
# SMOKE_INVITEE_SPACE_NAME and SMOKE_INVITEE_CHAT1.
set -u

APP=ca.gureet.stonechat.debug
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
OUT="${SMOKE_OUT:-$PWD/smoke-out}"
MAESTRO="$HOME/.maestro/bin/maestro"
mkdir -p "$OUT"
cd "$OUT" || exit 1

# M4 runs 2 and 3: right after boot, "System UI isn't responding" and then "Pixel Launcher isn't responding"
# covered the app and broke the sign-in flow. Give the system a minute to settle after boot before the app
# starts. (Run 4 tried hide_error_dialogs instead: the system then kills an app that is not responding rather
# than asking, and Element's notification-channel setup on the main thread made the app itself time out once,
# so the app vanished. The flows tap "Wait" on that dialog, as in T1, so the dialogs stay on.)
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
sleep 60
adb shell input keyevent KEYCODE_HOME

APK=$(ls "$SMOKE_APK_DIR"/*.apk | head -1)
echo "=== installing $APK"
adb install -r "$APK" || exit 1
# A granted permission keeps the system dialog away from the first-run flow.
adb shell pm grant "$APP" android.permission.POST_NOTIFICATIONS || echo "(could not grant POST_NOTIFICATIONS)"
# M4: the rig's well-known file lists the bridge as http://localhost:29320, the runner's address. Forward the
# emulator's localhost:29320 to it, so the app reaches the bridge at the address its server publishes.
adb reverse tcp:29320 tcp:29320 || exit 1
# M15: the rig's sign-in pages for the bridge's cookie flows, at http://localhost:29330/pages/ (see testrig/pages).
adb reverse tcp:29330 tcp:29330 || exit 1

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
  # Delete the old dump first: round 4 printed a stale file for the second user when the new dump failed.
  adb shell rm -f /sdcard/ui.xml
  rm -f "$OUT/ui-$1.xml"
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || { sleep 3; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; }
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
    if [ $rc -ne 0 ] && [ "$f" = 02_firstrun ]; then
      # M4 runs 4, 6 and 10: the app can stay stuck at start in Element's DefaultNotificationChannels (runBlocking on
      # the main thread), and tapping "Wait" does not free it. The session is saved by then, so restart the app once
      # and try the first-run screens again. A second failure is real.
      echo "=== [$label] flow $f FAILED (exit $rc); restarting the app and trying it once more"
      adb shell am force-stop "$APP"
      sleep 5
      adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
      sleep 20
      "$MAESTRO" test "${RUN_ENV[@]}" --debug-output "/tmp/maestro-$label-$f-retry" "$HERE/flows/$f.yaml"
      rc=$?
      dump_screen "$label-$f-retry"
    fi
    if [ $rc -ne 0 ]; then
      echo "=== [$label] flow $f FAILED (exit $rc)"
      return $rc
    fi
    echo "=== [$label] flow $f passed"
  done
}

check_launcher_alias() { # check_launcher_alias Coral|Graphite: fails unless the launcher resolves to that alias of MainActivity
  local want="Launcher$1" out
  echo "--- launcher alias check, expecting $want"
  out=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$APP" 2>&1 | tr -d '\r')
  echo "resolve-activity printed:"
  echo "$out"
  if echo "$out" | grep -qE 'LauncherCoral|LauncherGraphite'; then
    if echo "$out" | tail -n 1 | grep -qE "/(io\.element\.android\.x)?\.?$want\$"; then echo "=== launcher alias is $want (resolve-activity)"; return 0; fi
    echo "=== launcher alias check FAILED (resolve-activity)"
    return 1
  fi
  # M13a: resolve-activity did not name an alias on this image: read the component states from dumpsys instead.
  echo "resolve-activity named no alias; using dumpsys package"
  out=$(adb shell dumpsys package "$APP" | tr -d '\r' | awk '/(enabled|disabled)Components:/ {section=$1; next} /^ +[a-z]/ && section != "" && /Launcher(Coral|Graphite)/ {print section, $1; next} /^ *[A-Za-z]+[:=]/ {section=""}')
  echo "$out"
  local other=LauncherCoral
  [ "$want" = LauncherCoral ] && other=LauncherGraphite
  if [ "$want" = LauncherCoral ]; then
    # Coral is enabled in the manifest: after a switch back it is listed as enabled, or not listed at all.
    if echo "$out" | grep -q "disabledComponents: .*$want"; then echo "=== launcher alias check FAILED (dumpsys)"; return 1; fi
  elif ! echo "$out" | grep -q "enabledComponents: .*$want"; then
    echo "=== launcher alias check FAILED (dumpsys)"; return 1
  fi
  if echo "$out" | grep -q "enabledComponents: .*$other"; then echo "=== launcher alias check FAILED (dumpsys: both enabled)"; return 1; fi
  echo "=== launcher alias is $want (dumpsys)"
}

check_secure_flag() { # check_secure_flag on|off: fails unless the app's main window has FLAG_SECURE (on) or not (off)
  # M13b: "Hide content in recent apps". dumpsys lists each window with its attributes; the flags line ("fl=" or
  # "flags=") names SECURE when the flag is set. The main window is MainActivity's, or one of its launcher aliases'.
  # The flag follows the stored switch a moment after a tap or a start, so the check reads up to ten times, a second apart.
  local want=$1 out got try
  echo "--- secure flag check, expecting $want"
  for try in 1 2 3 4 5 6 7 8 9 10; do
    out=$(adb shell dumpsys window windows | tr -d '\r' | awk '
      /Window #[0-9]+ Window\{/ { inwin = ($0 ~ /ca\.gureet\.stonechat\.debug\/[^ }]*(MainActivity|LauncherCoral|LauncherGraphite)/) ; next }
      inwin && /(^| )(fl|flags)=/ { print; exit }')
    got=missing
    if [ -n "$out" ]; then
      if echo "$out" | grep -qE '(^|[ =|])SECURE([ |]|$)'; then got=on; else got=off; fi
    fi
    [ "$got" = "$want" ] && break
    sleep 1
  done
  echo "main window flags: $out"
  if [ "$got" = missing ]; then
    echo "=== secure flag check FAILED (main window not found in dumpsys window)"
    adb shell dumpsys window windows | tr -d '\r' | grep -E "Window #|(^| )(fl|flags)=" | cut -c1-200 | head -n 30
    return 1
  fi
  if [ "$got" = "$want" ]; then echo "=== secure flag is $got"; return 0; fi
  echo "=== secure flag check FAILED (flag is $got)"
  return 1
}

wait_for_screen() { # wait_for_screen regex seconds: waits until a text on screen (uiautomator dump) matches the regex
  local regex=$1 seconds=$2 waited=0
  while [ "$waited" -lt "$seconds" ]; do
    adb shell rm -f /sdcard/ui-wait.xml
    adb shell uiautomator dump /sdcard/ui-wait.xml > /dev/null 2>&1
    adb pull /sdcard/ui-wait.xml "$OUT/ui-wait.xml" > /dev/null 2>&1
    if python3 -I "$HERE/screen_text.py" "$OUT/ui-wait.xml" | grep -qE "$regex"; then return 0; fi
    sleep 5
    waited=$((waited + 5))
  done
  echo "=== nothing matching \"$regex\" on screen after $seconds s"
  return 1
}

hide_in_recents_off() { # hide_in_recents_off label: stores the "Hide content in recent apps" switch as off, then restarts the app
  # M13b: the switch is on by default, and while it is on Maestro's takeScreenshot fails (gRPC UNKNOWN: Android gives no
  # image of a secure window), which broke 02_firstrun in the first M13b run. So after sign-in, once the session is saved
  # (any first-run screen, the inbox, Element's "No distributors available" error dialog that covers the app after
  # sign-in on the emulator (round 2 waited for the screens under it), or the "isn't responding" dialog), the harness writes the switch's DataStore
  # file through run-as (a debug build) and restarts the app. The bytes are a protobuf PreferenceMap with one entry,
  # "hide_in_recents" = false (map entry 0x0a, key 0x0a, value 0x12 holding boolean field 1 = 0). 14_privacy turns the
  # switch on through the screen and 14b off again, each followed by check_secure_flag.
  local label=$1
  echo "--- [$label] storing Hide content in recent apps = off"
  wait_for_screen "Confirm your digital identity|Choose your networks|Search|Help improve|Allow notifications|No distributors available|isn't responding" 180 || return 1
  adb shell am force-stop "$APP"
  printf '\x0a\x15\x0a\x0fhide_in_recents\x12\x02\x08\x00' \
    | adb shell "run-as $APP sh -c 'mkdir -p files/datastore && cat > files/datastore/stonechat_privacy.preferences_pb'" || return 1
  adb shell "run-as $APP ls -l files/datastore/stonechat_privacy.preferences_pb"
  adb shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
  sleep 20
  check_secure_flag off
}

RUN_ENV=("${ENV_ARGS[@]}" -e "SMOKE_USERNAME=$SMOKE_USERNAME")
# M14: 16_push_status after 10_row_actions: the flows before it see the recovery banner at the top; it closes that banner,
# checks the push banner, and stores "Not now", so the flows after it see neither.
# M12: 12_form_login_error before 11_form_login, which adds a second Dummy account; both after every other smoker flow.
# M13a: 13_appearance last (switching the icon can close the app), then the alias check, 13b back to Coral, and the check again.
# M13b: the secure flag is on by default (checked right after sign-in), then stored as off so the flows' screenshots work;
# Settings and Privacy and security turn it on and off again with the secure-flag check after each, and the app lock last.
# M15: the web sign-in flows after 11 (each adds a Dummy account, except 19, which stops), when the rig's bridge has the
# cookie flows (SMOKE_WEB_FLOWS=1 from setup_smoke.py); 19 first, so its page is never one that already sent values.
WEB_FLOWS=()
if [ "${SMOKE_WEB_FLOWS:-0}" = 1 ]; then
  WEB_FLOWS=(19_web_login_blocked 17_web_login_cookies 18_web_login_localstorage)
else
  echo "=== web sign-in flows 17 to 19 skipped: the rig's bridge has no cookie flows"
fi
run_flows smoker 01_signin && check_secure_flag on && hide_in_recents_off smoker && run_flows smoker 02_firstrun 03_home 04_open_chat 06_networks 07_chips 08_requests 09_search 10_row_actions 16_push_status 12_form_login_error 11_form_login \
  "${WEB_FLOWS[@]}" 13_appearance && check_launcher_alias Graphite && run_flows smoker 13b_appearance_coral && check_launcher_alias Coral \
  && run_flows smoker 14_privacy && check_secure_flag on && run_flows smoker 14b_privacy_hide_off && check_secure_flag off \
  && run_flows smoker 15_app_lock
MAIN=$?

INVITEE=skipped
if [ $MAIN -eq 0 ] && [ -n "${SMOKE_INVITEE_USERNAME:-}" ]; then
  # M4: the only-invited user. The app itself must join the bridge space and accept its chats. Fatal.
  RUN_ENV=("${ENV_ARGS[@]}" -e "SMOKE_USERNAME=$SMOKE_INVITEE_USERNAME")
  if run_flows invitee 01_signin && hide_in_recents_off invitee && run_flows invitee 02_firstrun 05_invitee_auto_join; then INVITEE=passed; else INVITEE=failed; MAIN=1; fi
fi

echo
kill "$LOGCAT_PID" 2>/dev/null
# Never print lines that could hold a token or password.
SAFE='access_token|authorization|password'
echo "=== system log: ANR and process kills for the app"
grep -E "ANR in|Input dispatching timed out|am_anr|Process .*ca.gureet.stonechat.debug.*(died|killed)|lowmemorykiller|Reason:" "$LOG" | cut -c1-300 | tail -n 15
echo "=== ANR traces, main thread (needs a rootable emulator image)"
adb root > /dev/null 2>&1
for t in $(adb shell 'ls /data/anr 2>/dev/null' | tr -d '\r' | tail -n 1); do
  adb shell "grep -A 30 '\"main\" prio' /data/anr/$t | head -n 45" | cut -c1-200
done
echo "=== app log: errors, warnings and crashes (last 60)"
grep -E " [EW]/(org.matrix.rust.sdk|AndroidRuntime)|FATAL" "$LOG" | grep -viE "$SAFE" | grep -vP "^\S+ \S+ \w/\S+\s*\(\s*\d+\): \tat " | cut -c1-300 | tail -n 60
echo
echo "=== app log: space and room-list lines of the SDK (last 40)"
grep -E "org.matrix.rust.sdk" "$LOG" | grep -iE "space|Update lists lists=|room_list" | grep -vE "Lifecycle|Saving nav state|Disposed NavKey" \
  | grep -viE "$SAFE" | cut -c1-260 | tail -n 40
echo
echo "=== app log: web sign-in lines (features, user agent, script modes; no values or addresses), last 40"
grep -E "StonechatWebLogin" "$LOG" | grep -viE "$SAFE" | cut -c1-260 | tail -n 40
echo
echo "=== emulator web view (profile mode needs 119 or later, M15 audit S1; this run's \"web view features\" line above says which mode ran)"
adb shell dumpsys webviewupdate 2>/dev/null | tr -d '\r' | grep -E "Current WebView package|Valid package|Invalid package" | cut -c1-200
echo
echo "=== app log: Stonechat networks, origins and web sign-in lines (counts only, last 40)"
grep -E "StonechatBridges|StonechatOrigins|StonechatWebLogin" "$LOG" | grep -viE "$SAFE" | cut -c1-260 | tail -n 40
echo
echo "=== result: exit $MAIN, only-invited user: $INVITEE"
exit $MAIN
