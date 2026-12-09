# M11 Message actions

Status: done
Date: 2026-12-09
Branch and pull request: `m/11-message-actions`
Upstream base: Element X v26.11.1 (`stonechat` at `bd9c1e06`, M10)

## Result
Long-pressing a message still opens Element's action sheet, but the chat behind it is now softened: the timeline is blurred (8 dp, eased in and out) on Android 12 and later, and a graphite tint covers it on every version (45% over the blur, 72% on Android 11 and older, which cannot blur). In a chat that sits on a network the sheet says "Sent on WhatsApp" under the sender's name; a chat outside every network shows no such line. The actions and their order are Element's, unchanged. The mockup's lifted message and floating reaction bar are not built (see Decisions).

## How it was verified
CI on the code commit `91ac427a` (pull request #16):
- `fdroid` debug build: green.
- Unit tests: `ActionLookTest` (the tint is stronger without the blur, never invisible, never opaque, and the colour carries the alpha), run with the messages step of the workflow (`ca.gureet.stonechat.*` and `*MessagesPresenterTest*`): green.
- Previews rendered and published: green. Images under `stonechat/build-log/img/M11/` (Night is the one to compare; Day is not designed): `stonechat_StonechatActionBackdrop_{Night,Day}_0..1` (the faux chat behind the sheet: 0 with blur and tint, 1 with the tint alone, as on Android 11), `stonechat_StonechatActionSheet_{Night,Day}_0..1` (Element's sheet with the "Sent on WhatsApp" line, and without it for a chat outside every network). The blur does render in the Paparazzi images. The sheet previews show the sheet filling the frame, because Paparazzi draws the bottom sheet's window full size; the chat behind it is not visible in them, so the Backdrop images are the evidence for the look behind.
- Emulator smoke test: no flow opens the sheet. Two runs on the log commit failed in `02_firstrun` (first for the invitee user, then for the first user), both after Element's known start-up freeze ("isn't responding"): the retry of the flow found the picker with the rig's Dummy network already connected, so it showed "Done" and not "Skip for now", and the flow's tap on `stonechat-picker-skip` found nothing. Same pattern as M10's log. Fixed in the flow (a CI harness file, not app code): it now taps either button, each optional. See the pull request's last run for the result.

Not verified: a phone; how the blur performs on a long timeline on slow hardware; the sheet and the blur together in the real screen (the previews draw them apart); the mockup `ChatActions.dc.html` itself, which could not be opened.

## Changes
New: package `ca.gureet.stonechat.features.messages.actionlook` in `features/messages/impl` (`ActionLook.kt`: `actionScrimColor()`, `Modifier.actionBackdrop(active)`, `actionSentOnLine()`; `ActionLookPreviews.kt`), one string in `stonechat_chat_strings.xml`, `ActionLookTest`.
Element files edited (ledger in `UPSTREAM.md`): `actionlist/ActionListView.kt` (scrim colour, optional `networkName`, the "Sent on" line), `MessagesView.kt` (the blur on `TimelineView`, the network name passed on). About 25 production lines.

## Decisions
- `stonechat/smoke/flows/02_firstrun.yaml` taps "Skip for now" or "Done" on the picker, whichever is there (see How it was verified). Outside the brief, but it is what kept the smoke job from passing for two milestones running.
- No Director brief existed; the builder wrote `knowledge/claude/briefs/M11-message-actions.md` in the project files.
- **Element's sheet stays; the custom floating overlay is not built.** The overlay would replace the sheet, its summary, the emoji row and the long-press plumbing, all files Element changes often; the sheet route is a few Element lines. `app-screens.md` names it as the cheaper route. The coordinator's note asked for a build with no questions, so this is decided here; the open question is whether the owner wants the overlay later.
- The whole timeline is blurred, including the pressed message (no lifted copy). Top bar and composer stay sharp.
- The network line is a separate small line under the sender and time ("Sent on WhatsApp"), not folded into the time text, so a long date cannot squeeze the sender's name.
- Per-network action filtering is not done (after version 1).

## Problems and open questions for the Director
- Is the sheet look enough, or should a later milestone build the lifted message with a floating reaction bar?
- Blur strength (8 dp) and tint (45% and 72%) are the builder's guess; tune on a device.
- The pinned messages list also opens `ActionListView`; it gets the new tint but no network line and no blur (it has no chat behind it that M11 touched).

## For the next hand test
1. Long-press a message in a chat from a bridge: the chat softens behind the sheet and the sheet says "Sent on WhatsApp" under the sender.
2. Long-press in a plain Matrix chat: same softening, no "Sent on" line.
3. On an Android 11 or older phone, if there is one: no blur, but the chat is clearly dimmed.
4. Close the sheet: the chat sharpens again.

## Handoff
1. `actionlook/ActionLook.kt` holds the whole look: `actionScrimAlpha` (the two tints), `actionBackdrop` (the blur), `actionSentOnLine`.
2. `MessagesView` applies `actionBackdrop` to `TimelineView` while `actionListState.target` is `Success`, and passes `chatNetwork?.networkName` to `ActionListView`.
3. `ActionListView(networkName)` is optional, so `PinnedMessagesListView` is unchanged.
4. Adding the lifted message and reaction bar means replacing `ActionListView`; start from `MessageSummary` and `EmojiReactionsRow` in that file.
