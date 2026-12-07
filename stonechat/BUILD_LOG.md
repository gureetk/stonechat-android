# Stonechat build log

One line per milestone. Each milestone's full log is in `build-log/`. Read the Handoff section of the newest one before starting work.

| Milestone | Date | Status | Result |
|---|---|---|---|
| [M00 Fork builds](build-log/M00-fork-builds.md) | 2026-11-29 | done | Fork based on Element X v26.11.1 builds its fdroid debug APK in GitHub Actions. Phone test moved to the first hand-test checkpoint; default-branch switch and disabling `sonar.yml` are still with the owner. |
| [M01 Rebrand](build-log/M01-rebrand.md) | 2026-12-06 | done | App is Stonechat (`ca.gureet.stonechat`), with coral icon module, bird notification icon and no Firebase; CI green, APK id and label confirmed. |
| [M02 CI test rig](build-log/M02-ci-test-rig.md) | 2026-12-07 | done | Tuwunel plus a bridgev2 test bridge start in CI in about 3 minutes with protocol checks and memory figures; the bridge-space route works once the user has joined the bridge's space, so M3 should use it with no SDK patch. |
| [M02.5 Rebrand leftovers](build-log/M02.5-rebrand-leftovers.md) | 2026-12-07 | done | Device name, QR error preview and learn-more links now say Stonechat or point to the repo; M0 log copyright says `gureet`. |
| [M03 Networks core](build-log/M03-networks-core.md) | 2026-12-07 | done | New `features/networks` modules find the homeserver's bridges, talk to them (typed bridgev2 client, v4 with v3 fallback) and map rooms to networks, joining the bridge space and its chats; unit tests and a rig test green in CI after four audits, nothing visible yet. |
| [T01 Emulator smoke test](build-log/T01-emulator-smoke-test.md) | 2026-12-07 | done | CI boots an emulator, signs in to the test rig through the app's own screens and reaches the home screen; the real SDK's space filters list the bridge space once the user has joined it, and show nothing while the user is only invited. |
| [M04 Networks list and QR login](build-log/M04-networks-list-qr-login.md) | 2026-12-07 | done | Settings → Networks lists the server's bridges and connects one through its QR or code login; the app joins bridge spaces and accepts their chats itself and never rejoins a chat the user left. The owner's three audits (Neon, Neon follow-up, Carbon) are fixed and unit-tested; a real QR login is untested. Merged after the owner's audits. |
| [M06 Theme](build-log/M06-theme.md) | 2026-12-07 | done | Graphite and coral across the whole app through Compound's defaults, dark only (forced theme, hidden Appearance row, dark splash and window), with a Night-only theme gallery and M4's networks screens rendered in the new palette; CI green including the emulator smoke test, merge waits for the owner. |
