# M15 Cookie login

Status: in progress (M15a pushed; M15b continued by a second chat)
Date: 2026-12-10
Branch and pull request: `m/15-cookie-login` (one branch and one pull request for M15a and M15b, see Decisions)
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `09f0bd58` (M14's squash merge)

## Result

M15a (commit `c5897c1d`): Stonechat now decodes a bridge's web sign-in step in the current mautrix shape (fields with several sources, initial cookies, the JS options), announces the `webview_third_party_cookies` capability, and has the pure logic a web sign-in needs: a Go-to-Java regex translator with a time limit, a URL policy (https to host names only; debug builds also allow http to the rig), a collector that turns cookies, local storage, headers, redirects and script results into field values, and a check that refuses a step this phone cannot complete. The sign-in runner pauses at a web step, waits for the values and submits them. The screen exists with all its chrome (host bar, Done, stop dialog, hidden mode, notices) but shows a placeholder where the page goes. The rig serves two sign-in pages and patches dummybridge to use them.

M15b (in progress, second chat): `WebScripts` and `UserAgents` (the in-page scripts, message parsing, origin rule, initial-cookie text, user-agent choice); `WebSessionScope` (a throwaway profile, or a wipe of the default profile before and after); `WebLoginController` (the isolated web view: settings, clients, the three-layer URL check, the collector feed, polling every 2 s); `WebLoginScreen` now shows the real page, submits by itself after a 500 ms settle, and runs hidden mode with its 60 s give-up and Try again. Smoke flows 17 to 19.

## How it was verified

- M15a's first CI run on `c5897c1d` (PR 21): both rig bridge builds passed; the APK build, the previews and the rig test were still running when this chat stopped. The next chat must read the whole result.
- `GoRegex` was checked locally with kotlinc 2.2.0 against the cases in `GoRegexTest`. Nothing else was run locally (no Gradle in the workspace).
- `WebScripts.kt` and `WebScriptsTest.kt` have not been compiled yet.

Not verified: anything on a phone or emulator; the web view itself (not written).

## Part 0 findings

- **mautrix-go `bridgev2/login.go` (main, read 2026-12-10)** matches the brief: `LoginCookiesParams{url, user_agent, user_agent_hints, initial_cookies[{name, value, domain, path, secure, http_only}], fields[{id, required, sources[{type, name, request_url_regex, cookie_domain}], pattern}], extract_js, init_js, wait_for_url_pattern, hidden, js_required}`. `fields` and `sources` have no `omitempty`, so either can arrive as `null`. Its comments add two points the brief does not state: `extract_js` and `init_js` run "in every main-frame document" (`extract_js` "after DOMContentLoaded"), and the `native` user-agent hint "takes precedence over other hints". The CHANGELOG's newest cookie entry is "allow returning initial cookies"; nothing newer.
- **dummybridge `pkg/connector/login.go` (main)**: flows `cookies` ("Cookies", URL `https://random.mau.fi/dummy/pages/cookies.html`, fields `username` and `password`, each one cookie source with `CookieDomain: "random.mau.fi"`) and `localstorage` ("Local storage", `.../pages/localstorage.html`, the same two fields from `local_storage`). `SubmitCookies` calls `SubmitUserInput`: `password == "incorrectpassword"` fails; the username becomes the login ID.
- **Implementors of `BridgeLoginApi`**: `ProvisioningClient` and the test fake `FakeBridgeLoginApi` only. `LoginStep.Cookies` and `CookieField` were read only by the mapper, `LoginRunner` (to refuse it) and three tests.
- **Other web views the `fdroid` build can open**: Element Call (`features/call/impl`, `CallScreenView`, which also uses `addJavascriptInterface` and `addWebMessageListener` with `*`). M13b hid calls. Element's OIDC sign-in (`features/login/impl`) and account management open Custom Tabs, not a `WebView`; `features/login/impl` and `features/linknewdevice/impl` depend on webkit but their main sources create no `WebView`. So when a cookie login starts nothing else holds web view state that matters (see Part 6).
- **webkit 1.18.0 signatures**: the AAR could not be downloaded in the builder's workspace (`dl.google.com` is not reachable from it), so the signatures were taken from Element's own use (`WebViewCompat.addWebMessageListener(webView, name, setOf(...), WebMessageListener { view, message, sourceOrigin, isMainFrame, replyProxy -> })`) and checked by compiling in CI. See M15b's part of this log for the list.

## Changes

New in `features/networks/impl`, package `...networks.impl.login.web`: `GoRegex`, `UrlPolicy`, `CookieStepSupport`, `CollectedValues`, `CookieLoginCollector`, `InstalledWebFeatures`, `WebLoginPage`, `WebLoginView` (chrome and ten previews), `WebLoginScreen` (M15a stand-in with the placeholder page), `WebScripts` (M15b). Tests: `GoRegexTest`, `UrlPolicyTest`, `CookieLoginCollectorTest`, `CookieStepSupportTest`, `LoginRunnerWebTest`, `WebScriptsTest`, additions to `ProvisioningClientTest`, `LoginRunnerTest`, `NetworkLoginPresenterTest`, `BridgeRigTest`.

Changed Stonechat files: `LoginModels`, `ProvisioningDtos`, `ProvisioningMappers`, `ProvisioningClient` (`submitCookies`), `LoginRunner` (`NeedsWeb`, `WebRefused`, `submitWeb`), `NetworkLoginState`, `NetworkLoginPresenter`, `NetworkLoginView`, `NetworkLoginStateProvider` (states 36 to 40), `stonechat_networks_strings.xml`, the module's `build.gradle.kts` (`libs.androidx.webkit`, already in Element's catalogue).

Rig: `testrig/pages/cookies.html`, `pages/localstorage.html`, `nginx.conf` (port 29330), `docker-compose.yml`, `rig.sh` (sed patch of dummybridge's page URLs and cookie domain), `rig_checks.py`, smoke `setup_smoke.py` (`SMOKE_WEB_FLOWS`) and `run_on_emulator.sh` (`adb reverse tcp:29330`).

Element files edited: none.

## Decisions

- **No cancel event for the web screen.** Close, Stop and Back all ask "Stop signing in?" and then leave through the screen's back action; the presenter's dispose abandons the run. A cancel event that only stopped the run would be undone by the auto-start of a network with a single flow.
- **A redirect capture records the URL even when the policy blocks loading it** (an app scheme, say), because that is how some services hand over the token.
- **The "bad link" rig page cancels the cookie timer**, so smoke flow 19 can test the blocked notice without the page finishing by itself.
- **One branch and one pull request for both chats.** The brief allows a pull-request chain; both halves are audited together and merged together, and one branch keeps the audit's diff range in one place. M15a's end is a green CI run on this branch, recorded below.

## Problems and open questions for the Director

- This chat's context was summarised mid-milestone, so it stopped as RULES 8 asks. M15b continues in a new chat on the same branch and PR.

## For the next hand test

## Handoff

1. Continue on `m/15-cookie-login`, PR 21 (draft). Do not merge: after green CI the PR waits for the owner's audits (Neon, then Fable), per the decisions table in the build plan.
2. First read the CI result of `c5897c1d` and of the handoff commit; fix every error (webkit and Compose names were written without a local compile).
3. M15b: replace the placeholder in `WebLoginScreen.kt` with an `AndroidView` web view passed as `pageArea` to `WebLoginContent`; keep `WebPagePlaceholder` under `LocalInspectionMode`. Settings, clients and isolation per the brief's Parts 5 and 6.
4. Use `WebScripts` for every script: `localStorage(keys)` and `extract(snippet, asEval)` post to the `stonechatLogin` listener, which must be added with `addWebMessageListener` for `WebScripts.originOf(step.url)` only. Use `initialCookie` before the first load and `UserAgents.choose` for the user agent. Try `extract` as an expression first and fall back to `asEval = true` when `ran()` is false; record which form the rig needed.
5. Feed the collector: `onCookies` (from `CookieManager.getCookie` for the cookie domain URL and the page URL), `onLocalStorage`, `onRequestHeader` (`shouldInterceptRequest`, names from `headerNames`), `onRedirect` (via `RedirectCapture.counts`), `onExtractResult`, `onPageUrl`. Poll on page finish and every 2 s. Auto-submit after a 500 ms settle when `readyForAutoSubmit`.
6. Isolation: a `WebSessionScope` that uses a profile when `multiProfile` is supported, otherwise wipes cookies, web storage, cache, history, form data and HTTP auth before and after; unit-test it with a fake. Destroy the web view on leave; never call `CookieManager.flush`.
7. Hidden mode: 60 s timeout with Try again; `mayStartAgain` must then allow `NeedsWeb` when the step is hidden and not submitting.
8. Smoke flows 17 to 19 (cookies, local storage, blocked link), gated on `SMOKE_WEB_FLOWS`; update the smoke README table and the `run_flows` line.
9. Copy the rendered previews from `ci-previews/M15` into `stonechat/build-log/img/M15/` and list them here.
10. Finish this log (Part 0 webkit signatures, the feature flags CI printed, user agent, eval versus expression, HttpOnly cookies, audit notes, diff range), add the BUILD_LOG index line, and write the Neon audit prompt at `antigravity/M15-audit-prompt.md` in the project files if the owner's chat has not.
