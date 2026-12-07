# M00 Fork builds

Status: done. The phone test has moved to the first hand-test checkpoint (after M4). Still with the owner: switching the default branch to `stonechat`, and disabling `sonar.yml` once `stonechat` is the default branch.
Date: 2026-11-29
Branch and pull request: `m/00-fork-builds` → `stonechat`, [pull request #1](https://github.com/gureetk/stonechat-android/pull/1), squash-merged by the builder when CI was green, as the owner asked
Upstream base: `v26.11.1` (commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9`, 2026-11-17)

## Result
- The fork has the branch `stonechat`, created from Element X `v26.11.1`, with no app changes.
- GitHub Actions builds the `fdroid` debug APK from it ("Stonechat build", about 9½ minutes). The owner downloads the APK from the run's artifacts.
- Element's workflows are disabled in the fork's Actions settings and do not run.
- `stonechat/` holds `RULES.md`, `BUILD_LOG.md`, `UPSTREAM.md` and this log. `CLAUDE.md` loads `RULES.md` for every chat.
- **Build route for later chats: GitHub Actions.**

## How it was verified
- `git ls-remote --tags upstream`: newest release tag is `v26.11.1`.
- `actionlint .github/workflows/stonechat-build.yml` (actionlint-py from PyPI): no findings.
- Local build: stopped at the network check. `curl https://www.jitpack.io/...` → `CONNECT tunnel failed, response 403`. See `UPSTREAM.md`, "Why not locally".
- GitHub Actions run 46232794656 on pull request #1 (head `d678df7a`): success. `./gradlew :app:assembleFdroidDebug --stacktrace --no-configuration-cache` took 7 min 53 s; the job took 9 min 24 s. Artifacts: `stonechat-fdroid-debug-universal` (216 MB), `stonechat-fdroid-debug-arm64-v8a` (113 MB).
- `gh api .../actions/workflows`: 15 Element workflows `disabled_manually` by the owner and 7 `disabled_fork` (scheduled, switched off by GitHub in forks). The only Element run on pull request #1 was Sonar, whose job skipped itself.
- No unit tests were run. M0 changes no Kotlin module.

Not verified: the APK on a phone (install, sign in, send a message). Default branch is still `develop` at the time of writing. `sonar.yml` is not yet disabled (it appears in the list only once `stonechat` is the default branch). The build on push to `stonechat` after the merge.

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
- Two artifacts are uploaded: the universal APK (any phone) and the arm64-v8a APK (half the size). Kept for 30 days.
- No secrets are passed to the build (Element passes MapTiler, Sentry and PostHog keys). Map tiles in location sharing will not load in this build. That is expected for M0.
- Element's 23 workflows: the owner said "up to you", so all 23 are disabled, not only the 14 that lack a repository check. The 9 others would only log skipped runs.
- Copyright line for new files: "Copyright (c) 2026 Stonechat contributors". The owner asked what is normal; this was proposed and can be changed in `UPSTREAM.md`.
- The license header goes on new source and config files (the workflow). Markdown notes under `stonechat/` do not carry it. `RULES.md` must stay identical to the Director's text.
- The `STONECHAT:` marker in `CLAUDE.md` is an HTML comment, which Claude does not see when the file is loaded.
- The owner said to squash-merge the pull request myself once its Actions build was green, instead of waiting for the phone test. This overrides RULES.md section 5 for M0. That is why the status is "partial" at merge time.
- The pull request was opened before the default branch was switched. Element's workflows were already disabled, so nothing of Element's ran on it.

## Problems and open questions for the Director
- The builder's session cannot change repository settings or reach parts of the GitHub Actions API. The proxy refuses both. The owner changes the default branch and enables/disables workflows by hand.
- `gh pr create` fails: GraphQL is blocked. Open pull requests with `gh api repos/gureetk/stonechat-android/pulls -f title=... -f head=... -f base=stonechat -F body=@file`.
- RULES.md section 5 says the owner merges. In M0 the owner told the builder to merge when CI is green. Decide whether RULES.md should say so for later milestones.
- Element's own workflows reference `$/.github/actions/setup-build`. It is not clear whether that is a new GitHub syntax or an upstream mistake. It does not affect Stonechat's workflow.

## Handoff
1. Build in GitHub Actions, not locally: push to your `m/NN-slug` branch and open the pull request into `stonechat`. The "Stonechat build" workflow builds `:app:assembleFdroidDebug` in about 10 minutes and attaches the APKs. Details in `stonechat/UPSTREAM.md`.
2. You can see build results but not change settings. Reading `commits/<sha>/check-runs`, `actions/workflows`, `actions/runs`, run jobs and artifacts with `gh api` works. `actions/permissions` and every repository-settings write are refused by the proxy.
3. Open pull requests with `gh api .../pulls`, not `gh pr create` (GraphQL is blocked).
4. Element's workflows are all disabled in the fork settings. After an upstream merge, new Element workflow files arrive enabled: ask the owner to disable them.
5. Clone with `GIT_LFS_SKIP_SMUDGE=1` and no submodules. Push with `GIT_LFS_SKIP_PUSH=1 git -c push.negotiate=true push`.
6. LFS also holds `libraries/mediaupload/impl/src/test/assets/*`. Unit tests in that module need those files, which a no-LFS clone does not have.
7. The fork has only `develop` from upstream, no `main`. Leave `develop` alone.
8. Git identity for commits: `gureet <noreply@git.gureet.ca>`.
9. Copyright line for new files is in `UPSTREAM.md` ("Stonechat contributors"; the owner may still change it).
10. The ledger has one entry: `CLAUDE.md`. If the owner has not yet reported the M0 phone test, ask before building on M0.
