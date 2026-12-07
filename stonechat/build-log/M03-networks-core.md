# M03 Networks core

Status: done
Date: 2026-12-07
Branch and pull request: `m/03-networks-core`, [pull request #6](https://github.com/gureetk/stonechat-android/pull/6), squash-merged by the builder with the owner's approval after four audits and green CI.
Upstream base: Element X v26.11.1 (`stonechat` at `a86d36c`, after M2.5)

## Result
Stonechat now has code that finds the bridges on the user's own homeserver, talks to them through the bridgev2 provisioning API, and tells the rest of the app which room belongs to which network. It joins the bridge's personal space and accepts invites to the chats inside it, so it works with or without double puppeting. It saves what it knows so badges can show on a cold start.

Nothing is visible and nothing in the app calls it. A user sees no change. M4 is the first milestone that starts it.

## How it was verified
- **Builder workspace, before the first push.** The `api`, `impl` and `test` sources (except `impl/.../sdk/`, which needs Element's modules) were compiled and run as a plain JVM Gradle project with the version catalog's Kotlin (2.4.21), OkHttp (5.5.1), kotlinx-serialization (1.12.0), coroutines (1.11.0), JUnit 4, Truth and Turbine, and small stand-ins for `RoomId`, `UserId` and Timber. 74 tests, 0 failures, the 4 rig tests skipped as designed. This is not the Android build and does not count as CI.
- **CI:** one round, on the code commit `1fb3eff3` (pull request #6), all green:
  - "Stonechat build", run 47749251450: the fdroid debug APK built (Gradle 8 min 22 s), printed `ca.gureet.stonechat.debug` and "Stonechat dbg". Then `:features:networks:api:testDebugUnitTest :features:networks:impl:testDebugUnitTest` ran (both tasks executed, not taken from cache) and passed in 44 s. No compiler warnings in the new modules. The per-class counts are in the run's summary and in the artifact `stonechat-networks-unit-tests`; the builder's network proxy blocks artifact downloads, so they were not read back here. Expected: the 74 workspace tests plus the 6 SDK-adapter tests, with the 4 rig tests skipped (no rig in that job).
  - "Stonechat networks rig test", run 47749251682 (5 min 11 s): the rig started, `rig_user.py` prepared the users, `BridgeRigTest` ran with `--rerun` and passed, and the check that it was not skipped passed. Its output is under "Calls on the rig" below.
  - "Stonechat test rig" (M2's workflow, triggered by the new script under `stonechat/testrig/`): both legs green; `rig_checks.py` is unchanged.
  - The commit that only completed this log was pushed after; its build run was not waited for, because it changes no code.
- **CI round 2, after the audit fixes** (commit `ea00980b`), all green:
  - "Stonechat build", run 47755862528: the fdroid debug APK built (9 min 50 s), "Stonechat dbg"; both networks unit-test tasks ran and passed in 54 s, including the new negative tests and the CI-only `MatrixIdReleaseTest` and SDK-adapter tests. The builder's local JVM run before the push: 100 tests, 0 failures, 4 rig tests skipped.
  - "Stonechat networks rig test", run 47755862465: passed. Discovery found the rig bridge; the call without `user_id` got HTTP 401; refresh 1 joined the space, refresh 2 accepted 3 chats with `joinedRoomsUnavailable=false`; the outsider's room stayed invited; login `UserInput -> Complete` and logout worked.
  - "Stonechat test rig", run 47755862464: both legs green.
- **CI round 3, after the re-audit and Carbon fixes** (commit `6eadc9b1`), all green: build run 47763026958 (APK and both unit-test tasks), networks rig run 47763027032, test rig run 47763027014 (both legs). Local JVM run before the push: 113 tests, 0 failures, 4 rig tests skipped.
- **CI round 4, after the Fable fixes** (commit `16fdca06`), all green: networks rig run 47765465494 passed and reported that all 3 chat invites came from the bridge bot (the outsider's did not); test rig run 47765465441 both legs green; build run 47765465391 built the APK, but its unit-test step failed twice on Maven Central `429 Too Many Requests` while downloading test libraries (junit, mockk, appyx testing), not on any test. The third attempt, at 07:19 UTC, downloaded them and both networks unit-test tasks passed (54 s). Local JVM run before the push: 115 tests, 0 failures, 4 rig tests skipped.

Not verified:
- The real Rust SDK: `spaceFiltersFlow`, `getRoomInfo`, `getJoinedRoomIds` and `joinRoom` through the SDK. A JVM unit test cannot load the SDK; `SdkBridgeRoomGateway` is tested only against Element's fakes, and the rig test replaces it with plain Matrix HTTP calls. First real run: the emulator (T1 or M4).
- A real WhatsApp (or any production) bridge, Continuwuity, the owner's server.
- Double puppeting (Part 8 not attempted, see Decisions).
- Anything on a phone.

## Audit fixes (after the first green CI)
The owner had PR 6 audited by another model before merging. Each finding was checked against the code first. All held up; none was rejected.

| Finding | What changed |
|---|---|
| c1 (blocker) | `whoami` and login-step answers without their required parts (`network`, `login_flows`, `bridge_bot`, `logins`, login IDs; `login_id`, `type`, `step_id`) are `MalformedAnswer`, so a `{}` from a proxy no longer wipes a bridge's logins |
| c2 (blocker) | Discovery: see Decisions. One place failing, a non-JSON 200, 3xx, 408 or 429 now means `CouldNotAsk`, which keeps known bridges |
| e1 (blocker) | Confirmed: `sessionCoroutineScope` is built on `dispatchers.main` (`RustMatrixClient.kt`). The registry takes a `workContext` and the factory passes `dispatchers.io` for the load, the filter reader, refresh and saves |
| a1 | The client checks each bridge URL again before it attaches the token (https unless debug, no user info, query, fragment or dot segments) and refuses empty, `.` and `..` IDs. The saved file's bridge URLs are checked again on load |
| a2 | An `http://` homeserver URL is not asked for the well-known file in release builds; user info is stripped from it |
| a3 | The bridge client sets no redirects, no cache, no cookies, no authenticator and no event listener explicitly. Discovery does not follow redirects either. Bodies are read on OkHttp's thread with a size cap (1 MiB, 64 KiB for the well-known file) |
| a4 | `NetworkLogin`, `RemoteProfile` and `LoginStep.DisplayAndWait` redact personal data and the QR data in `toString`. `rig_user.py` masks the registration token in CI output |
| b1 | Invites are accepted only in spaces the SDK has listed in this run, never from the saved file alone |
| b2 | Room and user IDs from a bridge or the file are checked with `MatrixPatterns` in every build, not only debug |
| c3 | Saves run one at a time, are not cut off by cancellation, and never delete the old file when the rename fails |
| e2 | `cancelStep` sends `txn_id` and returns the `LoginStep` the bridge answers with |
| e3 | No wait after the last rate-limited join attempt |
| e4 | A blank token, a token that is not a valid header, or a token store that throws gives `Unauthorised` without a call |
| e5 | `RefreshResult.joinedRoomsUnavailable`, counted in `needsAnotherRefresh` |
| e6 | Capability allow-list, see Decisions |
| f1, f2, f3 | This log corrected; licence headers above the imports in both Gradle files; `createBridgeRegistry` made `internal`; unused `StartLoginBodyDto` removed |
| g1, g2, g3 | New negative tests: unsafe URLs and IDs refused with nothing sent; cleartext refused; a 302 not followed and the token never reaching the other host; a planted Timber tree sees no token, user ID, phone number, login name or QR data; `external_bridge_servers` ignored; `http` homeserver dropped; unreachable, unauthorised or malformed bridges' spaces not auto-accepted; stale saved spaces not used for joins; release-build ID checks (`withReleaseBehavior`); whoami `{}` keeping the saved network; concurrent saves; `user_id` and the token on every endpoint |

The auditor's local run hit a Maven Central 429 on Robolectric's native runtime. CI did not hit it.

### Second audit round (re-audit of `21ddaa37`)
The re-audit found the three blockers fixed and listed the following. Each was checked against the code; all held up.

| Finding | What changed |
|---|---|
| a1, remaining (should-fix) | Bridge provenance: the client now calls only bridges that discovery has listed in this run. `DiscoveredBridges` (one per session) is updated by discovery (found: replaced; none published: cleared; could not ask: kept) and checked by the client before it reads the token. A URL from the saved file is refused until discovery lists it again |
| New 1 (should-fix) | A malformed `whoami` or step answer no longer settles the API version: the check runs inside the v4/v3 fallback |
| New 2 | Invite candidates come from one map of the rooms the SDK listed in this run, so a reader never pairs new spaces with old rooms. A joined bridge space the SDK has not listed yet is reported in `RefreshResult.spacesWaitingForRooms` and counts in `needsAnotherRefresh` |
| New 3 | Discovery: only 404 and 410 count as "no file". 400, 401, 403 and 407 (proxies, firewalls) now mean "could not ask" |
| New 4 | The client builds the URL from the cleaned-up bridge URL, so surrounding spaces or a trailing slash no longer cause a refusal |
| New 5 | Stronger tests: the log test asserts it saw lines, captures throwables, uses a phone number as the login ID, and logs `NetworkLogin`, `RemoteProfile` and a QR step through their redacting `toString`; the derived-client test checks every explicit setting |
| f1, remaining | This log's interface, error list, test table and rig table brought up to date |

### Fable audit (of `6eadc9b1`)
Recommended merging, no blockers. The owner approved fixing these first:

| Finding | What changed |
|---|---|
| Should-fix 1: invite scoping leans on the SDK space graph | A chat invite inside a bridge space is accepted only when that network's bridge bot sent it (`BridgeRoomGateway.inviter`, from `RoomInfo.inviter`). Invites from anyone else, another bridge's bot, or an unknown inviter are left alone and not counted as remaining. A bridge without a valid bot gets no invites accepted. The rig test checks that bridgev2 sends every chat invite from its bot |
| Should-fix 3: no space yet | `RefreshResult.loginsWithoutSpace` counts logins on reachable bridges that have no space yet, and `needsAnotherRefresh` stays true while there are any |
| Should-fix 4: stale log | Status, CI runs and Handoff brought up to date |
| Nit: a bad cache file | `BridgeRegistryStore` catches every exception (except cancellation) on load and save, so a bad cache can never crash the app |

Left for later, by the owner's choice: `placeholderNetwork` uses the host as its network ID; `onSpaceFilters` rebuilds the badge index on every emission; there is no membership-only pass (a new invite waits for the next `refresh()`); one test (`the registry's work runs in the work context it is given`) is weak; nothing tests a bridge space the user left after joining, or a gateway that throws.

Result: CI round 4, all green (see "How it was verified").

### Carbon audit (from scratch, of `21ddaa37`)
0 blockers, 6 should-fixes, 8 nits. Checked against the code with the re-audit fixes above. None was rejected; three were already fixed by the re-audit round.

| Finding | What changed |
|---|---|
| 1 (should-fix): bridge provenance | Already fixed above (`DiscoveredBridges`) |
| 2: server name with `\`, `?`, `#` | The well-known place is built only from a server name with no `/`, `\`, `@`, `?`, `#` or spaces |
| 3: version cache keyed on the raw URL | Keyed on the cleaned-up URL; the URL is built from it too |
| 4: login IDs in `toString` | `NetworkLogin` and `LoginStep.Complete` redact the login ID too |
| 5: space graph follows `m.space.parent` | Not changed: the brief asks for `SpaceServiceFilter.descendants`. Added to the emulator checks under open questions |
| 6 (should-fix): invalid Matrix IDs in `whoami` | A non-empty `bridge_bot`, `management_room` or `space_room` that is not a valid ID makes the answer malformed, so saved data is kept |
| 7 (should-fix): `{}` for login flows or logins | Required fields; an empty or ID-less answer is malformed and does not settle the version |
| 8: saves out of order | The snapshot is taken once it is the save's turn to write |
| 9 (should-fix): joined space before filters | Already fixed above (`spacesWaitingForRooms`); Handoff 2 says to cap retries |
| 10 (should-fix): refresh after cancel | A mutex makes a new refresh wait until a cancelled one has finished unwinding. The test fails without it |
| 11 (should-fix): proxy timeouts on long waits | For `display_and_wait`, a 408 or 504 without a Matrix error is `TimedOut` (call again) |
| 12: Metro scope | KDoc and Handoff 1 say to use `@SingleIn(SessionScope::class)` |
| 13: long lines, stale log | Three test lines wrapped; log already corrected |
| 14 (should-fix): test gaps | Tests for redacted `toString` on `NetworkLogin`, `RemoteProfile` and `Complete`; a release-build client refusing cleartext (CI only); invalid IDs in `whoami`; `{}` on flows and logins; `needsAnotherRefresh` for the new fields |

## Changes
New modules (no Element file edited):

| Module | Files |
|---|---|
| `features/networks/api` | `BridgeRegistry.kt` (interface, `isBridgeBotRoom`), `Network.kt` (models, `RefreshResult`). Test: `BridgeRegistryApiTest` |
| `features/networks/impl` | `discovery/BridgeDiscovery.kt`; `http/BridgeHttp.kt` (derived HTTP clients, `awaitAnswer`); `client/` `ProvisioningClient.kt`, `ProvisioningDtos.kt`, `ProvisioningMappers.kt`, `LoginModels.kt`, `BridgeResult.kt`; `registry/` `DefaultBridgeRegistry.kt`, `BridgeDirectory.kt`, `BridgeRoomGateway.kt`, `BridgeRegistryStore.kt`; `sdk/` `SdkBridgeRoomGateway.kt`, `BridgeRegistryFactory.kt` |
| `features/networks/test` | `FakeBridgeRegistry.kt` with `aNetwork`, `aNetworkLogin`, `aNetworkLoginFlow` |

About 2,150 lines of production code (with KDoc) and 1,830 of tests. More than the brief's estimate of 1,500, mostly the wire models and the persistence mapping.

Other new files:
- `.github/workflows/stonechat-networks-rig.yml`: the rig test workflow.
- `stonechat/testrig/scripts/rig_user.py`: prepares the rig users. Imports helpers from `rig_checks.py`, which is unchanged.
- `stonechat/scripts/junit_summary.py`: JUnit results as a table in the run summary; with `--require-class` it fails when a class did not run completely.

Changed Stonechat file: `.github/workflows/stonechat-build.yml` gained a unit-test step after the APK build (`:features:networks:api:testDebugUnitTest :features:networks:impl:testDebugUnitTest`), a results summary and a report upload.

Element files edited: none. The ledger in `UPSTREAM.md` is unchanged.

### The interface as built

```kotlin
interface BridgeRegistry {
    val networks: StateFlow<List<Network>>              // one per bridge, including bridges with no login
    val hiddenRoomIds: StateFlow<Set<RoomId>>           // management rooms
    val botUserIds: StateFlow<Set<UserId>>
    val roomBadges: StateFlow<Map<RoomId, NetworkBadge>> // added: lets the inbox recompose when badges change
    fun networkFor(roomId: RoomId): NetworkBadge?       // a lookup in roomBadges.value
    fun roomsOf(networkId: String): List<RoomId>
    suspend fun refresh(): RefreshResult                // one at a time, never throws
    fun cancelRefresh()                                 // added: stops a long invite backlog
}
fun isBridgeBotRoom(isDirect: Boolean, otherMemberIds: Collection<UserId>, botUserIds: Set<UserId>): Boolean

Network(bridgeUrl, networkId, name, iconMxcUrl, networkUrl, botUserId, commandPrefix, managementRoomId,
        loginFlows: List<NetworkLoginFlow>, logins: List<NetworkLogin>, reachability: BridgeReachability)
NetworkLogin(id, name, profile: RemoteProfile, state: LoginState, stateMessage, spaceRoomId: RoomId?)
NetworkLoginFlow(id, name: LocalizedText, description: LocalizedText?, requiredCapabilities, isSupported)
LocalizedText(text, key?, params: Map<String, String>)
LoginState = Connecting | Connected | TransientDisconnect | BadCredentials | UnknownError | Unknown(value)
BridgeReachability = REACHABLE | NOT_CHECKED | UNREACHABLE | UNAUTHORISED | NOT_ALLOWED | ERROR
NetworkBadge(networkId, name, iconMxcUrl)
RefreshResult(discovery: FOUND | NONE_PUBLISHED | COULD_NOT_ASK, bridgeCount, reachableBridgeCount,
              spacesJoined, spacesPending, invitesAccepted, invitesRemaining, cancelled,
              joinedRoomsUnavailable, spacesWaitingForRooms) + needsAnotherRefresh
```

The bridge client (internal to `impl`): `ProvisioningClient.whoami`, `loginFlows`, `logins`, `startLogin(flowId, existingLoginId?)`, `submitUserInput`, `submitCookies`, `waitForStep` (display_and_wait), `cancelStep`, `cancelLogin`, `logout`, `knownVersion`. Results are `BridgeResult.Success | Failure(BridgeError)` with `BridgeError` = `Unreachable`, `TimedOut`, `Unauthorised`, `NotAllowed`, `NotFound`, `BadStep`, `MissingCapability`, `NotSupported`, `ServerError`, `MalformedAnswer`, `RefusedRequest` (not sent: an unsafe URL or ID, or a bridge that discovery has not listed in this run). The client is given `isDiscovered`, which production wires to the session's `DiscoveredBridges`. Steps: `LoginStep.DisplayAndWait | UserInput | Cookies | Complete | Unsupported(type)`.

### Which tests cover what

| Area | Tests |
|---|---|
| Discovery | `BridgeDiscoveryTest` (28): valid list, empty list, missing file (404, 410), wrong types, cleartext, user info, fragment, query and dot segments dropped, trailing slashes and duplicates, at most 20, both places in order; could not ask for offline (one place or all), non-JSON 200, 5xx, 3xx (not followed), 400, 401, 403, 407, 408, 429, over 64 KiB, timeout, no places; `external_bridge_servers` ignored; an `http` homeserver not asked without cleartext; user info stripped; `DiscoveredBridges` updated; no auth header |
| Client | `ProvisioningClientTest` (42): exact path, bearer, `user_id`, `txn_id`, `login_id` and body of each call, and `user_id` and the token on all 10 endpoints; v4 and v3 whoami, flows and steps; every step type, unknown step, field and display types; M_UNRECOGNIZED and a plain 404 falling back to v3 and being remembered; M_NOT_FOUND not falling back; malformed and incomplete answers (not settling the version); every error kind; token read again after M_UNKNOWN_TOKEN; no, blank, invalid or unreadable token; unsafe URLs and IDs, cleartext, and undiscovered bridges refused with nothing sent; a redirect not followed; logs free of the token, user ID, phone numbers, login names and QR data; the capability allow-list; unreachable; timeouts; cancelling a wait; ID escaping; the derived client's interceptors and settings |
| Registry and membership | `DefaultBridgeRegistryTest` (26): (new in the audit rounds: one refresh at a time even after a cancel; saves queued out of order; invites only from spaces the SDK listed in this run, with `spacesWaitingForRooms` until then; no auto-accept for unreachable, unauthorised, not-allowed or malformed bridges; a malformed `whoami` keeping the saved network; the work context; no wait after the last join attempt) invited space joined, joined space untouched, left and banned spaces untouched, missing room info then present, `space_room` absent then present, invites accepted only inside the user's bridge space (outsider and another space left alone), joined rooms unreadable, rate limiting with the given wait, giving up after repeated rate limits, a 250-invite backlog in batches over three refreshes, cancelling, one refresh at a time, an unreachable bridge keeping its data without hiding others, unauthorised vs not allowed, whoami timeout, none published vs could not ask, empty and partial filter emissions, one space at two levels, cold start from the saved file with an empty first emission, burst saving |
| Persistence | `BridgeRegistryStoreTest` (8): round trip, no file, corrupted file, unknown version, bad IDs dropped, unsafe saved bridge URLs dropped, concurrent saves, a failed save keeping the old file |
| SDK adapters (CI only) | `MatrixIdReleaseTest` (2): bad IDs dropped with Element's real `RoomId` and `UserId` in release behaviour; `SdkBridgeRoomGatewayTest` (4) with `FakeMatrixClient` and `FakeSpaceService`; `BridgeRegistryFactoryTest` (3), including a release-build client refusing a cleartext bridge: the bridge client built from Element's real `NetworkBindingContainer` client has no `DynamicHttpLoggingInterceptor`, and the token is read from `SessionStore` each call |
| API | `BridgeRegistryApiTest` (5): bot-room function, login states, `needsAnotherRefresh`, redacted `toString` |
| Rig | `BridgeRigTest` (4), see below |

### Calls on the rig, with the version used
From `BridgeRigTest` in run 47749251682 (Tuwunel, dummybridge built from source, network ID `dummy`, bot `@dummybridgebot:example.org`):

| Call | Version | Result |
|---|---|---|
| well-known discovery (`http://localhost:8008`, cleartext allowed in tests) | | `http://localhost:29320`; with cleartext off the `http` homeserver is not asked: `CouldNotAsk` (since the audit fixes; "none published" in the first run) |
| `v3/logins` without `user_id` (a raw call) | v3 | refused, HTTP 401 |
| `whoami` before login | v4 | network, bot, flows `password, cookies, localstorage, displayandwait, webauthn`, no logins |
| `login/flows` | v4 | lists `password` |
| `login/start/password`, then `login/step/.../user_input` | v4 | `UserInput` then `Complete` |
| `logins` | v3 | lists the new login |
| `logout/{login}` | v3 | the login is gone from `whoami` |
| `whoami` for the user `rig_user.py` logged in (bridge restarted) | v4 | `space_room` present |
| registry `refresh()` 1 | | joined the space (`spacesJoined=1`) |
| registry `refresh()` 2 | | accepted the 3 chats (`invitesAccepted=3, invitesRemaining=0`); the outsider's invite stayed `INVITED` and was never joined; every chat has the `dummy` badge |

Answers:
1. **Do discovery, `whoami`, flows, a full login and logout work against the rig's real bridgev2 code?** Yes, all of them, over v4 (and v3 for `logins` and `logout`, which only exist there).
2. **Did the rig test show the user going from invited to joined, for the space and the chats, with the outsider's invite left alone?** Yes: invited to the space and 3 chats at the start, joined to all four after two refreshes, the outsider's room still invited and never in the join calls. The SDK was replaced by plain Matrix HTTP calls (`HttpRoomGateway`), so this says nothing about the SDK's own space filters.
3. **Double puppeting:** not tried (Part 8 cut, see Decisions).

## Decisions
- **No dependency injection yet.** The brief allows contributing the registry to the session graph. It is not contributed: `createBridgeRegistry(...)` in `impl/.../sdk/BridgeRegistryFactory.kt` builds it from `MatrixClient`, `SessionStore`, the app's `OkHttpClient`, `BuildMeta`, `CoroutineDispatchers` and the session scope. Reason: Metro was not applied to the new modules, so a binding mistake could not break the app's graph in a milestone where nothing asks for the registry. M4 adds the `@ContributesBinding(SessionScope::class)` wrapper when it first needs it.
- **Plain OkHttp, not Retrofit, for the provisioning client.** The v4/v3 fallback, Matrix error bodies, per-call timeouts and the "log only host, call name, status, errcode" rule are simpler to control directly. kotlinx-serialization does the JSON with its own `Json` (ignore unknown keys), not Element's `JsonProvider`.
- **The bridge client keeps only the user-agent interceptor** (an allow-list), rather than removing the logging interceptor by name. Any interceptor Element adds later is dropped too. Redirects are off so the token cannot follow a redirect to another host.
- **Discovery: only a clean answer can make the registry forget bridges.** A 2xx with a JSON object, or a 404 or 410, counts as "answered". A 5xx, 408, 429, a redirect (not followed), a 200 that is not JSON (a captive portal), an answer over 64 KiB, or a network error counts as "could not ask", and if any place could not be asked the result is `CouldNotAsk`, which keeps known data (audit c2). A well-known list with only unusable URLs falls through to the next place. Cleartext is allowed by `BuildMeta.isDebuggable` (`libraries/core/.../meta/BuildMeta.kt`).
- **v3 fallback only on `M_UNRECOGNIZED`, or a 404/405 without a Matrix error.** `M_NOT_FOUND` (unknown login) must not fall back. A version is remembered only after a successful answer, because the bridge checks auth before routing.
- **Token retry only on `M_UNKNOWN_TOKEN`**, as the brief says; `M_MISSING_TOKEN` maps straight to `Unauthorised`.
- **Logs name the call, not the path.** Paths can hold login IDs, and a WhatsApp login ID is a phone number. Timber logs e.g. `whoami localhost: HTTP 200`, never the path, token, body or `user_id`.
- **Login flows are checked against an allow-list of harmless capabilities** (audit e6). A flow that needs any capability Stonechat lacks is unsupported, including ones added to the API later. Only `webview_third_party_cookies` is allowed without support: it only says how the cookie web view should behave, which is M15's business.
- **`LocalizedText.params` are flattened to strings**: numbers as their text, a nested message by its `text`. Enough for M12 to translate.
- **The registry talks to the bridges through `BridgeDirectory`** (discovery plus `whoami`) as well as to the SDK through `BridgeRoomGateway`, so the registry tests need no HTTP and run on virtual time.
- **Membership budget per refresh:** up to 100 invites accepted per `refresh()`, 4 at a time with 1 s between batches; `M_LIMIT_EXCEEDED` waits the given time (5 s if none, capped at 2 min) and retries up to 4 times. A space joined in one refresh gets its chats accepted in a later refresh, once sync has delivered the space and the SDK lists it. `RefreshResult.needsAnotherRefresh` tells M4 to call again.
- **The space filters are read from when the registry is created**, after the saved file is loaded. This is not an app start-up hook: nothing creates the registry yet. Every space the SDK lists is kept in memory, but only bridge spaces are saved.
- **Saved file:** `stonechat-bridges.json`, version 1, in `sessionPaths.cacheDirectory`, written 2 s after the last change through a temporary file and a rename. Reachability is not saved; loaded networks show `NOT_CHECKED`.
- **`api` has a small test class** so that `:features:networks:api:testDebugUnitTest` exists: Element's build only creates the unit-test task for modules with `src/test`.
- **The rig test uses three users** prepared by `rig_user.py`: "bridged" (logged in by the script, bridge restarted, invites pending), "outsider" (invites "bridged" to an ordinary room) and "fresh" (the Gradle test logs it in through the typed steps and out again). The Gradle test cannot restart the bridge, so the "space_room appears after the bridge connects" check uses "bridged".
- **The rig test runs with `--rerun`**, because its environment is not a Gradle task input and a cached "skipped" result must never count.
- **Part 8 (double puppeting) was not attempted.** The coordinator asked for an efficient run on a low usage budget; Part 8 is first in the brief's cut order.

## Problems and open questions for the Director
1. **Leaving a bridged chat.** The registry accepts every invite inside the user's bridge space. If the user leaves a bridged chat and the bridge invites them again on a new message, the next refresh accepts it. Until archive exists this cannot be told apart from a new chat. How should this interact with leaving?
2. **Adding a bridge URL by hand.** Only URLs from the homeserver's well-known file may get the token. Should an owner be able to add one by hand (for a homeserver whose well-known they cannot edit)? It would need its own trust prompt.
3. **For the emulator run (T1 or M4):** check that (a) `spaceFiltersFlow` lists a bridge space at all once joined, and at which level; (b) its `descendants` include chats the user is only invited to, or only joined ones (if only joined, the registry never sees the invited chats and step 2 of membership does nothing, so the gateway would need another source such as the space's `m.space.child` state); (c) `getRoomInfo` returns `INVITED` for a pending invite after sync; (d) `joinRoom` on an invite works and maps `M_LIMIT_EXCEEDED` to `ClientException.MatrixApi` with `ErrorKind.LimitExceeded`.
4. **Space filters as the source of a bridge space's chats.** As the brief asks, the gateway reads `SpaceServiceFilter.descendants`. The SDK's space graph also follows `m.space.parent` claims from other spaces the user has joined, so a space the user joined could claim to sit under the bridge space, and its rooms would then count as bridge chats. This needs the bridge space's private room ID, so it is unlikely, but the emulator run should check it, and if the gateway ever reads children directly, only `m.space.child` in the bridge space itself should count.
5. `fi.mau.external_bridge_servers` in the well-known file is ignored (needs OpenID tokens, a later milestone).
6. **Chats in sub-spaces (WhatsApp communities, Discord servers) are a known limit for M4 and M7.** bridgev2 puts such chats in a space of their own under the user's bridge space. The registry only takes the rooms the SDK lists for the bridge space itself, so if the SDK does not list sub-space rooms there, those chats get no badge and their invites are not auto-accepted: they still show up as ordinary chats (or pending invites), not hidden. If sub-space filters are added later, the "inviter must be the bridge bot" check must stay in place first, because the space graph also follows `m.space.parent` claims from other spaces.
7. **CI cache for test dependencies.** `setup-gradle` restores its cache read-only on pull-request branches, from the default branch's cache, and that cache has never held the networks modules' test dependencies. So every PR run downloads them from Maven Central, which rate-limited the runners on 2026-12-07 (429, with a retry-after of up to about 22 hours seen by an auditor). Fix options for the Director: run the networks unit tests once on `stonechat` so its cache holds them, or add a mirror repository, which RULES.md says needs the owner's approval.
8. The production code is larger than the brief's estimate (about 2,150 lines with KDoc against about 1,500).

## For the next hand test
Nothing to try: nothing in this milestone is visible or called by the app.

## Handoff
1. To start things, M4 builds the registry once per session with `createBridgeRegistry(matrixClient, sessionStore, okHttpClient, buildMeta, dispatchers, sessionCoroutineScope, discoveredBridges)` (`features/networks/impl/.../sdk/BridgeRegistryFactory.kt`), and calls `refresh()`. The function is `internal`, so the Metro binding goes in the `impl` module. Use `@SingleIn(SessionScope::class)` with `@ContributesBinding(SessionScope::class)`: an unscoped binding would make a registry, with its own space-filter reader, for every injection. Create one `DiscoveredBridges` per session and pass the same instance to `createBridgeRegistry` and `createProvisioningClient`: the client only calls bridges that discovery has listed in this run, so run a `refresh()` before a login screen calls the client. The registry runs its own work on `dispatchers.io`, because the session scope is on the main thread.
2. Call `refresh()` again while `RefreshResult.needsAnotherRefresh` is true, with a cap on the number of tries (some causes, such as a space the SDK never lists or a login that never connects, do not clear on their own) (a space was just joined, a space is pending because sync has not delivered the invite, or invites remain), a few seconds apart. One refresh accepts at most 100 invites.
3. Timeouts: discovery 10 s per place (only 404 and 410 count as "no file"); `whoami` 20 s per bridge in the registry; ordinary client calls 15 s per read, 30 s per call. `waitForStep` (display_and_wait) waits up to 180 s; `BridgeError.TimedOut` from it (also a proxy's 408 or 504) means "call again with the same step", which the step's `txn_id` makes safe. Cancel the coroutine to stop.
4. The login screens use `createProvisioningClient(matrixClient, sessionStore, createBridgeHttpClient(okHttpClient), allowCleartext = buildMeta.isDebuggable, discoveredBridges)` and the internal `LoginStep` types. `cancelStep` goes back one step and returns the step to show; `cancelLogin` ends the login. The client refuses unsafe URLs and IDs with `BridgeError.RefusedRequest` before it reads the token. Start every login with `startLogin(bridgeUrl, flowId)`; it sends an empty `client_capabilities` list.
5. Treat rooms with no badge as normal rooms (the Tuwunel admin room is one). Hide `hiddenRoomIds`, and rooms for which `isBridgeBotRoom(...)` is true (M7 wires that).
6. `BridgeReachability.NOT_CHECKED` means "from the saved file, not asked since start". `UNAUTHORISED` is a token problem, not a network one.
7. The SDK has not run this code. Item 3 under open questions lists what the emulator run must check.
8. Rig: `stonechat-networks-rig.yml` runs `BridgeRigTest` against the rig and fails when it was skipped. Locally, without the `RIG_*` variables, the class skips itself.
9. `rig_user.py` leaves "bridged" with pending invites and never joins them; reuse it for later rig tests of the inbox.
10. Part 8 (double puppeting on the rig) is still open.
