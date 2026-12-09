# M10 Chat restyle

Status: done
Date: 2026-12-08
Branch and pull request: `m/10-chat-restyle`, pull request #15
Upstream base: Element X v26.11.1 (`stonechat` at `c1f7106c`, M9)

## Result
The chat screen carries the network. In a chat that sits on a network, a group shows "WhatsApp · 4 people" under the chat name and a direct chat shows "WhatsApp" alone; the empty composer says "Message on WhatsApp". A chat outside every network looks as Element draws it. Bubble corners are 16 dp instead of 12 dp. The bubble colours (a coral tint for mine, raised graphite for theirs) were already set in M6.

The network comes from `RoomOrigins.badges`, the map the inbox uses, so the chat title and the inbox badge agree (manual tag, bridge space, or bridge info).

## How it was verified
CI on the code commit `fce35338` (workflow run 48186871797 and the rig run 48186871909):
- `fdroid` debug build: green.
- Unit tests of the chat screen: green. `ChatNetworkLabelTest` (six cases: no badge, a group, a direct chat, a one-member group, a blank name, a trimmed name with a huge count) and Element's `MessagesPresenterTest` with two new tests (the label follows the badge map; none outside every network). The step runs `ca.gureet.stonechat.*` and `*MessagesPresenterTest*` only, not the whole messages module.
- Networks and inbox unit tests, the Settings and theme tests, the splash check: green (unchanged).
- Previews rendered and published: green. Images under `stonechat/build-log/img/M10/` (Night is the one to compare; Day is not designed): `stonechat_StonechatChatTopBar_{Night,Day}_0..2` (a group on WhatsApp, a direct chat on WhatsApp, a chat outside every network), `stonechat_StonechatChatComposer_{Night,Day}_0..2` (the same three, the composer's empty hint), `stonechat_StonechatChatBubbles_{Night,Day}_0` (first, middle, last and lone bubble each way).
- Emulator smoke test, first run on `fce35338`: failed in flow `02_firstrun` for one user. The first attempt hit Element's known start-up freeze ("Stonechat dbg isn't responding", the emulator's low-memory killer was active). The automatic retry then reached "Choose your networks" with the rig's Dummy tile already connected, so the screen had "Done" instead of "Skip for now" and the flow's tap on `stonechat-picker-skip` found nothing. M10 touches neither screen. The pull request's last run, after this log commit, is the merge gate; its result is in the pull request's checks (a docs-only commit sits on top of `fce35338`).
- Networks rig: green.

Compared by eye (Night): the subtitle sits under the name in secondary text, the hint reads "Message on WhatsApp", and the incoming bubbles are graphite and the outgoing ones a dark coral tint, as the mockup text in `app-screens.md` describes. The mockup `Chat.dc.html` itself was not readable from this workspace.

Not verified: a phone; the real MessagesView (the previews draw the top bar, composer and bubbles separately, not the whole screen); a real WhatsApp group's member count; the smoke flows do not assert the new title or hint.

## Changes
New: package `ca.gureet.stonechat.features.messages.chatlook` in `features/messages/impl` (`ChatNetworkLabel`, `chatNetworkLabel(...)`, `subtitle()`, `composerHint()`, previews), `stonechat_chat_strings.xml`, `ChatNetworkLabelTest`; a CI step for the messages unit tests; `features/networks/uitests` depends on `features:messages:impl` so the previews render there.
Element files edited (ledger in `UPSTREAM.md`): `MessagesPresenter.kt`, `MessagesState.kt`, `MessagesView.kt`, `MessagesViewTopBar.kt`, `MessageComposerView.kt`, `TextComposer.kt`, `MessageEventBubble.kt`, `features/messages/impl/build.gradle.kts`, `MessagesPresenterTest.kt`.

## Decisions
- The brief was written by this builder (none existed): `knowledge/claude/briefs/M10-chat-restyle.md` in the project files. Its decisions: the network comes from `RoomOrigins`; people count only for groups with more than one member; the hint changes only in the normal composer mode (threads, edits and captions keep Element's text); no new colours or dependencies.
- The previews are in Stonechat's own package inside the messages module, not in Element's preview files, because the top bar and bubble helpers are `internal` to that module and this keeps Element's files untouched.
- The thread top bar (`ThreadTopBar`) is not changed.
- Size: about 190 production lines (previews about 120 of them) in 8 files, under the 500-line guard.

## Problems and open questions for the Director
- The bubble radius (16 dp) is the builder's guess, because `Chat.dc.html` could not be opened. One constant (`BUBBLE_RADIUS`); compare with the mockup and change.
- Sender names in group chats are neutral since M6 and stay so. The mockup may colour them; say if so.
- The subtitle is not shown in the thread top bar or in the room details screen; the inbox badge and the title are the only places that name the network.
- The smoke flows do not check the chat title. A flow that opens a rig chat and asserts "Dummy" under the name is a small addition if wanted.

## For the next hand test
1. Open a group chat that comes from a bridge: under its name it says the network and how many people ("WhatsApp · 4 people").
2. Open a direct chat from the same network: the subtitle is the network alone, and the empty composer hint is "Message on WhatsApp".
3. Open a plain Matrix chat: no subtitle, the hint is "Message".
4. Look at the bubbles: rounded 16 dp corners, mine a dark coral tint, theirs graphite.

## Handoff
1. `chatNetworkLabel(badge, isDm, joinedMembersCount)` is the one rule; `MessagesState.chatNetwork` carries it; `MessagesView` turns it into the subtitle and the hint.
2. `MessagesViewTopBar(subtitle)`, `MessageComposerView(normalModeHint)` and `TextComposer(normalModePlaceholder)` are the three hooks.
3. Bubble radius is `BUBBLE_RADIUS` in `MessageEventBubble.kt`.
4. Strings are in `features/messages/impl/src/main/res/values/stonechat_chat_strings.xml`.
5. M11 (message actions) edits `actionlist/`, none of the files above except possibly `MessagesView`.
6. The previews of the chat screen are in `chatlook/ChatLookPreviews.kt`; rendered by the `uitests` module.
