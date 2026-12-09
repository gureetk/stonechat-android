# M12 More login steps

Status: in progress
Date: 2026-12-09
Branch and pull request: `m/12-more-login-steps`
Upstream base: Element X v26.11.1 (`stonechat` at `4d4f00ad`, M11)

## Result
(in progress)

## How it was verified
(in progress)

## Part 0: read and confirm (before any code)

- **mautrix-go** read at `main` `dff47b19` (2026-12-08) and at the tag `v0.33.0`.
  - `com.beeper.login_error_kind` came in on `main` with commit `8ab8177` (2026-12-01, "error: add error kind to RespError"). `v0.33.0` has no error kind at all. Values: `user_input`, `user_account`, `abandoned`, `remote_limit`, `unsupported`, `internal` (`unknown` is defined but "never sent").
  - On `main`, a login error that is not a `RespError` is written as `M_UNKNOWN` with kind `internal` (`respondWithLoginError` → `respondWithError(..., LoginErrorKindInternal)`). `M_NOT_FOUND` "Login not found" carries kind `abandoned`. `ErrTooManyLogins` (403) carries `user_account`, `ErrLoginLost` (410) carries `internal`, `ErrLoginAlreadyFinished` (410) carries none. New on `main`: `FI.MAU.BRIDGE.LOGIN_CANCELLED` and `FI.MAU.BRIDGE.LOGIN_TIMED_OUT` (410, kind `abandoned`), `FI.MAU.BRIDGE.LOGIN_DISCONNECTED` (410, no kind).
  - A failed submit still ends the process on both (`deleteLogin(login, ..., cancel=true, err)` in `executeStep`). On `main` the error is also kept for 10 minutes in `completedLogins`, so a repeated submit of the failed step gets the same error back; on `v0.33.0` it gets `M_NOT_FOUND`.
  - Repeating a submit: `doLoginStep` answers a repeated `txn_id` of the previous step with the current step (`sm.prev.TxnID == expectedTxnID`), and a submit that arrives while the same step is still running waits for that run instead of starting another (`sm.started`). So the same `txn_id` is safe to repeat, on both versions. A client that drops the connection does not stop the step on the bridge (`case <-ctx.Done(): return nil, ctx.Err()` only stops the answer).
  - `cancel` on a step: refused with `M_BAD_STATE` when the step has no `can_cancel` or the process does not implement `LoginProcessStepCancel`; these refusals leave the process open.
  - `user_input` now has `attachments` (type, `filename`, `content` as base64 bytes, `info.mimetype`, `info.w`, `info.h`, `info.size`; the list is not `omitempty`, so it can be `null`), fields have `autofill_domain`, and the type `captcha_code` exists. `LoginInputOption.UnmarshalJSONFrom` accepts a bare string or `{value, label}`.
  - Field `pattern` is checked by the bridge with Go's `regexp.MatchString`, which matches anywhere in the value (not anchored). Phone numbers are cleaned by `CleanPhoneNumber` (removes `-`, spaces, brackets; needs a leading `+`).
- **The rig's bridge**: `beeper/dummybridge` `main` `f96de85b` (2026-11-24) pins mautrix-go `v0.33.1-0.20261124181705-cd9fbdda8ed9`, from before the error kind. So the rig sends **no** `com.beeper.login_error_kind`. Its wrong-password answer is `M_UNKNOWN`, HTTP 500, "Internal error in login step" (its `SubmitUserInput` returns a plain Go error). Its password step has no `can_cancel`.
- **HTTP clients**: `ProvisioningClient.submitStep` used the short client (15 s connect/read/write, 30 s call) for every step type except `display_and_wait`. Submits and step cancels now use the wait client (`deriveWaitHttpClient`, 180 s read, 210 s call).
- **Implementors of `BridgeLoginApi`**: `ProvisioningClient` (production) and `FakeBridgeLoginApi` in `LoginRunnerTest.kt` (also used by `FakeNetworksBackend`). One anonymous delegate in `LoginRunnerTest` (`object : BridgeLoginApi by api`).
- **Autofill**: the build's Compose has `Modifier.semantics { contentType = ContentType.X }` (`androidx.compose.ui.autofill.ContentType`); Element's own password login uses it (`LoginPasswordView.kt`). Compose has no semantics for a web domain, so `autofill_domain` is decoded and kept, but cannot be handed to a password manager from Compose.

## Changes
(in progress)

## Decisions
(in progress)

## Problems and open questions for the Director

## For the next hand test

## Handoff
(in progress)
