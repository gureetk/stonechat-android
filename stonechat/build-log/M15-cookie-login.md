# M15 Cookie login

Status: partial: Neon audit fixes in progress (3 of 13 done), not merged
Date: 2026-12-10
Branch and pull request: `m/15-cookie-login` (one branch and one pull request for M15a and M15b, see Decisions)
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `09f0bd58` (M14's squash merge)

## Result

M15a (commit `c5897c1d`): Stonechat now decodes a bridge's web sign-in step in the current mautrix shape (fields with several sources, initial cookies, the JS options), announces the `webview_third_party_cookies` capability, and has the pure logic a web sign-in needs: a Go-to-Java regex translator with a time limit, a URL policy (https to host names only; debug builds also allow http to the rig), a collector that turns cookies, local storage, headers, redirects and script results into field values, and a check that refuses a step this phone cannot complete. The sign-in runner pauses at a web step, waits for the values and submits them. The screen exists with all its chrome (host bar, Done, stop dialog, hidden mode, notices) but shows a placeholder where the page goes. The rig serves two sign-in pages and patches dummybridge to use them.

M15b (second chat): the placeholder is now the network's real sign-in page, in an isolated web view. The person sees the page under a bar with a lock and the page's host, signs in as usual, and Stonechat reads only the cookies, local-storage values, request headers, redirect address or script result the bridge asked for, then sends them to the bridge by itself (or when the person taps Done). The page runs in a throwaway web view profile where the phone's web view supports it, and otherwise every web view cookie, storage, cache, history, form data and saved password is wiped before the page opens and again when it closes. The page cannot leave `https` (plus the rig's `http` pages in debug builds): a link, redirect or form post elsewhere is stopped and the screen says so. Hidden sign-ins run behind a "Signing in…" screen and give up after a minute with Try again. On the CI emulator a cookie sign-in and a local-storage sign-in through the rig's bridge both completed by themselves, and a link to an `http` page was stopped.

## How it was verified

- M15a's own CI run on `c5897c1d` was superseded by the handoff commit `f4e8441e`, whose run was green for the APK build, the networks unit tests, the previews and the rig test (its smoke run was cancelled by the next push).
- M15b round 1, `15b23f01` (PR 21): `fdroid` debug build green; networks unit tests 504 passed, 7 skipped (the rig tests, which run in the rig workflow), including the new `WebSessionScopeTest` (6) and `NetworkLoginPresenterTest` (24, one new); rig workflow green: `BridgeRigTest` 7 of 7, the patched bridge lists `cookies` and `localstorage`, its cookie step decodes with host `localhost` and two cookie sources on `localhost`, and `submitCookies` with the wrong password gets the bridge's error; previews rendered. Smoke: every earlier flow passed; in flow 19 the page loaded, Maestro read its text, and the screen collected the two cookies and submitted them by itself ("login step: complete", "Dummy is connected"), but the flow's tap in the middle of the screen missed the "Go somewhere bad" link, so the blocked notice never showed and the flow failed. Fixed in round 2 by tapping the link by its text.
- Round 2, `1d21e81f`: build, unit tests, rig and previews green. Smoke: flow 19 now tapped the link, the blocked notice showed, the host stayed `localhost` and nothing was sent ("web sign-in blocked a navigation"); its last step expected the Dummy screen after Stop, but leaving the login goes back to the Networks list. Fixed in round 3.
- **Round 3, `4a2a34d0`: everything green.** `fdroid` debug build; networks unit tests 504 passed, 7 skipped (rig-only); rig workflow `BridgeRigTest` 7 of 7; previews rendered; emulator smoke `exit 0` with every flow passing, including the new `19_web_login_blocked` (notice shown, host kept, Stop back to the Networks list with no new account), `17_web_login_cookies` (Maestro read the page's own text "Rig page: loading"; the screen read the two cookies on `localhost` and submitted them by itself; "Dummy is connected") and `18_web_login_localstorage` (the values came through the origin-restricted message listener, `listener=true`, and the screen submitted by itself; "Dummy is connected"), and the invitee's flows.
- What the emulator's web view (API 33 image) reported: `WebFeatures(webMessageListener=true, documentStartScript=true, multiProfile=false)`. So CI ran **wipe mode**; profile mode has only its unit tests (`WebSessionScopeTest`) and compiles. User agent used on the rig: `NATIVE` (the rig's bridge sends no hints and no string). `extract_js`: the rig's bridge sends none, so whether real snippets need the expression or the `eval` form is not known. `HttpOnly` cookies: not tested (the rig page sets its cookies from script).
- Not verified on CI: the Done button path (the rig's values always satisfy the automatic submit; Done is covered by the presenter test), hidden mode, initial cookies, header and redirect sources.
- `GoRegex` was checked locally with kotlinc 2.2.0 against the cases in `GoRegexTest`. Nothing else was run locally (no Gradle in the workspace).

Images (rendered in CI, copied from `ci-previews/M15`), under `img/M15/`: `stonechat_WebLoginContent_{Day,Night}_0` to `_9` (the screen around the page: Done disabled, Done enabled, sending, the stop dialog, the restart note, a blocked navigation, a long punycode host, hidden mode signing in, hidden mode gave up, the page failed to load) and `stonechat_NetworkLoginView_{Day,Night}_36` to `_40` (the four refusals and the web sign-in inside the login screen). The page itself cannot be rendered in Paparazzi: previews draw "The web page opens here" in its place.

Not verified: anything on a phone; any real network's page (Meta, Google and others may block or change behaviour in an embedded browser, ask for passkeys or captchas); the `desktop` user agent on a real site; hidden mode (the rig has no hidden step); `init_js`, `extract_js`, request-header and redirect sources (the rig's bridge uses none); initial cookies; profile mode (see the feature line below); an old web view without the newer features; whether `HttpOnly` cookies come back from `getCookie` (the rig page sets its cookies from script, so they are not `HttpOnly`).

## Part 0 findings

- **mautrix-go `bridgev2/login.go` (main, read 2026-12-10)** matches the brief: `LoginCookiesParams{url, user_agent, user_agent_hints, initial_cookies[{name, value, domain, path, secure, http_only}], fields[{id, required, sources[{type, name, request_url_regex, cookie_domain}], pattern}], extract_js, init_js, wait_for_url_pattern, hidden, js_required}`. `fields` and `sources` have no `omitempty`, so either can arrive as `null`. Its comments add two points the brief does not state: `extract_js` and `init_js` run "in every main-frame document" (`extract_js` "after DOMContentLoaded"), and the `native` user-agent hint "takes precedence over other hints". The CHANGELOG's newest cookie entry is "allow returning initial cookies"; nothing newer.
- **dummybridge `pkg/connector/login.go` (main)**: flows `cookies` ("Cookies", URL `https://random.mau.fi/dummy/pages/cookies.html`, fields `username` and `password`, each one cookie source with `CookieDomain: "random.mau.fi"`) and `localstorage` ("Local storage", `.../pages/localstorage.html`, the same two fields from `local_storage`). `SubmitCookies` calls `SubmitUserInput`: `password == "incorrectpassword"` fails; the username becomes the login ID.
- **Implementors of `BridgeLoginApi`**: `ProvisioningClient` and the test fake `FakeBridgeLoginApi` only. `LoginStep.Cookies` and `CookieField` were read only by the mapper, `LoginRunner` (to refuse it) and three tests.
- **Other web views the `fdroid` build can open**: Element Call (`features/call/impl`, `CallScreenView`, which also uses `addJavascriptInterface` and `addWebMessageListener` with `*`). M13b hid calls. Element's OIDC sign-in (`features/login/impl`) and account management open Custom Tabs, not a `WebView`; `features/login/impl` and `features/linknewdevice/impl` depend on webkit but their main sources create no `WebView`. So when a cookie login starts nothing else holds web view state that matters (see Part 6).
- **webkit 1.18.0 signatures**: the AAR cannot be downloaded in the builder's workspace (`dl.google.com` is blocked there), so the signatures were taken from Element's own use and from the AndroidX reference, then checked by compiling in CI (round 1 compiled with no error). Used: `WebViewFeature.isFeatureSupported(String)` with `WEB_MESSAGE_LISTENER`, `DOCUMENT_START_SCRIPT`, `MULTI_PROFILE`; `WebViewCompat.addWebMessageListener(WebView, String jsObjectName, Set<String> allowedOriginRules, WebViewCompat.WebMessageListener)` with the listener `(WebView, WebMessageCompat, Uri sourceOrigin, Boolean isMainFrame, JavaScriptReplyProxy)`; `WebViewCompat.addDocumentStartJavaScript(WebView, String, Set<String>): ScriptHandler`; `WebViewCompat.setProfile(WebView, String)`; `ProfileStore.getInstance()`, `getOrCreateProfile(String)`, `getProfile(String): Profile?`, `getAllProfileNames(): List<String>`, `deleteProfile(String)` (throws while a web view uses the profile); `Profile.getCookieManager()`, `Profile.getWebStorage()`. Nothing the brief named was missing. Element's call screen notes that some Huawei web views older than Chromium 119 claim `WEB_MESSAGE_LISTENER` but drop the messages; Stonechat does not special-case that (local storage and `extract_js` would then never fill, and Done stays disabled unless cookies fill the fields).

## Changes

New in `features/networks/impl`, package `...networks.impl.login.web`: `GoRegex`, `UrlPolicy`, `CookieStepSupport`, `CollectedValues`, `CookieLoginCollector`, `InstalledWebFeatures`, `WebLoginPage`, `WebLoginView` (chrome and ten previews), `WebLoginScreen` (M15a stand-in with the placeholder page), `WebScripts` (M15b). Tests: `GoRegexTest`, `UrlPolicyTest`, `CookieLoginCollectorTest`, `CookieStepSupportTest`, `LoginRunnerWebTest`, `WebScriptsTest`, additions to `ProvisioningClientTest`, `LoginRunnerTest`, `NetworkLoginPresenterTest`, `BridgeRigTest`.

Changed Stonechat files: `LoginModels`, `ProvisioningDtos`, `ProvisioningMappers`, `ProvisioningClient` (`submitCookies`), `LoginRunner` (`NeedsWeb`, `WebRefused`, `submitWeb`), `NetworkLoginState`, `NetworkLoginPresenter`, `NetworkLoginView`, `NetworkLoginStateProvider` (states 36 to 40), `stonechat_networks_strings.xml`, the module's `build.gradle.kts` (`libs.androidx.webkit`, already in Element's catalogue).

Rig: `testrig/pages/cookies.html`, `pages/localstorage.html`, `nginx.conf` (port 29330), `docker-compose.yml`, `rig.sh` (sed patch of dummybridge's page URLs and cookie domain), `rig_checks.py`, smoke `setup_smoke.py` (`SMOKE_WEB_FLOWS`) and `run_on_emulator.sh` (`adb reverse tcp:29330`).

M15b adds `WebSessionScope` (and its `WebSessionStore` interface), `WebLoginController` (with `AndroidWebSessionStore`) and replaces the stand-in in `WebLoginScreen`; `NetworkLoginPresenter.mayStartAgain` also lets a hidden web step that is not sending start again. Tests: `WebSessionScopeTest`, one more case in `NetworkLoginPresenterTest`. Smoke: flows `17_web_login_cookies`, `18_web_login_localstorage`, `19_web_login_blocked`, their README rows, the gated `run_flows` line and a log section for the web sign-in lines in `run_on_emulator.sh`.

Element files edited: none.

## Decisions

- **No cancel event for the web screen.** Close, Stop and Back all ask "Stop signing in?" and then leave through the screen's back action; the presenter's dispose abandons the run. A cancel event that only stopped the run would be undone by the auto-start of a network with a single flow.
- **A redirect capture records the URL even when the policy blocks loading it** (an app scheme, say), because that is how some services hand over the token.
- **The "bad link" rig page cancels the cookie timer**, so smoke flow 19 can test the blocked notice without the page finishing by itself.
- **One branch and one pull request for both chats.** The brief allows a pull-request chain; both halves are audited together and merged together, and one branch keeps the audit's diff range in one place. M15a's end is a green CI run on this branch, recorded below.

- **M15b: every main-frame address is checked three times.** `shouldOverrideUrlLoading` (links, scripts, `intent:` and app schemes; not called for form posts or the first load), `shouldInterceptRequest` for main-frame requests (form posts too: a blocked one gets an empty 403 instead of being fetched) and `onPageStarted` (server redirects, which neither of the others reliably sees: the page is stopped and goes back one page when it can). The blocked notice stays until the next allowed navigation.
- **`window.open` and `target="_blank"` load in the same view** (multiple windows off), through the same checks.
- **Messages from the page are taken from main frames only**, on top of the listener's origin rule, so an embedded frame of the login origin cannot post values.
- **`extract_js` runs as an expression first; if that does not parse, through `eval` for the rest of the step.** Logged as "extract_js ran=... as expression|eval". The rig's bridge sends no `extract_js`, so which form real bridges need is not known yet.
- **Wipe mode waits for `removeAllCookies` to finish before the page loads**; `close()` wipes again without waiting. Cache and history are cleared through the web view (`clearCache(true)`, `clearHistory`) before the first load and before `destroy()`.
- **A profile that cannot be deleted at once** (a destroyed web view lets go of it a moment later) is retried five times a second apart; its cookies and storage are removed first; any profile with the `stonechat-login-` prefix still there is deleted at the start of the next sign-in. Other profiles are never touched.
- **Automatic submit**: once the collector says ready, wait 500 ms, read every source once more, wait 300 ms for the local-storage message, and submit only if nothing changed in between (any change restarts the wait).
- **Hidden mode is built, not cut**: the page runs in a 1 by 1 dp view; after 60 s without a submit the screen shows "Could not finish signing in." with Try again (which ends the old login on the bridge and starts the flow again) and Close. The page keeps running behind it, so a late value can still submit.
- **Autofill is off for the page** (`IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, Android 8 and later), as the brief says; a password manager cannot fill the network's login form. The owner may want this the other way.
- **If no web view can be made** (no web view package), the screen shows "The page could not be loaded" instead of crashing.

## Problems and open questions for the Director

- M15a's chat was summarised mid-milestone and stopped as RULES 8 asks; M15b was finished by a second chat on the same branch and PR.
- Autofill off (decision above) may be unwelcome for people who use a password manager; worth asking the owner after the hand test.
- The hidden-mode failure text says "or choose another way to sign in" but that screen offers Try again and Close only (the stop dialog then leads back to the network's screen, where another way can be chosen).

## Audit notes

- Diff range: `09f0bd58...m/15-cookie-login` (M14's squash merge to the head of PR 21). Element files edited: none; the only Gradle change is `libs.androidx.webkit` in `features/networks/impl/build.gradle.kts`.
- The Neon audit prompt is at `antigravity/M15-audit-prompt.md` in the project files. Questions for the auditor, from the brief:
  - Can a web page reach anything in Stonechat or the bridge's data: a JavaScript bridge, an exposed object, a message listener on an origin it should not have, an intent URL, a custom scheme, a `file:` or `content:` load, a `javascript:` URL, a download, a permission prompt, a window opened outside the policy?
  - Does `UrlPolicy` hold for redirects (HTTP 30x to a blocked target, `shouldInterceptRequest` for subresources, the very first load, `loadUrl` with headers, a meta refresh to `intent:`), userinfo tricks, IDN look-alikes, IPv6 and decimal or hex IPv4 forms (`http://2130706433/`), and `about:` pages?
  - Can the `extract_js` or `init_js` text from a malicious bridge do harm beyond the login page?
  - Does everything wipe: cookies, storage, cache, history, form data, saved HTTP auth, the profile, the web view itself, on success, cancel, error, process death and the next start? Is anything written to disk that survives?
  - Are the collected values ever visible: log, `toString`, exception messages, saved state, a screenshot (FLAG_SECURE), the recent-apps card, the accessibility tree, the clipboard?
  - Is the regex handling safe: the translator, the 50 ms deadline, the length caps, a pattern valid in Go that means something else in Java? Can a translation, or a missing one, make a required field accept the wrong value?
  - Does the rig patch (`sed` of dummybridge, the local pages on `127.0.0.1:29330`) stay out of release builds and the shipped app?

## Neon audit fixes

The Neon audit stopped part way (the auditor ran out of usage). Its partial report is in the project files as `antigravity/M15-audit-report-neon.md`. Items 1 to 13 are to be fixed on this branch, plus the cheap nits 14 to 21.

| Item | What | State |
| :--- | :--- | :--- |
| 1 | `GoRegex` could hang on a catastrophic pattern | Done. Patterns with nested repetition (`(a+)+`, `(a|aa)*`) and non-RE2 syntax (back-references, look-arounds, atomic groups, possessive quantifiers, `\C`) are refused at compile time. Each match runs on a daemon worker thread with a timeout; after two stuck matches the process stops using regexes for the rest of its life. Tests in `GoRegexTest` (13, run locally). |
| 6 | Local and single-label names allowed in release | Done. `UrlPolicy` blocks single-label hosts and `localhost`, `.local`, `.internal`, `.intranet`, `.lan`, `.home`, `.corp`, `.localdomain`, `home.arpa`, `.test`, `.invalid` (new reason `LOCAL_NAME`), in debug too, except the rig's hosts in debug. Release-mode test in `UrlPolicyTest` (run locally). |
| 12 | A retry could start before the bridge ended the old process | Done. `LoginRunner` waits for the old run to finish and for its cleanup (the bridge's cancel), five seconds at most, before it starts the new one. Two tests in `LoginRunnerWebTest`. Not run locally; CI runs them. |
| 2, 3, 4, 5, 7, 8, 9, 10, 11, 13, nits 14 to 21 | | Not started. Plan in Handoff. |

CI on `b2a24406` (fixes 1, 6, 12): all seven checks green: fdroid debug build with the networks unit tests, the rig (both homeserver configs and the networks code against the rig), previews rendered and published, and the emulator smoke test. The per-test counts were not read (the test report artifact could not be downloaded from this workspace).

## For the next hand test

When there is a phone (the comprehensive hand test after the audits):

1. Settings, Networks, a network whose sign-in is a web page (Meta's Messenger or Instagram first), its web sign-in. The page opens under a bar with a lock and the site's host; the window cannot be screenshotted.
2. Sign in as usual. The screen should finish by itself, or Done becomes available once the bridge's values are there; Done sends them. Then "Connected".
3. Note anything the site refuses (an "unsupported browser" page, a passkey or captcha it insists on) and which host the bar showed.
4. Start a second sign-in to the same network: the page must start signed out (nothing from the first).
5. Start one more and leave with the close button: "Stop signing in?", Stop; the network's screen comes back and nothing is connected.
6. If the site opens a link to another app or an `http` page, the screen should say it stopped the page and stay where it was.

## Handoff

1. M15 is on `m/15-cookie-login`, PR 21 (draft). Do not merge. The owner's order: Neon fixes (this work), then a Fable audit, then one comprehensive hand test, then A01, then M16. Each audit only when the owner says so.
2. The previous chat was summarised part way through the Neon fixes and stopped under RULES 8. Continue the remaining items from the "Neon audit fixes" table; the report is `antigravity/M15-audit-report-neon.md` in the project files.
3. Plan for 2 (profile mode): one fixed profile name (`stonechat-login`). At open, delete leftover `stonechat-login-*` profiles (Chromium refuses to delete a profile loaded in this process, so a failed delete falls back to a wipe), get-or-create the fixed profile and wipe it, waiting for the cookie removal, before ready; wipe it again at close. Store interface: `profileNames()`, `deleteProfile(name): Boolean`, `createProfile(name)`, `wipeProfile(name?, done)`. Update `WebSessionScopeTest`.
4. Plan for 3 (wipe): `WebStorageCompat.deleteBrowsingData(webStorage, Runnable)` when `WebViewFeature.DELETE_BROWSING_DATA` is supported, else the old calls; `removeAllCookies` then `flush()`; for the default profile also clear http auth, form data and `GeolocationPermissions.clearAll()`. Note in Decisions that Element Call (hidden since M13b) shares the default profile on phones without profiles.
5. Plan for 4, 5, 7, 8: initial cookie domain must be the login host or a parent of it and not a public suffix (OkHttp `topPrivateDomain()`), rig hosts in debug only, signature `initialCookie(cookie, loginHost, isDebug)`; header sources only from hosts inside the login site's registrable domain; cookie sources read `getCookie` for the cookie domain (default: login host) and the login URL, not the current page; `RedirectCapture` records only addresses `UrlPolicy` allows unless the source has its own `request_url_regex`. Update the collector tests that assert the old behaviour.
6. Plan for 9, 10, 11, 13: check the message's `sourceOrigin` equals the login origin and pass it to `onLocalStorage`; override `onRenderProcessGone` (return true, mark failed, release the view); run `extract_js` without `eval` (expression in its own function, function bodies through `new Function`, call the result if it is a function) and update `WebScriptsTest`; clear the blocked notice on the next allowed page, except right after our own go-back.
7. Nits: 15 web debugging only in debug builds; 16 cancel the file chooser with `onReceiveValue(null)` and return true; 17 length cap in `cleanWebValues`; 18 UPSTREAM.md M15 line; 19 wrap lines over 160 characters; 20 rig `cookies.html` timer to about 8 s; 21 make flow 17's page-text check mandatory. For controller coverage, move the navigation and message decisions out of `WebLoginController` into a pure object with tests.
8. Behaviour changes to report to the owner when done: local names blocked; nested-repetition patterns refused; retry waits up to 5 s for the bridge; and, from the plan, cookie domain defaulting to the login host, header sources and redirect capture limited to the login site, fixed profile name.
9. The web view lives in `login/web/WebLoginController.kt`; isolation in `WebSessionScope.kt`. The CI emulator (API 33) has no `MULTI_PROFILE`, so CI covers wipe mode only. The rig's bridge offers only cookie and local-storage sources.
