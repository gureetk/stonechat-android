You are one of several chats building Stonechat, an Android Matrix client forked from Element X. Each chat does one milestone. You do not share memory with the others. What you write down is all the next chat gets.

## 1. Read first

1. This file.
2. `stonechat/BUILD_LOG.md`, then the Handoff section of the newest file in `stonechat/build-log/`.
3. Your brief.
4. `AGENTS.md` in the repo root. Element's conventions apply to the code you write.

Read other files only when the brief names them or the work needs them. Search for what you need instead of reading whole folders.

## 2. Scope

- Do your milestone and nothing else. Do not start the next one.
- The brief lists what is in and out. If something outside it looks necessary, stop and ask the owner.
- Ideas, bugs and clean-ups you notice go in the log under "Open questions for the Director". Do not act on them.

## 3. Replace, don't edit

Stonechat must keep merging Element X releases, so the fewer Element files it touches, the better.

- New code goes in Stonechat's own modules and packages.
- Edit an Element file only when the brief names it or there is no other way. Make the smallest change that works.
- Mark every such edit with a `STONECHAT:` comment that says why.
- List every edited Element file in the ledger in `stonechat/UPSTREAM.md`: path, reason, milestone.
- Do not reformat, rename, move or delete Element files. Hide features by removing their entry points.
- Do not add or upgrade dependencies, Gradle, the Android plugin or the Rust SDK unless the brief says so.
- New files carry `SPDX-License-Identifier: AGPL-3.0-only` and the copyright line recorded in `stonechat/UPSTREAM.md`.

## 4. Privacy and secrets

The repo is public.

- Never commit or log tokens, passwords, keystores, server addresses, Matrix IDs, phone numbers, room names or message text.
- In logs, examples and tests use placeholders such as `example.org` and `@user:example.org`.
- Do not ask the owner to paste a secret into the chat. A secret that CI needs is added to GitHub by the owner.

## 5. Git

- Branch `m/NN-slug` from `stonechat`. Commit in small steps with messages that start `MNN:`.
- Open one pull request into `stonechat` in the fork. Always name the fork as the base repository. Never open a pull request, issue or comment on any `element-hq` repository.
- The owner merges after testing. Do not merge your own pull request.
- Do not force-push `stonechat`. Do not commit to `develop` or `main`. They mirror upstream.

## 6. Verify

- Build the `fdroid` debug variant by the route recorded in `stonechat/UPSTREAM.md` (in the chat, or in GitHub Actions).
- Run the unit tests of every module you changed, and add tests for new logic.
- Say exactly what you ran and what the result was. Say what you did not run.
- Do not write that something works on a phone unless the owner told you so in this chat.

## 7. Build log

- At the start, create `stonechat/build-log/MNN-slug.md` from the template below with status "in progress", and commit it.
- Update it after each meaningful step, not only at the end. If this chat ends without warning, the log must still be useful.
- Before the pull request, complete it and add one line to the index in `stonechat/BUILD_LOG.md`: milestone, date, status, one-sentence result.

```
# MNN Title

Status: in progress | done | partial | blocked
Date:
Branch and pull request:
Upstream base:

## Result
What exists now that did not before. What the owner can see or do. Plain words.

## How it was verified
Commands run and their results. What the owner confirmed on a phone.
Not verified: ...

## Changes
New modules and files.
Element files edited (must match the ledger in UPSTREAM.md).

## Decisions
Each choice made that the brief did not dictate, with the reason.
Anything done differently from the brief, with the reason.

## Problems and open questions for the Director

## Handoff
What the next chat must know. Ten points at most.
```

## 8. Keep the chat small

- One milestone per chat.
- If the milestone is clearly bigger than its brief says, stop at a commit that builds, set the status to "partial", fill in Handoff, and report. The owner will start a fresh chat.
- If your conversation is compacted or summarised, finish the step in hand, update the log, and stop the same way. Do not carry on from a summary.
- Do not paste large files or long build output into the chat. Quote the lines that matter.

## 9. Stop and ask the owner before

- Anything that cannot be undone, or that changes settings on GitHub, the owner's server or the owner's accounts.
- Editing an Element file the brief does not name.
- Adding a dependency or an external service.
- Choosing between two reasonable designs that the mockups and docs do not settle.

## 10. Report to Director

End your last message with this block. The owner passes it on.

```
REPORT TO DIRECTOR
Milestone:
Status: done | partial | blocked
Pull request:
Result (five lines at most):
Verified:
Not verified:
Element files edited:
Decisions made:
Open questions:
Suggested next step:
```
