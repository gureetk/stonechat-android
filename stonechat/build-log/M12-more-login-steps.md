# M12 More login steps

Status: done
Date: 2026-12-09
Branch and pull request: `m/12-more-login-steps`, pull request #17
Upstream base: Element X v26.11.1 (`stonechat` at `4d4f00ad`, M11)

## Result
A bridge that asks for typed answers now gets a real form instead of "This step is not supported yet". Phone number, code, password, token, username, email, URL, domain, a choice (radio rows, or a dropdown past five), and a captcha with its picture all show as one screen per step with a Stonechat heading ("Enter your phone number", "Enter the code", "Sign in" and so on), the bridge's instructions under it, a note that answers go only to the bridge on the user's own server, and a coral Continue pinned at the bottom. The screen is secure (no screenshots) while a form is up.

A failed sign-in now says what went wrong in plain words, by the bridge's error kind and code ("That did not work", "This account cannot be used", "Too many tries", "No more accounts", "The bridge had a problem", "Sign-in failed" when the bridge gives no kind), with the bridge's own sentence under it. "Try again" starts over but keeps the username, phone number and similar answers, and says "Signing in again from the start." A step that offers Back gets a Back button. A sign-in that answers slowly is repeated safely instead of failing. Reconnecting a signed-out account says "Reconnect <network>".

On the rig, a wrong password shows the generic "Sign-in failed" (the rig's bridge sends no error kind), and Back (`cancelStep`) reaches the bridge but is refused there, because dummybridge does not support cancelling a step.

## How it was verified
CI on pull request #17.
- Run 1 (`a4a6e60e`): the networks rig workflow green, with the new rig test (lines quoted below); the `fdroid` build failed on one string (an unescaped apostrophe in `screen_stonechat_login_error_internal_body`, "Invalid unicode escape sequence"). The Kotlin of `features/networks/impl` compiled (one warning, fixed).
- The rig test `M12 a wrong password fails with the bridge's error, back is refused, and the runner completes a form login` reported, against dummybridge `main` (mautrix-go of 2026-11-24):
  - `password step: fields [username:username, password:password], canCancel false, txn_id true`
  - `cancelStep (Back) on the password step: BadStep M_BAD_STATE "Login process does not support cancelling steps" kind UNKNOWN`: **`cancelStep` reaches the rig bridge and is refused there**, because dummybridge's login process does not implement step cancelling. A working Back could not be shown on the rig.
  - `wrong password: ServerError HTTP 500 M_UNKNOWN "Internal error in login step" kind UNKNOWN -> Bridge(message=Internal error in login step, kind=UNKNOWN)`: no error kind, so the screen's wording is the generic "Sign-in failed".
  - `the same submit again (same txn_id): ServerError HTTP 500 M_UNKNOWN "Internal error in login step"`: the bridge answers a repeated submit of a failed step with the same error (it keeps finished logins for 10 minutes), so repeating is safe here too.
  - `cancel after the failure: NotFound`: the bridge had already ended the process itself.
  - `runner: form with 2 fields -> Completed`: `LoginRunner` with the real `ProvisioningClient` completed a form login on the rig.
- Run 2 (`8eee4f77`): the `fdroid` debug APK built (both APKs uploaded); 431 of 432 networks unit tests passed, 1 failed: `LoginRunnerTest` "a bridge that answers every wait at once with a new step ... ends as expired" expected `afterFirstStep=false`, but five different QR steps had been shown, so `true` is the intended result. The test was corrected. Previews rendered and were published; the rig workflow was green again.
- Run 2 emulator smoke test: green. Every flow passed for both accounts (smoker 01, 02, 03, 04, 06, 07, 08, 09, 10, 12, 11; invitee 01, 02, 05), 02_firstrun first time. Flow `12_form_login_error` typed a wrong password, reached the failure screen with the generic wording ("Sign-in failed" group of the assertion), tapped Try again, and saw the form again with the username kept, the note "Signing in again from the start." and Sign in disabled. Flow `11_form_login` signed in through the username and password form and reached the Connected screen.
- Run 3 (`36321857`, the captcha picture scaled to the column): `fdroid` debug APK built, all networks unit tests passed, the rig workflow green, previews rendered and published (the images in this folder are from this run).
- Previews: `NetworkLoginView` rendered by Paparazzi in CI and published to `ci-previews/M12`; all 72 images (Day and Night, states 0 to 35) are under `stonechat/build-log/img/M12/`. Night is the one to compare. M12's states: 12 the mockup (Reconnect Telegram, phone number), 13 code with Back, 14 username and password, 15 two-step password filled in, 16 token, 17 choice as radio rows, 18 captcha with its picture, 19 the pattern hint, 20 submitting, 21 Back with a kept phone number and the restart note, 22 to 31 the failure screens (wrong input, account refused, rate limited, ran out, unsupported, bridge internal, too many logins, generic with the rig's own words, answer lost, already finished), 32 to 34 the unsupported step kinds (cookies, passkey, a request the app would have to make itself; 7 is the generic one), 35 a dropdown choice with more than five options. States 0 to 11 are M4's, unchanged apart from 7 (now `StepNotSupported()`).
- Not verified: anything on a real phone; a bridge that sends `com.beeper.login_error_kind`; a working Back on a real bridge (the rig refuses step cancels); autofill from a password manager; a real captcha.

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
All in `features/networks/impl` (package `ca.gureet.stonechat.features.networks.impl`), the smoke flows and their README.
- `client/ProvisioningDtos.kt`: `ErrorDto.loginErrorKind` (read as any JSON value, `loginErrorKindText`), `UserInputDto.attachments`, `AttachmentDto`, `AttachmentInfoDto`, `InputFieldDto.autofillDomain`; redacting `toString` on `UserInputDto` and `InputFieldDto`.
- `client/LoginModels.kt`: `InputFieldType.CAPTCHA_CODE`, `InputField.autofillDomain`, `LoginStep.UserInput.attachments`, `LoginAttachment`; redacting `toString` on `UserInput`, `InputField`, `LoginAttachment`.
- `client/ProvisioningMappers.kt`: maps the above.
- `client/BridgeResult.kt`: `NotAllowed`, `NotFound`, `BadStep`, `ServerError` carry a `LoginErrorKind` (default `UNKNOWN`); `LoginErrorKind`; `LoginErrorCodes`.
- `client/ProvisioningClient.kt`: `BridgeLoginApi` gains `submitUserInput` and `cancelStep`; both now use the wait client.
- `login/LoginRunner.kt`: `LoginProgress.NeedsInput`, `LoginProgress.Failed.afterFirstStep`, new `LoginFailure`s (`TooManyLogins`, `LoginLost`, `AlreadyFinished`, `AnswerLost`, `Bridge.kind`), `toLoginFailure()` by code then kind, `cleanFormValues`, `isKeptForRetry`, and the runner's `submit`, `goBack`, the repeat loop and the kept answers.
- New `login/LoginForm.kt`: the form's UI model (`FormHeading`, `FormFieldKind`, `FormField`, `FormOption`, `FieldHints`, `FormAttachment`) and its pure functions (`toFormStep`, `fieldAdvice`, `isFormSendable`).
- New `login/LoginFormView.kt`: the form composable.
- `login/NetworkLoginState.kt`: `isReconnect`, `LoginScreenStep.Form`, `StepNotSupported(kind)`, `Failed.restartsFromFirstStep`, more `LoginFailureReason`s, `UnsupportedStepKind`, events `SubmitForm`, `GoBackOneStep`.
- `login/NetworkLoginPresenter.kt`, `login/NetworkLoginView.kt`, `login/NetworkLoginStateProvider.kt` (24 new preview states, appended), `res/values/stonechat_networks_strings.xml` (49 strings).
- Tests: new `LoginStepShapesTest`, `LoginFormTest`, `LoginRunnerFormTest`; additions to `LoginRunnerTest` (fake API), `NetworkLoginPresenterTest`, `LoginScreenStepTest`, `ProvisioningClientTest`, `BridgeRigTest`.
- Smoke: `flows/11_form_login.yaml`, `flows/12_form_login_error.yaml`, `run_on_emulator.sh`, `README.md`.

Element files edited: none. `UPSTREAM.md` has a ledger line saying so.

## Decisions
- **Order of the smoke flows: `12_form_login_error` runs before `11_form_login`.** The brief lists 11 then 12 and asks that no earlier flow see a second "Dummy" row; 11 is the one that adds the second Dummy account, so 12 runs first. Both run as `smoker`, after every other smoker flow, through "Connect another account" with a new username (`rig-form-login`), not as a new rig user: signing in a third user in the emulator would cost a whole sign-in and first-run pass.
- **The heading is Stonechat's own, chosen from the field types** ("Enter your phone number", "Enter the code", "Enter your password", "Paste your token", "Sign in" for several fields). The bridge's `instructions` are the sentence under it, as the brief says. The field's own `name` is its label. Nothing in the app names a network except through the network's name.
- **The pattern hint matches anywhere in the value** (`containsMatchIn`), as Go's `regexp.MatchString` does in mautrix-go. A pattern Java cannot compile is ignored.
- **The secure flag covers the whole form** (brief decision 7). The failure screen is not secure: it shows no typed value.
- **A refused Back ends the login like any other error.** The bridge's refusals of `cancel` (`M_BAD_STATE`) leave its process open, but the runner then ends it and shows the failure; showing the same form again with no change would look like a dead button.
- **Back is offered on form steps only.** A display-and-wait step can also have `can_cancel` (WhatsApp's pairing code after the phone number), but going back from it means cancelling a wait in flight; left for later (see open questions).
- **Unreachable counts like a timeout for a submit** and is repeated with the same `txn_id`: the request may have reached the bridge before the connection dropped. Pauses 1, 2 and 4 seconds, then "Could not reach the bridge. Your answer may not have arrived."
- **Kept for Try again**: username, phone number, email, select, URL, domain. Not kept: password, token, code, captcha, and any field of a type this version does not know. They are forgotten when another way to sign in is chosen and when the screen closes. A form that comes back from the bridge (same step, new `txn_id`) is prefilled the same way.
- **"Try again" says "Signing in again from the start."** above the button when the run had gone past its first step, and the first form of the new run says the same line, so the person knows why they see the phone number again.
- **Error wording**: the specific codes first (`TOO_MANY_LOGINS`, `LOGIN_LOST`, `LOGIN_ALREADY_FINISHED`, and `LOGIN_CANCELLED` / `LOGIN_TIMED_OUT` from `main` as "ran out"), then the kind, then M4's mapping. `M_FORBIDDEN` without a kind keeps M4's "not allowed"; `M_NOT_FOUND` without a kind or with `abandoned` is "ran out". The bridge's own text is shown as "The bridge said: …" under the wording for the bridge's errors only. `LOGIN_ALREADY_FINISHED` got its own heading ("This sign-in already finished", "Go back to Networks to see whether the account is connected."), not named in the brief's table.
- **Attachments**: png, jpeg and webp up to 1 MiB decoded, checked by the base64 length; the picture is decoded with its size read first and scaled down to 1,024 pixels on its longest side, so a small file describing a huge picture cannot take the memory. The whole bridge answer is capped at 1 MiB by M4's HTTP reader anyway.
- **The coral pill** is M9's `StonechatPillButton` (no new colours). The field is Element's `TextField` and `PasswordVisibilityToggle`; select rows are Element's `RadioButtonListItem`, the dropdown Element's `DropdownMenu`.
- **`autofill_domain` is decoded and kept but not used**: Compose has no semantics for a web domain. Username, password, phone number, email and SMS code get `ContentType` hints.

- **A bridge's picture fills the column** (up to 320 by 200 dp, keeping its shape). The first render drew it at its pixel size, which would make a real captcha tiny on a phone; changed after seeing preview 18.

## Problems and open questions for the Director
- dummybridge names the new account after the **password** it was given (`RemoteName: input["password"]`), so the Networks list on the rig shows the password as the account's name. Harmless with the made-up passwords in CI, but nobody should type a real password into the rig.
- Back from a display-and-wait step with `can_cancel` (WhatsApp's pairing code back to the phone number) is not built: the top bar's back arrow ends the whole login there. A small follow-up if the owner wants it.
- The rig bridge is pinned to mautrix-go from before the error kind, so CI never sees a real `com.beeper.login_error_kind`. The kinds are tested against recorded answers only.

## For the next hand test
The owner has none planned; this is for when there is a phone.
1. A real phone-number login on a bridge that has one (Telegram or Signal): the form says "Enter your phone number", the code form follows, then Connected.
2. A wrong code on purpose: "That did not work" (on a bridge with the error kind) or "Sign-in failed", the bridge's words under it, "Signing in again from the start." above Try again; Try again shows the phone number filled in and the code empty.
3. Back on a code step that offers it: the phone form returns with the number filled in.
4. Reconnect a signed-out login from Networks ("Needs attention"): the title says "Reconnect <network>", and a field the bridge fills in (`default_value`) is shown filled.
5. Screenshots of the form are blocked (secure window).

## Handoff
1. Typed-answer steps (`user_input`) are handled end to end: `LoginRunner` waits for `submit()` on a `NeedsInput` step, `LoginForm.kt` turns the step into the UI model, `LoginFormView.kt` draws it. Every new field type goes through `toFormFieldKind`.
2. A submit and a step cancel run on the long-wait HTTP client (180 s). A timed-out or dropped submit is repeated with the same `txn_id` (pauses 1, 2, 4 s); the bridge answers a repeat safely.
3. Error wording is chosen in `toLoginFailure()` (codes first, then `com.beeper.login_error_kind`, then M4's mapping) and turned into screen text in `NetworkLoginPresenter`/`NetworkLoginView`.
4. The rig's dummybridge predates the error kind and refuses step cancels, so Back and the kind-specific wording are covered by unit tests on recorded answers only.
5. Answers kept for Try again are in the runner only (`isKeptForRetry`); passwords, codes, tokens and captchas are never kept.
6. Back is on form steps only; Back from a display-and-wait step is open (see questions).
7. Smoke flows `12_form_login_error` then `11_form_login` run last for `smoker`; 11 leaves a second Dummy account named after its password.
8. Preview states 12 to 35 of `NetworkLoginStateProvider` are M12's; add new ones at the end.
9. No Element file was edited.
(in progress)
