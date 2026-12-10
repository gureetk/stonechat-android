# M15 Cookie login

Status: in progress (M15a)
Date: 2026-12-10
Branch and pull request: `m/15-cookie-login` (one branch and one pull request for M15a and M15b, see Decisions)
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `09f0bd58` (M14's squash merge)

## Result

(in progress)

## How it was verified

(in progress)

## Part 0 findings

- **mautrix-go `bridgev2/login.go` (main, read 2026-12-10)** matches the brief: `LoginCookiesParams{url, user_agent, user_agent_hints, initial_cookies[{name, value, domain, path, secure, http_only}], fields[{id, required, sources[{type, name, request_url_regex, cookie_domain}], pattern}], extract_js, init_js, wait_for_url_pattern, hidden, js_required}`. `fields` and `sources` have no `omitempty`, so either can arrive as `null`. Its comments add two points the brief does not state: `extract_js` and `init_js` run "in every main-frame document" (`extract_js` "after DOMContentLoaded"), and the `native` user-agent hint "takes precedence over other hints". The CHANGELOG's newest cookie entry is "allow returning initial cookies"; nothing newer.
- **dummybridge `pkg/connector/login.go` (main)**: flows `cookies` ("Cookies", URL `https://random.mau.fi/dummy/pages/cookies.html`, fields `username` and `password`, each one cookie source with `CookieDomain: "random.mau.fi"`) and `localstorage` ("Local storage", `.../pages/localstorage.html`, the same two fields from `local_storage`). `SubmitCookies` calls `SubmitUserInput`: `password == "incorrectpassword"` fails; the username becomes the login ID.
- **Implementors of `BridgeLoginApi`**: `ProvisioningClient` and the test fake `FakeBridgeLoginApi` only. `LoginStep.Cookies` and `CookieField` were read only by the mapper, `LoginRunner` (to refuse it) and three tests.
- **Other web views the `fdroid` build can open**: Element Call (`features/call/impl`, `CallScreenView`, which also uses `addJavascriptInterface` and `addWebMessageListener` with `*`). M13b hid calls. Element's OIDC sign-in (`features/login/impl`) and account management open Custom Tabs, not a `WebView`; `features/login/impl` and `features/linknewdevice/impl` depend on webkit but their main sources create no `WebView`. So when a cookie login starts nothing else holds web view state that matters (see Part 6).
- **webkit 1.18.0 signatures**: the AAR could not be downloaded in the builder's workspace (`dl.google.com` is not reachable from it), so the signatures were taken from Element's own use (`WebViewCompat.addWebMessageListener(webView, name, setOf(...), WebMessageListener { view, message, sourceOrigin, isMainFrame, replyProxy -> })`) and checked by compiling in CI. See M15b's part of this log for the list.

## Changes

(in progress)

## Decisions

- **One branch and one pull request for both chats.** The brief allows a pull-request chain; both halves are audited together and merged together, and one branch keeps the audit's diff range in one place. M15a's end is a green CI run on this branch, recorded below.

## Problems and open questions for the Director

## For the next hand test

## Handoff
