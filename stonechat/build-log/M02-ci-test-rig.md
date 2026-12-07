# M02 CI test rig and bridge data check

Status: done
Date: 2026-12-07
Branch and pull request: `m/02-ci-test-rig` → `stonechat`, [pull request #4](https://github.com/gureetk/stonechat-android/pull/4)
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`)

## Result
- A test rig in `stonechat/testrig/`, started by `stonechat/testrig/rig.sh all` and by the workflow "Stonechat test rig". It runs a Tuwunel homeserver (v2.1.0), a small nginx proxy that serves `/.well-known/matrix/mautrix`, and the test bridge dummybridge (built from source). It creates a test user, logs in to the bridge through the provisioning API, gets 3 bridged chats and the bridge's personal space, and runs the protocol checks. No Android app, no Gradle.
- The question behind network badges has an answer: **on Tuwunel, the app can learn which room belongs to which bridge without changing the Rust SDK, once the user has joined the bridge's personal space.** Details and conditions are in the findings table.
- Memory of the rig is measured and printed for every run (table below).
- The rig and its README say how to add a test (`stonechat/testrig/README.md`).

## How it was verified
CI runs on pull request #4, workflow "Stonechat test rig". Job logs were read through the API; the run summaries and artifacts hold the same reports.

| Run (commit) | Result | What it showed |
|---|---|---|
| 1 (`fb3fdccb`) | both legs failed in the checks, rig itself started | Published `ghcr.io/beeper/dummybridge:latest` is from August 2024 (`go1.22.5`) and answers `/v4/whoami` with 404 |
| 2 (`1e128c30`) | default and low legs green; an extra leg with the published image failed | Bridge built from source works (`/v4`). The old image works over `/v3` (the script falls back) but never creates the personal space. That leg was dropped |
| 3 (`99a120a8`) | green | Bridged rooms told apart from other rooms by their bridge info; sliding sync check added |
| 4 (`adc35d21`) | green: default leg, low leg and the fdroid build | The figures and answers below |

Run 4: [rig job, default](https://github.com/gureetk/stonechat-android/actions/runs/47737661416/job/146361394329), [rig job, low](https://github.com/gureetk/stonechat-android/actions/runs/47737661416/job/146361394530), [fdroid build](https://github.com/gureetk/stonechat-android/actions/runs/47737661425/job/146361394597).

Not verified:
- Nothing was run through the real Rust SDK or on an emulator. The "space filters" answer is a port of the SDK's own derivation (`crates/matrix-sdk-ui/src/spaces/mod.rs`, `build_space_state` and `build_space_filters`, read at matrix-rust-sdk `main`, 2026-12-04, not at the exact commit behind SDK 26.11.17) run over the user's `/sync` and over an MSC4186 sliding-sync response asking for the state the SDK asks for.
- Continuwuity was not tried. The brief allowed that.
- A real mautrix bridge (WhatsApp, Signal) was not run. dummybridge uses the same bridgev2 code for the provisioning API and the personal space, but a real bridge's own settings are untested.
- Double puppeting was not tried (see open questions).
- Whether the `low` Tuwunel settings were all accepted is not proven: the Tuwunel log printed nothing about its pool or caches, and a misspelled key would be ignored without error. The figures moved, so at least one setting took effect.

## Findings table (homeserver tried: Tuwunel 2.1.0, bridge dummybridge `f96de85`, run 4)

| Question | Answer |
|---|---|
| Discovery: does `/.well-known/matrix/mautrix` with `fi.mau.bridges` lead to the bridge, and does `<url>/_matrix/provision/v4/whoami?user_id=...` accept the user's Matrix access token as bearer? | Yes. The rig serves the file itself (nginx), as a real deployment would. The bridge checks the token against the homeserver (`provisioning.allow_matrix_auth`, on by default) |
| 1. Does `whoami` return `network`, `login_flows`, `bridge_bot`, `management_room`, `logins[].space_room`? | `network` yes (`displayname`, `network_icon`, `network_url`, `network_id`, `beeper_bridge_type`), `login_flows` yes, `bridge_bot` yes, `command_prefix` and `homeserver` also. `logins[].space_room` yes, but only once a login exists **and its space has been created**: the first whoami after login had no `space_room`; it showed up after the bridge made the chats. `management_room` **no**: it is left out of the response (the field is omitted when empty). The rig never created a management room for the user, and what makes the bridge create one was not checked. |
| 2. Does the bridge's space contain its rooms? | Yes. The space (room type `m.space`) has an `m.space.child` event for each of the 3 bridged rooms. The rooms have **no** `m.space.parent` back (bridgev2 adds the child link only, `canonical` is false). The bridged rooms carry `m.bridge` and `uk.half-shot.bridge` state with the network's name, id and icon, plus `com.beeper.room_features`. `bridge.personal_filtering_spaces` was `true`, the mautrix default |
| 3. Would the app's space filters show that space and its rooms? | **Yes, once the user is joined to the space.** Model result, over `/sync` and over sliding sync: one level-0 filter for the space whose `descendants` are exactly the 3 bridged rooms. **While the user is only invited, there are 0 filters**, because the SDK reads only joined spaces. The user is *not* joined automatically: without double puppeting the bridge only invites the user to the space and to every chat (invite state shows the space's type, name and avatar) |

Measured order on the rig: the bridge makes the space and chats only when a login connects, and a new login connects only at bridge restart (checked in mautrix-go: `Connect` is called from bridge start and reconnects only). The rig restarts the bridge once after login. A real bridge connects its own login.

Other things seen:
- Login through the generic step API works: `POST /v4/login/start/password`, then `POST /v4/login/step/{login_id}/{step_id}/user_input?txn_id=...` with the field map, then a `complete` step. v4 returns text as `{key, text}` objects.
- dummybridge offers 5 flows (`password`, `cookies`, `localstorage`, `displayandwait`, `webauthn`). Only `password` was run through.
- Tuwunel supports sliding sync at `/_matrix/client/unstable/org.matrix.simplified_msc3575/sync` and returned `m.space.child` state for the space when asked.
- The one extra room the user has on the rig is Tuwunel's own "example.org Admin Room" (the first registered user is the admin). It has no bridge info. The bridge made no bot DM or management room for the user in these runs.
- The app has to reach the bridge's URL itself. On the rig that is `http://localhost:29320`, as listed in the well-known file.

## Memory (run 4)

Each cell is `docker stats --no-stream` / resident memory (`VmRSS`) of the container's main process, read from the runner's `/proc`. For a container with several processes, trust the docker stats value. Neither container is a multi-process one here.

Context: GitHub-hosted runner, 4 CPU cores, 15.6 GiB memory, Ubuntu 26.04.1, Docker 29.4.2. Homeserver `ghcr.io/matrix-construct/tuwunel:v2.1.0` (digest `sha256:d63ce598…`, reports `Tuwunel 2.1.0`). Bridge built from `beeper/dummybridge` commit `f96de85` (2026-11-24), go1.27.4. Proxy `nginx:1.27-alpine`. **The bridge database is `sqlite3-fk-wal` inside the bridge container; there is no database server to measure.** The bridge restart after login happens between the first and second measuring point.

| Container | Homeserver config | After start-up, no user | After login and 3 bridged chats | One minute later, idle |
|---|---|---|---|---|
| Homeserver (Tuwunel) | default | 45.5 MiB / 108.7 MiB | 46.8 MiB / 124.0 MiB | 47.2 MiB / 122.4 MiB |
| Homeserver (Tuwunel) | low | 37.1 MiB / 104.3 MiB | 41.6 MiB / 125.3 MiB | 41.1 MiB / 124.1 MiB |
| Bridge (dummybridge) | with default | 7.6 MiB / 24.6 MiB | 9.0 MiB / 26.6 MiB | 8.3 MiB / 26.6 MiB |
| Bridge (dummybridge) | with low | 7.5 MiB / 24.6 MiB | 8.5 MiB / 26.7 MiB | 8.5 MiB / 26.7 MiB |
| Proxy (nginx) | default | 4.3 MiB / 5.4 MiB | 5.0 MiB / 5.4 MiB | 4.5 MiB / 5.4 MiB |
| Proxy (nginx) | low | 4.4 MiB / 5.4 MiB | 5.2 MiB / 5.4 MiB | 4.5 MiB / 5.4 MiB |

Settings of the `low` leg (names confirmed in `tuwunel-example.toml` at tag v2.1.0): `cache.capacity_modifier = 0.1`, `database.pool.affinity = false`, `database.pool.workers = 4`, `database.pool.max_workers = 4`, `rocksdb.cache_capacity_mb = 32.0`. Default leg: nothing set.

Reading the table:
- Across the four runs the default leg's Tuwunel docker stats value at start-up was 43.1, 43.3, 45.5 and 47.2 MiB, and the low leg's 34.2, 35.1 and 37.1 MiB. So run-to-run noise is about ±2 MiB, and the `low` settings lower the docker stats figure by about 8 to 9 MiB at start-up and about 5 MiB after setup. They do not lower the resident figure (about 104 to 125 MiB either way). A likely reason is that RocksDB's files are mapped into memory and count in `VmRSS` but not in `docker stats`, but that was not checked.
- Tuwunel's `VmRSS` grew by 15 to 21 MiB between start-up and after setup, in both legs.
- All three containers together are about 60 MiB by docker stats (default).

What the numbers do not show: the test bridge is not WhatsApp, and a rig with a few rooms is not an account with thousands. These are the least this setup needs, not what the owner's account will need. Nothing was measured for a database server, Synapse or Continuwuity.

## Changes
New (all under Stonechat's own paths; no Element file edited except as listed at the end):
- `.github/workflows/stonechat-testrig.yml`: the workflow. Two legs (homeserver `default` and `low`), 30 minute timeout, results uploaded as artifacts. Runs on pushes and pull requests that touch `stonechat/testrig/**`, and by hand.
- `stonechat/testrig/`: `rig.sh`, `docker-compose.yml`, `config/` (`nginx.conf`, `tuwunel.default.toml`, `tuwunel.low.toml`), `scripts/` (`rig_checks.py`, `measure_memory.sh`, `report.py`), `README.md`, `.gitignore`.
- `stonechat/UPSTREAM.md`: new sections "Clone and push" and "Test rig".

Element files edited, with the ledger entry in `UPSTREAM.md` updated to match:
- `README.md`: the license line now says "version 3 only" and "AGPL-3.0-only" (the extra from the README review).

## Decisions
- **Bridge built from source by default.** The image named in dummybridge's readme (`ghcr.io/beeper/dummybridge:latest`) is from 2024 and has no `/v4`. The Dockerfile builds in CI in a few minutes. If the build fails, the rig falls back to the published image. `RIG_BRIDGE_SOURCE=published` forces the old image. dummybridge has no published licence, so the rig only builds and runs it and copies none of its code.
- **Tuwunel pinned to `v2.1.0`**, the newest tag, because the config names in the brief were checked against that tag's example config. `:latest` is the fallback.
- **The homeserver sits behind nginx** only to serve the `/.well-known/matrix/mautrix` file. Tuwunel cannot serve that file itself. The checks fetch it over plain HTTP, where mautrix-manager would use HTTPS.
- **The checks use `/v4`, and fall back to `/v3`**, so the rig can also be pointed at an older bridge.
- **The checks do not fail on a "no" answer.** A negative result is a finding. They fail only when the rig does not work (cannot register, whoami or login fails, no space).
- **The user is joined to the space and chats by the checks**, one step at a time, so the findings can say what the app would see when only invited, after joining the space, and after joining everything. The memory figures include that load.
- **The brief's "management room" expectation was not met by the bridge, not by the rig:** see findings.
- Done differently from the brief: none beyond the above. The brief's option 1 (read the SDK's derivation and check the server features at protocol level) was chosen for the app-level question, extended with one sliding-sync request. Reason: a Rust SDK run or an emulator run would cost several runs and is the next milestone's work. How far it can be trusted: the model follows the SDK source and uses the same server data, but it is a re-implementation. A mistake in how the SDK is read would carry over.
- **Small extras:** the license wording now says AGPL-3.0-only in `README.md` (the "or any later version" text is only in the standard `LICENSE` file, which is not changed). `UPSTREAM.md` now has the clone and push commands that the rules point to.

## Problems and open questions for the Director
- **Double puppeting changes the answer for the user's membership.** Without it the user is only invited to the space and to every bridged chat, and the app's space filter list stays empty until the invites are accepted. Either the app joins the bridge's space itself (a join call for an invite from the bridge bot), or the owner's bridges have double puppeting on, in which case bridgev2 joins the user. Which one the owner's server has was not checked. Worth trying double puppeting on the rig in M3's test work.
- **The owner's bridges may not be bridgev2.** The `/v4/whoami` and personal-space behaviour are bridgev2 behaviour. An older Python bridge (for example an old mautrix-whatsapp) has neither. One whoami call against the owner's bridges settles it, and nothing in this milestone touched the owner's server.
- **`management_room` is not always in `whoami`.** For hiding bot and management rooms, the bridge bot's user ID (always returned) looks like the more dependable key (hide rooms whose only other member is the bot). That idea was not tested.
- A Tuwunel user who is the first registered user also gets Tuwunel's admin room. Only the rig's user is in that position, but the inbox should not treat rooms without bridge info as broken.
- Tuwunel's `low` settings were not all shown to be applied (see "Not verified"). If the figure matters, a later run can print them with `!admin` commands.
- `sonar.yml` and the default branch switch (from M0) are still with the owner. Not part of this milestone.

## For the next hand test
Nothing: this milestone needs no phone.

## Handoff
1. To run the rig: `stonechat/testrig/rig.sh all`, or the workflow "Stonechat test rig" (about 3 to 5 minutes a run). It needs Docker, so it cannot run in a builder workspace. Job logs are readable with `gh api repos/gureetk/stonechat-android/actions/jobs/<id>/logs`. The check-runs list for a commit gives the job ids.
2. Homeserver `http://localhost:8008`, bridge `http://localhost:29320`, server name `example.org`, user `@testuser:example.org`. Passwords and tokens are random per run and live in `stonechat/testrig/.rig/` (git-ignored).
3. An Android emulator on the same runner reaches the homeserver at `http://10.0.2.2:8008`. The app will need to accept that cleartext HTTP address in a debug build.
4. M3 answer: use the bridge-space route (see below). Read `whoami` for `logins[].space_room` and `bridge_bot`, take `spaceFiltersFlow` and look up the filter whose space room ID matches. The filter's `descendants` are the bridged rooms.
5. The user must be joined to that space before the SDK lists it. Plan the join (or double puppeting) in M3.
6. Rooms have no `m.space.parent`; the only link from a room to its network is the space's `m.space.child`. The network's name and icon come from `whoami.network`. The `m.bridge` state in each room can also be read with a normal room-state call. It is not in the SDK's synced state list.
7. A new login does not create its chats until the bridge connects it. A real bridge does that itself; dummybridge needs a restart (the rig does it).
8. To add a check, see `stonechat/testrig/README.md`. Results go to `findings.json` and the run summary.
9. dummybridge's published image is old. Do not use it as the default. A whole rig job, including the build from source, took 3 minutes 13 seconds in run 4.
10. Not done: Continuwuity, double puppeting, a run of the real SDK, a real WhatsApp bridge.

## Recommendation for M3

**Use the bridge-space route. Do not patch the SDK.** Evidence: on Tuwunel with a bridgev2 bridge, `whoami` gives the space ID, the space holds an `m.space.child` event for each bridged room, and the SDK's space-filter logic, run over the same data, returns one filter with exactly those rooms. Two conditions go with it: the user has to be joined to the bridge's space (join it in the app, or use double puppeting), and the owner's own bridges have to be bridgev2 (a single `whoami` call on the owner's server, in M3's first step, confirms it, and only if that fails should the SDK patch come back on the table).
