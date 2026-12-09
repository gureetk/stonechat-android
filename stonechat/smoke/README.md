# Emulator smoke test

Built in T1 (`stonechat/build-log/T01-emulator-smoke-test.md`). CI boots an Android emulator, installs the debug APK, signs in to the test rig through the app's own screens and checks the inbox (Stonechat's home screen since M5), opening a chat, and Settings → Networks. It is the stand-in for a phone until hand test H1.

## What runs

Job `smoke` in `.github/workflows/stonechat-build.yml`, after the `build` job:

1. Downloads the universal APK that `build` uploaded (no second Gradle build).
2. `rig.sh prepare` and `rig.sh up` (Tuwunel, nginx, the test bridge).
3. `setup_smoke.py --with-invitee` registers two users and logs both in to the test bridge. `smoker` is then joined to the bridge's space and its chats (a stand-in for double puppeting). `invitee` is left only invited. It writes `SMOKE_*` settings, which the workflow appends to `GITHUB_ENV`. The password is masked.
   M8a: the first bridged chat is tagged `m.favourite` for `smoker` (`SMOKE_FAVOURITE_CHAT`), and a third rig user, `asker`, invites `smoker` to a room named "Smoke request" (`SMOKE_REQUEST_CHAT`), which the app never accepts by itself.
   M8b: `SMOKE_SEARCH_FRAGMENT` is the shortest part of the first bridged chat's name (3 characters or more) that no other bridged chat's name holds, for `09_search` to type.
   M7: `stonechat/testrig/scripts/make_fixtures.py --mode smoke` then makes hand-made bridge rooms by posing as the bridge's bot (appservice token, never printed): a community with two chats, an invited community for both users, a guild > category > chat chain, a spoof claiming WhatsApp, a chat whose ordinary maker names themself as the bridge bot (claiming the bridge's protocol and "Fixture fake network"), an outsider's space claiming the bridge space as parent, a legacy-shaped chat with only `uk.half-shot.bridge`, a plain Matrix chat, and two direct rooms with the bot. Their names go out as `SMOKE_FIX_*`, with `SMOKE_NETWORK_NAME` and `SMOKE_BOT_NAME`.
4. Installs Maestro (pinned by `MAESTRO_VERSION` in the job), boots an API 33 x86_64 emulator, and runs `run_on_emulator.sh`.
5. `run_on_emulator.sh` installs the APK, grants the notification permission, then runs the flows in `flows/` one by one. After every flow it prints the screen as text.

| Flow | What it does |
|---|---|
| `01_signin.yaml` | Clears state, signs in at `http://10.0.2.2:8008` (the runner's rig, seen from the emulator) with the password screen |
| `02_firstrun.yaml` | First-run screens: for a new account, "Can't confirm?" then the identity reset, then analytics. M8b: the inbox is recognised by its pill's hint "Search" (the word "Chats" is gone) |
| `03_home.yaml` | M8b: waits for the pill's search field (tag `stonechat-inbox-search`, hint "Search") instead of "Chats". M8a: first the Requests row and the favourites grid with `SMOKE_FAVOURITE_CHAT` (tags `stonechat-inbox-requests`, `stonechat-inbox-favourites`, `stonechat-inbox-favourite`). M5: the inbox ("Chats", tag `stonechat-inbox-list`), the three bridged chats by name as rows, and the new chat button. M7: the chips (tag `stonechat-inbox-chips`, "All", "Unread", the network's name, no "WhatsApp" from the spoof, no "Fixture fake network" from the self-named chat), the community, guild, legacy and invited chats as rows, and the bot's direct room on no part of the list. Rows are found with `scrollUntilVisible`, because the fixtures can push the bridged chats below the screen |
| `04_open_chat.yaml` | M5, replaces T1's `04_spaces.yaml` (its "Your spaces" button was on Element's home screen): taps the first bridged chat, waits for the room's timeline (tag `timeline`), goes back to the inbox |
| `06_networks.yaml` | M4, as `smoker`: Settings, Networks lists "Dummy" under Connected; "Connect another account" with the display-and-wait flow shows the code and "Waiting for your phone"; back ends the login |
| `07_chips.yaml` | M7, as `smoker` (M8a: chips tapped by their tag and the text below it, since the grid's badges carry the network's name too): tap the network chip; the bridged, community, guild and legacy chats stay, the plain, spoof, self-named and outsider chats are on no part of the list (community and guild chats by their bridge info); then Unread with the network, Unread alone, and All brings the plain and self-named chats back |
| `08_requests.yaml` | M8a, as `smoker`: the Requests row (tag `stonechat-inbox-requests`) opens the Requests screen, which lists the invite from the rig user `asker` (`SMOKE_REQUEST_CHAT`); Decline, then Element's "Decline invite" dialog, and the invite goes |
| `09_search.yaml` | M8b, as `smoker`: the pill's field opens the search (tag `stonechat-inbox-search-field`; the list is not drawn meanwhile); typing `SMOKE_SEARCH_FRAGMENT` shows `SMOKE_CHAT1` and not `SMOKE_CHAT2`; back closes it and the list is there again |
| `10_row_actions.yaml` | M8b, as `smoker`: long press on `SMOKE_CHAT2` opens the sheet; "Mark as unread" (after "Mark as read" if the chat had unread messages), and the sheet then offers "Mark as read"; "Mute", and the row then carries "Muted" and the sheet "Unmute"; the Network item opens the choice ("Automatic"); back twice |
| `12_form_login_error.yaml` | M12, as `smoker`, after `10_row_actions`: Settings, Networks, Dummy, "Connect another account", the "Password" flow; the form (tag `stonechat-login-form`, fields `stonechat-login-field-username` and `-password`) with the password `incorrectpassword`, which the rig bridge refuses; the failure screen (tag `stonechat-login-failed`; the rig bridge sends no error kind, so "Sign-in failed" is expected); "Try again" (tag `stonechat-login-try-again`) brings the form back with "Signing in again from the start.", the username kept and Continue (tag `stonechat-login-submit`) disabled because the password is empty; back ends it |
| `11_form_login.yaml` | M12, as `smoker`, last: the same form with any other password; "Connected" (tag `stonechat-login-connected`). Adds a second Dummy account (`rig-form-login`), which is why it runs after `12` and every other flow |
| `13_appearance.yaml` | M13a, as `smoker`, after `11`: Settings, the Appearance row (tag `stonechat-settings-appearance`), the screen (tag `stonechat-appearance-theme`, "App icon" and the warning); Theme to Light (the row then says "Light", screenshot `131-AppearanceLight`) and back to Dark; then the Graphite tile (tag `stonechat-appearance-icon-graphite`) last, because Android can close the app when the alias it was started from is disabled |
| (harness) | `check_launcher_alias Graphite` in `run_on_emulator.sh`: `cmd package resolve-activity --brief` for MAIN/LAUNCHER must name `LauncherGraphite` (or, if it names no alias on the image, `dumpsys package` must list it as enabled and Coral not enabled) |
| `13b_appearance_coral.yaml` | M13a: opens the app through the launcher (now the graphite alias), goes to Appearance if the app had closed, taps Coral (tag `stonechat-appearance-icon-coral`); the harness then checks `LauncherCoral` the same way |
| `14_privacy.yaml` | M13b, as `smoker`, after `13b`: Settings is Stonechat's root (tags `stonechat-settings-*`, "Dark theme, coral icon", the About line ending "open source, AGPL-3.0", no Labs, Analytics, Delete account or Report a problem); Privacy and security (tag `stonechat-settings-privacy`) shows App lock ("Off"), "Three wrong PINs sign you out.", Hide content in recent apps (tag `stonechat-privacy-hide-in-recents`) and Blocked users, and no Auto-lock row (no PIN). M06, M11 and M12's flows now open Networks by its tag `stonechat-settings-networks` |
| (harness) | `check_secure_flag on` in `run_on_emulator.sh`: the app's main window in `dumpsys window windows` must carry `SECURE` (the switch is on by default). Screenshots of the app are black while it is on |
| `14b_privacy_hide_off.yaml` | M13b: turns the switch off; the harness then checks `check_secure_flag off`, and screenshot `142-PrivacyHideOff` shows the screen |
| `15_app_lock.yaml` | M13b, last for `smoker`: App lock sets PIN 2580 through Element's setup ("Choose PIN", "Confirm PIN"); the row says "On" and Auto-lock ("2 minutes") appears; Auto-lock to "Immediately"; Home, then the app again: Element's unlock screen ("Forgot PIN?", screenshot `150-AppLocked`); the PIN on the keypad unlocks; App lock again (Element asks for the PIN), "Remove PIN", the dialog, and the row says "Off" with no Auto-lock row |
| `05_invitee_auto_join.yaml` | M8b: waits for the pill's search field instead of "Chats". M4, as `invitee` (only invited), rewritten in M5: the app itself joins the bridge space and accepts the chats, and the chat named in `SMOKE_INVITEE_CHAT1` (taken from its invite) shows as a row. Fatal. Replaces T1's `05_no_space_filter.yaml`. M7: the invited community's chat shows too, accepted through the nested space walk. M8a: invites are not rows any more, so the flow waits for the chat's row (joined), then for the Requests row to go (screenshot `050b` if it was caught while up) |

M4: the rig's well-known file lists the bridge as `http://localhost:29320`. `run_on_emulator.sh` runs `adb reverse tcp:29320 tcp:29320` so the app reaches it at that address. The log ends with the app's `StonechatBridges` and (M7) `StonechatOrigins` lines (counts only). Shared steps live in `flows/lib/` (`to_top.yaml`, `nowhere_in_list.yaml`).

## Reading a failed run

Builders cannot download artifacts. Everything needed is in the log of the step **Boot the emulator and run the flows**:

- `=== [smoker] flow NAME FAILED` marks the flow that stopped.
- `02_firstrun` gets one second attempt after the app is restarted, because Element can freeze at start on the emulator (M04). Its screen block is `--- screen after smoker-02_firstrun-retry`.
- The block `--- screen after smoker-NAME` right after it lists every element on screen: `text=`, `desc=` (content description), `id=` (test tag) and `clickable`. Fix the flow's texts from that.
- At the end, the app and SDK log (tags `org.matrix.rust.sdk`, `AndroidRuntime`, lines with `ca.gureet.stonechat`) with token and password lines removed, and a `=== result:` line.
- The step **Rig logs** (on failure) holds the homeserver and bridge logs.

The artifact `stonechat-smoke` holds screenshots (`build/maestro/`) and the screen dumps as XML, for the owner. The unfiltered app log is not uploaded: it can hold the rig user's access token. The rig is torn down at the end of the job and is not reachable from outside, so those tokens are worthless afterwards, but they stay out of public files anyway.

## Add a flow or a rig step

- A flow is a Maestro YAML file in `flows/`. Start it with the licence header and `appId: ca.gureet.stonechat.debug`. Add its name to the `run_flows` line in `run_on_emulator.sh`. Settings come in as `${SMOKE_...}` variables.
- To add a rig user or room, extend `setup_smoke.py` (it imports helpers from `stonechat/testrig/scripts/`) and write another `SMOKE_` line to its output.
- Texts and tags: read the screen's code in the source, and `libraries/testtags/.../TestTags.kt` for tags. Compose test tags show as `id=` in the dump.
- The emulator reaches the runner's `127.0.0.1` as `10.0.2.2`. The app allows cleartext HTTP to that address in `app/src/main/res/xml/network_security_config.xml`.
