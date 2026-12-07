# T1 Emulator smoke test

Status: done
Date: 2026-12-07
Branch and pull request: `m/t01-emulator-smoke-test` → `stonechat`, [pull request #7](https://github.com/gureetk/stonechat-android/pull/7)
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`), on top of M3 (`52ad956`)

Brief: `claude/briefs/T01-emulator-smoke-test.md`. Written by the Director in the same chat that built this milestone.

## Result
CI now boots an API 33 emulator, installs the debug APK, signs in to the test rig through the app's own screens and reaches the home screen. The job `smoke` in `stonechat-build.yml` runs after `build`, about 11 minutes. It is the stand-in for a phone until H1.

- **The real app works against Tuwunel 2.1.0.** Password login over `http://10.0.2.2:8008`, then sliding sync (MSC4186) runs. No OIDC. The home screen lists the 3 bridged chats.
- **The real SDK's space filters list the bridge space once the user has joined it.** The "Your spaces" button appears in the home top bar, the sheet lists the bridge space by name, and picking it narrows the chat list to the bridge chats (the admin room goes away). So M2's prediction holds for the SDK itself.
- **With the user only invited, there is no space filter.** The "Your spaces" button is absent. The chat list shows the space and every chat as a pending invite with Accept and Decline. So the app has to join the space itself (M3's registry does this) before any badge can exist.
- A new account on this server gets **no session-verification screen** on first sign-in: the analytics prompt came first. See the table.

## How it was verified
CI runs on pull request #7. Job logs were read through the API. Maestro 1.39.0.

| Round (commit) | Result | What it showed |
|---|---|---|
| 1 (`de2cefc3`) | build green, smoke failed in flow 01 | Rig, users and Maestro install worked. The app started on the emulator and showed the onboarding screen and the account provider field `change_server-server`. My text was appended to the field's default "matrix.org" (the SDK log showed `server: "matrix.orghttp"`), so the app said it could not reach the provider. Fix: `eraseText` first |
| 2 (`f9849921`) | build green, smoke failed in flow 03 | **The app signed in to Tuwunel and started sliding sync.** The SDK probed `https://10.0.2.2:8008/.well-known/matrix/client` (a TLS error in the log, harmless), got 404 from the OIDC probe ("OAuth 2.0 is not supported by the homeserver") and used password login. No session-verification screen. Next came "Help improve Stonechat dbg", then an error dialog "No distributors available" (push registration, no UnifiedPush app on the emulator) that covered the home screen. Fix: dismiss `dialog-positive` |
| 3 (`4dac72c5`) | build green, smoke failed in flow 02 | Android showed "Stonechat dbg isn't responding" (ANR) on the default 2 GB emulator. Cause not shown by the log. Fix: handle the dialog ("Wait"), emulator `cores: 3`, `ram-size: 4096M`, ANR diagnostics in the log |
| 4 (`d1b36a61`) | build and smoke green | Whole main flow passed (flows 01 to 04). No ANR. The only-invited run printed the first user's stale screen dump (the harness had not deleted the old file), so its result was unproven. Fix: delete the old dump first |
| 5 (`6c0686ca`) | build and smoke green | Main flow passed again. **Only-invited run passed**: home screen with the space and chats as invites, and no "Your spaces" button |

Timing, run 4: build job about 10 minutes, smoke job 11.5 minutes (rig 1.5, Maestro install 0.2, emulator boot and both users' flows 9).

After round 5 only Markdown files changed (this log, the index, the status and plan documents). The code was merged as tested in round 5. The squash-merge also starts a normal push run on `stonechat`.

What the screens showed (text from the emulator, round 4 and 5):
- Smoker, home screen: chats `Dummy Portal ...` (3, last message "You accepted the invite", from the setup script's joins) and `example.org Admin Room`; top bar buttons Search, "Your spaces", Spaces tab; banner "Back up your chats / Create recovery key"; filter tabs Invites, Favorites, Rooms, People, Unread.
- Smoker, after picking the space in the sheet: the top bar title becomes the space's name (`Dummy (rig-not-a-real-password)`), the 3 portals stay, the admin room is gone.
- Invitee, home screen: the same space name and 3 portal names, each as an invite from "Dummy bridge bot (@dummybridgebot:example.org) invited you" with Decline and Accept; no "Your spaces" button.

Not verified:
- A phone (real device, real GPU, real fonts), anything about how it looks. Screenshots are uploaded as an artifact but nobody has looked at them.
- A real WhatsApp bridge, Continuwuity, double puppeting done by a bridge (the setup script joins the user instead), the app joining the space itself (no code calls the registry until M4).
- M3's open question about invited-only chats inside a space's `descendants`: **not observable from this UI.** The invited-only user has no filter at all, because the space itself is not joined. To observe it, a user would have to be joined to the space and invited to a chat. The setup script does not make that state, and the filter sheet does not show descendants.
- The level of the filter (level 0 or 1): the sheet does not show it.
- `getRoomInfo` returning `INVITED` for a pending invite and `joinRoom` through the SDK (M3 open question 3 c and d): not exercised, because nothing calls the registry yet.
- Session verification: a new account on this server was never asked to verify. Whether that holds for an account that already has cross-signing keys is untested.

## Changes
- `.github/workflows/stonechat-build.yml`: new job `smoke` (needs `build`, runs even if the build job's unit-test step failed, because the APK is uploaded before it).
- `stonechat/smoke/`: `setup_smoke.py` (two users on the rig; imports helpers from `stonechat/testrig/scripts/`), `run_on_emulator.sh`, `screen_text.py`, `flows/01_signin.yaml` to `05_no_space_filter.yaml`, `README.md`.
- Element files edited: none. The ledger in `UPSTREAM.md` says so.

## Decisions
- Maestro pinned to 1.39.0, the version Maestro's own install page uses as its example. It worked. The newest version could not be looked up from the workspace.
- Both users are prepared in the same job and the only-invited check is non-fatal (the job prints `only-invited user: passed|failed|skipped` but does not fail on `failed`). It passed in round 5. Making it fatal is a one-line change in `run_on_emulator.sh`, not done because it would need another CI round.
- Emulator size: `cores: 3`, `ram-size: 4096M` after an ANR on the default size. Not shown to be the cause, only that the problem did not come back.
- No Kotlin or resource change: the flows use texts and the tags `change_server-server`, `login-email_username`, `login-password`, `login-continue`, `dialog-positive`. The button description "Your spaces" is matched as text.
- The setup script joins `smoker` to the space and the chats itself (a stand-in for double puppeting). `invitee` is left as `rig_user.py` leaves its user.
- The unfiltered app log is not uploaded (it can hold the rig user's access token); the printed log lines drop anything with "access_token", "authorization" or "password". Maestro's debug output stays in `/tmp`, not in the artifact.
- The job log prints the screen as text after every flow because builders cannot download artifacts (checked: the artifact download is blocked, job logs are readable).
- Done differently from the brief: brief said three or four rounds; it took five (the fifth only to make the stretch check trustworthy).

## Problems and open questions for the Director
1. **Push error dialog.** On the fdroid build with no UnifiedPush app, every sign-in ends in an error dialog "No distributors available" over the home screen. A user without a distributor will see it too. This is Element behaviour, for M14 (push) to handle. The flows tap it away.
2. **The rig user's space is named `Dummy (rig-not-a-real-password)`.** The test bridge builds the name from the login's password field value, which the setup script sets. Harmless on the rig. A real bridge names the space after the network.
3. **Invites show inline in the chat list**, with Accept and Decline, not in a separate Requests row. The list also shows the space itself as an invite. Without double puppeting the user would see 1 + N invites until the registry joins them. This matters for M4 (when to call `refresh()`) and for the inbox design (the Requests row in the mockup).
4. The "Back up your chats" banner shows on every new account on this rig.
5. Maestro install and the emulator action are unpinned beyond the Maestro version and the action's SHA; the emulator image (API 33, `google_apis`, x86_64) is whatever the SDK manager serves.
6. `stonechat/smoke` flows 01 and 02 are the sign-in start for later flows. If M4 needs a signed-in app, it can add flows 06 and up after 04.

## For the next hand test
Nothing new on a phone. When H1 happens, compare it with this: sign-in, the identity step (a real account may show the verification screen that the rig account did not) and push (no distributor on a bare phone).

## Handoff
1. The job is `smoke` in `stonechat-build.yml`. Read a failed run from the step "Boot the emulator and run the flows": `=== [user] flow NAME FAILED`, then `--- screen after ...` lists the text, descriptions and test tags on screen. Details in `stonechat/smoke/README.md`.
2. Sign-in path on the app, with the texts: "Sign in manually", then a field (tag `change_server-server`) that starts with `matrix.org`, so erase it and type `http://10.0.2.2:8008`, "Continue" (tag `login-continue`), then `login-email_username` and `login-password` with the user's local name and password, then Continue. Then "Help improve Stonechat dbg" with "Not now", then an error dialog ("OK", tag `dialog-positive`), then the home screen "Chats".
3. The runner's rig is `http://10.0.2.2:8008` from the emulator. Cleartext to `10.0.2.2` is allowed by the app's network security config. The SDK first tries `https://10.0.2.2:8008/.well-known/matrix/client`, fails the TLS handshake, then falls back. That noise is normal.
4. A new account on the rig does not see the session-verification screen. A banner "Back up your chats" shows instead.
5. Tuwunel 2.1.0 works with the app: MSC4186 sliding sync, password login, no OIDC.
6. For M4: without double puppeting the home list shows the bridge space and all its chats as invites. With the user joined to the space, the SDK shows the "Your spaces" filter and lists the space. This is what M3's registry relies on. M4's first call should be `refresh()` after sign-in, and the smoke flows can be extended to check that the invites become chats.
7. The emulator needs 4 GB and 3 cores. With the default size the app showed an ANR once.
8. Builders cannot download artifacts; only job logs are readable. Keep printing what matters as text.
9. The setup script `stonechat/smoke/setup_smoke.py --with-invitee` makes `smoker` (joined) and `invitee` (only invited) and writes `SMOKE_*` variables. Add rooms or users there.
10. Not known: invited-only chats inside a joined space (see "Not verified"). If M4 needs it, add a user in that state to the setup script and a flow that opens the space filter.
