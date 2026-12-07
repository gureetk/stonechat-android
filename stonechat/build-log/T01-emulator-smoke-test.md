# T1 Emulator smoke test

Status: in progress
Date: 2026-12-07
Branch and pull request: `m/t01-emulator-smoke-test` → `stonechat` (pull request: see below once opened)
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`), on top of M3 (`52ad956`)

Brief: `claude/briefs/T01-emulator-smoke-test.md`. Written by the Director in the same chat that built this milestone.

## Result
In progress. Round 1 is the discovery run: the flows were written from the source and nothing has been seen on screen yet.

## How it was verified
CI rounds on pull request #7. Job logs were read through the API.

| Round (commit) | Result | What it showed |
|---|---|---|
| 1 (`de2cefc3`) | build green, smoke job failed in flow 01 | Rig, users and Maestro install worked (rig 2 min, emulator boot about 1 min, flow start about 2 min after the rig). The app installed and started on the API 33 emulator and showed the onboarding screen, "Sign in manually" and the account provider screen with the field `change_server-server`. My text was appended to the field's default "matrix.org" (the SDK log shows `ServerName { server: "matrix.orghttp" }`), so the app answered "We couldn't reach this account provider". Fix: `eraseText` before typing. Also made the log filter show errors and sign-in lines instead of the last 300 lines of noise |
| 2 (`f9849921`) | build green, smoke failed in flow 03 | **The app signed in to Tuwunel over `http://10.0.2.2:8008` with a password and started sliding sync** (`/_matrix/client/unstable/org.matrix.simplified_msc3575/sync`, conn ids `encryption` and `room-list`). The SDK probed `https://10.0.2.2:8008/.well-known/matrix/client` (TLS error), fell back, got 404 from the OIDC probe ("OAuth 2.0 is not supported by the homeserver") and used password login. No session-verification screen appeared; after sign-in the next screen was the analytics prompt ("Help improve Stonechat dbg"). Flow 02 tapped "Not now". Then an error dialog "No distributors available" (push registration, `LoggedInPresenter.kt:90`; no UnifiedPush app on the emulator) covered the home screen, so flow 03 never saw "Chats". Fix: dismiss the dialog (`dialog-positive`). |
| 3 (`4dac72c5`) | build green, smoke failed in flow 02 | Sign-in worked again and sliding sync ran, with `all_rooms` count 5 (the admin room, the bridge space and the 3 chats). Then Android showed "Stonechat dbg isn't responding" (an ANR) and the flow could not see the app. Not caused by the dialog fix. The log did not show why. Round 4 adds: handling for the ANR dialog ("Wait"), more emulator memory and cores, and ANR diagnostics (system log, main-thread trace) |

Not verified: (see the end)

## Changes
- `.github/workflows/stonechat-build.yml`: new job `smoke` after `build`.
- `stonechat/smoke/`: `setup_smoke.py`, `run_on_emulator.sh`, `screen_text.py`, `flows/01..05`, `README.md`.
- Element files edited: none.

## Decisions
- Maestro is pinned to 1.39.0, the version Maestro's own install page uses as its example. The latest version could not be looked up from the workspace (the GitHub API for that repository was refused). Change `MAESTRO_VERSION` in the job if it fails.
- The job runs even when the build job's unit-test step failed, because the APK is uploaded before it. M3's PR had a Maven Central 429 in that step on 2026-12-07.
- Both users are prepared in the first round, and the only-invited check is non-fatal, so one round can show both cases.

## Problems and open questions for the Director

## For the next hand test
Nothing new on a phone.

## Handoff
(filled in at the end)
