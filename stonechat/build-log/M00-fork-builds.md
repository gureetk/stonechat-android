# M00 Fork builds

Status: in progress
Date: 2026-11-29
Branch and pull request: `m/00-fork-builds` → `stonechat` (pull request not yet open)
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`, 2026-11-17)

## Result
In progress.

- The fork has the branch `stonechat`, created from upstream tag `v26.11.1` and pushed.
- Default branch change and Actions settings are waiting on the owner (see Problems).

## How it was verified
Nothing built yet.

Not verified: everything below.

## Changes
New files so far:
- `stonechat/build-log/M00-fork-builds.md` (this file)

Element files edited: none yet.

## Decisions
- v26.11.1 is still the newest upstream release tag on 2026-11-29 (`git ls-remote --tags upstream`).
- Only the `v26.11.1` tag was fetched from upstream, at depth 1, not all tags with full history. All tag names were listed with `git ls-remote`. Fetching every tag in full would download years of history for no gain.
- The fork has no `main` branch, only `develop`. Nothing was created or changed there.
- Element's 23 workflows: the owner said "up to you", so the recommendation is to disable all 23, not just the 14 that lack a repository check. The 9 others would only log skipped runs.
- Copyright line for new files: "Copyright (c) 2026 Stonechat contributors". The owner asked what is normal; this was proposed and can be changed in `stonechat/UPSTREAM.md`.
- The owner said to squash-merge the pull request myself once its Actions build is green, instead of waiting for the phone test. This overrides RULES.md section 5 for M0.

## Problems and open questions for the Director
- The builder's session cannot change repository settings or reach the GitHub Actions API. The proxy refuses both. The owner changes the default branch and enables/disables workflows by hand.

## Handoff
To be written.
