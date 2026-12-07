You are one of several chats building Stonechat, an Android Matrix client forked from Element X. Each chat does one milestone. You do not share memory with the others. What you write down is all the next chat gets.

The owner is rarely available and tests by hand only at a few checkpoints. Your work has to prove itself through CI and through what you record.

## 1. Read first

1. This file.
2. `stonechat/BUILD_LOG.md` and `stonechat/UPSTREAM.md`, then the Handoff section of the newest file in `stonechat/build-log/`.
3. Your brief, named in your kickoff prompt. If the newest log for your milestone is "partial", you are continuing it.
4. `AGENTS.md` in the repo root. Element's conventions apply to the code you write.

Read other files only when the brief names them or the work needs them. Search for what you need instead of reading whole folders.

## 2. Scope

- Do your milestone and nothing else. Do not start the next one.
- The brief lists what is in and out.
- Ideas, bugs and clean-ups you notice go in the log under "Open questions for the Director". Do not act on them.

## 3. Replace, don't edit

Stonechat must keep merging Element X releases, so the fewer Element files it touches, the better.

- New code goes in Stonechat's own modules, under the package prefix `ca.gureet.stonechat`.
- Edit an Element file only when the brief names it or there is no other way. Make the smallest change that works.
- Mark every such edit with a `STONECHAT:` comment that says why.
- List every edited Element file in the ledger in `stonechat/UPSTREAM.md`: path, reason, milestone.
- Do not reformat, rename, move or delete Element files. Hide features by removing their entry points.
- Do not add or upgrade dependencies, dependency repositories, Gradle, the Android plugin or the Rust SDK unless the brief says so.
- New source and config files start with this header, in the comment syntax of the file type. Markdown notes under `stonechat/` do not carry it.

```
Copyright (c) 2026 gureet

SPDX-License-Identifier: AGPL-3.0-only
Please see LICENSE files in the repository root for full details.
```

## 4. Privacy and secrets

The repo is public.

- Never commit or log tokens, passwords, keystores, real server addresses, real Matrix IDs, phone numbers, room names or message text.
- In logs, examples and tests use placeholders such as `example.org` and `@user:example.org`.
- Do not ask the owner to paste a secret into the chat. A secret that CI needs is added to GitHub by the owner.

## 5. Git and GitHub

- Clone without submodules and with Git LFS downloads skipped. The exact clone and push commands are in `stonechat/UPSTREAM.md`.
- Commit as `gureet <noreply@git.gureet.ca>`, set for this repo only.
- Branch `m/NN-slug` from `stonechat`. Commit in small steps with messages that start `MNN:`.
- Open one pull request into `stonechat` in `gureetk/stonechat-android`, through the REST API. `gh pr create` does not work in a builder session. Never open a pull request, issue or comment on any `element-hq` repository.
- When CI is green and your log is complete, squash-merge your own pull request with the title `MNN: <title>`. If the brief says "hand test first", leave it open for the owner.
- You cannot change repository settings. When one needs changing, tell the owner exactly what to click.
- Do not force-push `stonechat`. Do not commit to `develop`. It mirrors upstream.

## 6. Build and verify

You cannot compile in your workspace. Every build and test runs in GitHub Actions and takes about 10 minutes. So:

- Read the code you are about to call before you write against it. Check names, signatures and imports in the source, not from memory.
- Push a complete, reasoned step, then read the whole CI result. Fix every error it reports before you push again. Do not push guesses one at a time.
- The workflow `.github/workflows/stonechat-build.yml` is Stonechat's own. Extend it when your milestone needs a new check, such as the unit tests of a module you added.

What to verify:

- The `fdroid` debug build is green.
- The unit tests of every module you changed pass in CI. Add tests for new logic.
- For every screen you add or change, add Compose previews for its main states and have CI render them. Element's screenshot tests use Paparazzi and render every preview. Commit the rendered images under `stonechat/build-log/img/MNN/` and list them in the log. Do not put them in a folder named `snapshots` or `screenshots`, because those go to Git LFS. The Director compares these images with the mockups.
- Where the test rig exists (`stonechat/testrig/`), test bridge and server behaviour against it in CI.

In the log, say exactly what ran and what the result was, and what did not run. Do not write that something works on a phone unless the owner told you so in this chat.

## 7. Build log

- At the start, create `stonechat/build-log/MNN-slug.md` from the template below with status "in progress", and commit it.
- Update it after each meaningful step, not only at the end. If this chat ends without warning, the log must still be useful.
- Before merging, complete it and add one line to the index in `stonechat/BUILD_LOG.md`: milestone, date, status, one-sentence result.

```
# MNN Title

Status: in progress | done | partial | blocked
Date:
Branch and pull request:
Upstream base:

## Result
What exists now that did not before. What a user could see or do. Plain words.

## How it was verified
CI runs, with their results. Screenshots rendered.
Not verified: ...

## Changes
New modules and files.
Element files edited (must match the ledger in UPSTREAM.md).

## Decisions
Each choice made that the brief did not dictate, with the reason.
Anything done differently from the brief, with the reason.

## Problems and open questions for the Director

## For the next hand test
What the owner should try on a phone, in order, and what they should see.

## Handoff
What the next chat must know. Ten points at most.
```

## 8. Keep the chat small

- One milestone per chat.
- If the milestone is clearly bigger than its brief says, stop at a commit that builds, set the status to "partial", fill in Handoff, and report. The next chat continues it.
- If your conversation is compacted or summarised, finish the step in hand, update the log, and stop the same way. Do not carry on from a summary.
- Do not paste large files or long build output into the chat. Quote the lines that matter.

## 9. Deciding and asking

- For a choice that can be undone, decide, record the reason under Decisions, and carry on.
- Stop and ask the owner before anything that cannot be undone, anything that touches the owner's server or accounts, adding a dependency or an external service, and editing an Element file the brief does not name when more than a line or two is needed.
- If the owner does not answer, stop with status "blocked" and say what is waiting.

## 10. Report to Director

End your last message with this block. The owner passes it on, or the Director reads the same facts from your log.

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
