# Stonechat test rig

A throwaway Matrix server with a test bridge, started in containers, so that later milestones can be tested without the owner's server. It was built in M2. Findings from the first runs are in `stonechat/build-log/M02-ci-test-rig.md`.

## What is in it

| Container | What | Port on the runner |
|---|---|---|
| `rig-tuwunel` | Tuwunel homeserver, image `ghcr.io/matrix-construct/tuwunel:v2.1.0`, server name `example.org`, federation off, registration by token | not published |
| `rig-proxy` | nginx. Serves `/.well-known/matrix/mautrix` and passes everything else to Tuwunel | `127.0.0.1:8008` (this is the homeserver URL) |
| `rig-bridge` | [beeper/dummybridge](https://github.com/beeper/dummybridge), a mautrix bridgev2 echo bridge with password, cookies, local storage, display-and-wait and WebAuthn logins. Built from source each run. SQLite database inside the container, so there is no database server | `127.0.0.1:29320` (the bridge URL the well-known file lists) |

The bridge makes 3 chats (`network.automation.portals` in the generated config) when a login connects. `bridge.personal_filtering_spaces` is `true`, so it also makes the user's personal space.

Why the bridge is built from source: the image `ghcr.io/beeper/dummybridge:latest` that its readme names is from August 2024 and has no `/v4` provisioning endpoints. `RIG_BRIDGE_SOURCE=published` uses it anyway.

## Start it

Needs Docker with the compose plugin, `curl`, `openssl`, `git` and Python 3.

```
stonechat/testrig/rig.sh all
```

That prepares, starts, runs the protocol checks, measures memory three times (the last after a one-minute wait), prints a report and stops everything. To keep it running for your own tests:

```
stonechat/testrig/rig.sh prepare
stonechat/testrig/rig.sh up
stonechat/testrig/rig.sh checks     # or your own script, against http://localhost:8008
stonechat/testrig/rig.sh down
```

Other subcommands: `measure <label>`, `report`, `logs`. Settings, as environment variables, are listed at the top of `rig.sh`: `RIG_HS_CONFIG=default|low`, `RIG_BRIDGE_SOURCE=build|published`, `BRIDGE_IMAGE`, `TUWUNEL_IMAGE`, `RIG_KEEP=1`.

A Claude builder workspace cannot run it (no container daemon there). Run it in GitHub Actions: workflow **Stonechat test rig**. It starts on a push or pull request that touches `stonechat/testrig/**`, and by hand from the Actions tab. It runs two legs, homeserver `default` and `low` (caches and database pool turned down). The report is on the run's summary page, and the results folder is attached as an artifact (`stonechat-testrig-<config>-build`).

## Where things are

| Path | What |
|---|---|
| `rig.sh` | The one command. Pulls images, writes configs and tokens into `.rig/` (not committed), starts and stops the containers |
| `docker-compose.yml` | The three containers |
| `config/tuwunel.default.toml`, `config/tuwunel.low.toml` | Homeserver settings. `low` sets `cache.capacity_modifier`, `database.pool.*` and `rocksdb.cache_capacity_mb` |
| `config/nginx.conf` | The well-known file and the proxy to Tuwunel |
| `scripts/rig_checks.py` | Creates the test user, logs in to the bridge, runs the protocol checks, writes `.rig/results/findings.json` |
| `scripts/measure_memory.sh` | `docker stats` and `VmRSS` for each container at one measuring point |
| `scripts/report.py` | Renders the markdown report |

The test user is `@testuser:example.org`. Its password, the registration token and the bridge's tokens are random for each run, live in `.rig/` and in the runner's memory, and are never printed (Actions masks them).

## Add a test

Protocol-level tests go in `scripts/rig_checks.py`, inside `run()` after the login, where `hs` (homeserver URL), `bridge` (bridge URL), `token`, `user_id`, `space_id` and the `portals` list are in scope.

1. Call `http(method, url, body, token)` for a Matrix or bridge request. It returns `(status, parsed JSON)` and never raises on an HTTP error.
2. Call `prov(bridge, f"/{API}/some/path", user_id, token)` for a bridge provisioning request (`API` is `v4`, or `v3` for an old bridge).
3. Report the result with `record("what you checked", ok, "detail")`. A failed `record` is shown in the report. Raise `RigFailure("...")` when the rig itself is broken and the rest cannot run.
4. Put an answer into `findings["answers"]`, then add a row for it in `scripts/report.py`.
5. To test the Android app against the rig, run the app's step after `rig.sh up` in a workflow job that shares the runner. The homeserver is `http://localhost:8008` (from an emulator, `http://10.0.2.2:8008`). That is the next milestone's job.

To test another homeserver or bridge, add its compose service, registration and well-known entry in the same way.

## Things the rig does that are not obvious

- **The bridge is restarted once after login.** The test bridge only creates its chats when a login *connects*, and mautrix bridgev2 connects a new login only at bridge start. `rig_checks.py` runs `docker restart rig-bridge`. A real bridge connects the login itself.
- **The user is only invited to the space and the chats.** Without double puppeting the bridge invites the user, and does not join them. The checks then join the user, the way the app would have to accept the invites.
- **The `/.well-known/matrix/mautrix` check runs over plain HTTP** at `localhost`. mautrix-manager fetches it over HTTPS from the server name. The JSON is the same.
- **A Tuwunel `low` leg that cannot start is a finding, not a broken rig.** The leg has `continue-on-error`.

## What it does not show

- The test bridge is not WhatsApp. A rig with three rooms is not an account with thousands. The memory figures are the least this setup needs.
- The "space filters" answer is a port of the Rust SDK's code run over the user's `/sync` and sliding-sync responses. It is not the SDK itself. The Android app has not been run against the rig.
- Continuwuity was not tried.
- dummybridge has no published licence. The rig builds it in CI and does not copy its code.
