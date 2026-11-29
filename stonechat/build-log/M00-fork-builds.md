# M00 Fork builds

Status: in progress
Date: 2026-11-29
Branch and pull request: `m/00-fork-builds` → `stonechat` (pull request not yet open)
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`, 2026-11-17)

## Result
In progress. Code changes are complete; waiting on the owner's GitHub settings and the first Actions build.

- The fork has the branch `stonechat`, created from upstream tag `v26.11.1` and pushed.
- `.github/workflows/stonechat-build.yml` builds the `fdroid` debug APK and uploads it.
- `stonechat/` holds `RULES.md`, `BUILD_LOG.md`, `UPSTREAM.md` and this log.
- `CLAUDE.md` loads `stonechat/RULES.md`.

## How it was verified
- `git ls-remote --tags upstream`: newest release tag is `v26.11.1`.
- `actionlint .github/workflows/stonechat-build.yml` (actionlint-py from PyPI): no findings.
- Local build: not attempted past the network check. `curl https://www.jitpack.io/...` → `CONNECT tunnel failed, response 403`. See `UPSTREAM.md`, "Why not locally".

Not verified: the Actions build; the APK on a phone.

## Changes
New files:
- `.github/workflows/stonechat-build.yml`
- `stonechat/RULES.md`
- `stonechat/BUILD_LOG.md`
- `stonechat/UPSTREAM.md`
- `stonechat/build-log/M00-fork-builds.md` (this file)

Element files edited (matches the ledger in `UPSTREAM.md`):
- `CLAUDE.md`: added `@stonechat/RULES.md`, with a `STONECHAT:` HTML comment above it.

## Decisions
- v26.11.1 is still the newest upstream release tag on 2026-11-29.
- Only the `v26.11.1` tag was fetched from upstream, at depth 1, not all tags with full history. All tag names were listed with `git ls-remote`. Fetching every tag in full would download years of history for no gain.
- The fork has no `main` branch, only `develop`. Nothing was created or changed there.
- Build route is GitHub Actions. The local attempt stopped at the network check: two dependencies the app needs come only from JitPack, which the agent proxy refuses.
- The workflow inlines the pinned actions from Element's `.github/actions/setup-build` instead of calling it. That action is an Element file and can change on any upstream merge. Element's workflows call it as `$/.github/actions/setup-build`, an unusual path form; the inlined steps avoid depending on it.
- The workflow builds only `:app:assembleFdroidDebug`, without Element's `-PallWarningsAsErrors=true`. Its job is to produce an APK the owner can install; warnings should not block that.
- The workflow also has `workflow_dispatch`, so the owner can rebuild by hand. The brief only asked for push and pull request.
- Two artifacts are uploaded: the universal APK (any phone) and the arm64-v8a APK (smaller). Kept for 30 days.
- No secrets are passed to the build (Element passes MapTiler, Sentry and PostHog keys). Map tiles in location sharing will not load in this build. That is expected for M0.
- Element's 23 workflows: the owner said "up to you", so all 23 are to be disabled, not only the 14 that lack a repository check. The 9 others would only log skipped runs.
- Copyright line for new files: "Copyright (c) 2026 Stonechat contributors". The owner asked what is normal; this was proposed and can be changed in `UPSTREAM.md`.
- The license header goes on new source and config files (the workflow). Markdown notes under `stonechat/` do not carry it. `RULES.md` must stay identical to the Director's text.
- The `STONECHAT:` marker in `CLAUDE.md` is an HTML comment, which Claude does not see when the file is loaded.
- The owner said to squash-merge the pull request myself once its Actions build is green, instead of waiting for the phone test. This overrides RULES.md section 5 for M0.

## Problems and open questions for the Director
- The builder's session cannot change repository settings or reach the GitHub Actions API. The proxy refuses both. The owner changes the default branch and enables/disables workflows by hand. The commit check-runs API does work, so a builder can still see whether a build passed.

## Handoff
1. Build in GitHub Actions, not locally: push to your `m/NN-slug` branch and open the pull request into `stonechat`. The "Stonechat build" workflow builds `:app:assembleFdroidDebug` and attaches the APKs. Details in `stonechat/UPSTREAM.md`.
2. You can see build results but not change settings. Reading `commits/<sha>/check-runs`, `actions/workflows` and `actions/runs` with `gh api` works. `actions/permissions` and every repository-settings write are refused by the proxy.
3. Element's workflows are all disabled in the fork settings. After an upstream merge, new Element workflow files arrive enabled: ask the owner to disable them.
4. Clone with `GIT_LFS_SKIP_SMUDGE=1` and no submodules. Push with `GIT_LFS_SKIP_PUSH=1 git -c push.negotiate=true push`.
5. LFS also holds `libraries/mediaupload/impl/src/test/assets/*`. Unit tests in that module need those files, which a no-LFS clone does not have.
6. The fork has only `develop` from upstream, no `main`. Leave `develop` alone.
7. Git identity for commits: `gureet <noreply@git.gureet.ca>`.
8. Copyright line for new files is in `UPSTREAM.md` ("Stonechat contributors"; the owner may still change it).
9. The ledger has one entry: `CLAUDE.md`.
