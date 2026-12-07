# Stonechat and upstream

Stonechat is a fork of [Element X Android](https://github.com/element-hq/element-x-android). This file records what Stonechat is based on, how it is built, and every Element file it edits.

## Base

| | |
|---|---|
| Upstream repository | `element-hq/element-x-android` (git remote `upstream`) |
| Fork | `gureetk/stonechat-android` (git remote `origin`) |
| Stonechat branch | `stonechat`, created from tag `v26.11.1` |
| Base tag | `v26.11.1`, commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9` (2026-11-17) |
| Upstream branches in the fork | `develop` mirrors upstream. The fork has no `main`. Do not commit to either. |

## Build route

**Use GitHub Actions.** A local build in a Claude workspace does not work (see below).

- Workflow: `.github/workflows/stonechat-build.yml` ("Stonechat build").
- It runs on every push to `stonechat`, on every pull request into `stonechat`, and by hand from the Actions tab (Run workflow).
- Command it runs: `./gradlew :app:assembleFdroidDebug --stacktrace --no-configuration-cache`
- JDK 21 (Temurin). The runner's preinstalled Android SDK is used. Gradle fetches missing SDK parts itself.
- Build time: about 8 minutes for the Gradle step and 9½ minutes for the whole job, on the first run with an empty Gradle cache (2026-11-29, run 46232794656 on pull request #1). The Gradle cache is written only by runs on the default branch.
- Output, as two artifacts on the run's summary page:
  - `stonechat-fdroid-debug-universal` (about 216 MB): installs on any phone.
  - `stonechat-fdroid-debug-arm64-v8a` (about 113 MB): for 64-bit ARM phones (almost all current phones).
  - Artifacts are kept for 30 days. GitHub serves them as a zip containing the `.apk`.
- The debug app id ends in `.debug`, so it installs alongside a store copy of Element X.
- Checking a build from a builder chat: the Claude agent proxy blocks the Actions API, but the commit checks API works:
  `gh api repos/gureetk/stonechat-android/commits/<sha>/check-runs --jq '.check_runs[] | "\(.name) \(.status) \(.conclusion)"'`

### Why not locally

Tried in the M0 workspace on 2026-11-29 (2 CPUs, 7 GB RAM, Java 21 installed, Android SDK not installed).

- `settings.gradle.kts` takes three modules from JitPack only: `com.github.matrix-org:matrix-analytics-events` and `com.github.philburk:jsyn` (both needed by the app) and `com.github.jmartinesp:konsist` (tests).
- The agent proxy refuses JitPack: `curl https://www.jitpack.io/...` → `CONNECT tunnel failed, response 403`.
- Google Maven, the Gradle plugin portal, `services.gradle.org` and `repo1.maven.org` were reachable.
- Working around JitPack would mean changing dependency repositories, which is not allowed.

If a later workspace can reach JitPack, a local build would need the Android SDK (platform 37) installed and `ANDROID_HOME` set, then the same Gradle command. Expect it to be slow on 2 CPUs: Gradle is configured for 8 GB of heap.

## Clone and push

Commands a builder uses (the rules point here). No submodules (the enterprise one is private) and no Git LFS downloads:

```
GIT_LFS_SKIP_SMUDGE=1 git clone --branch stonechat --no-single-branch https://github.com/gureetk/stonechat-android
cd stonechat-android
git config user.name gureet && git config user.email noreply@git.gureet.ca
git checkout -b m/NN-slug
# ... commit with messages that start "MNN:" ...
GIT_LFS_SKIP_PUSH=1 git -c push.negotiate=true push -u origin m/NN-slug
```

In a Claude workspace the repository is attached with the `add_repo` tool first, and the clone is shallow (`--depth 1`). `push.negotiate=true` keeps a push from a shallow clone small. Open the pull request with `gh api repos/gureetk/stonechat-android/pulls -X POST --input body.json` (`gh pr create` is blocked).

## Test rig

`stonechat/testrig/` holds a throwaway homeserver and test bridge for later milestones, run by the workflow `.github/workflows/stonechat-testrig.yml` ("Stonechat test rig"). It does not touch the app build. See `stonechat/testrig/README.md`.

## Element's workflows

Element's 23 workflow files are not edited. They are disabled in the fork's Actions settings, by the owner, because a builder chat cannot change GitHub settings.

All 23 are disabled. 14 of them have no check on the repository name and would otherwise run in the fork; the other 9 would skip themselves but still log runs.

```
build  build_enterprise  fork-pr-notice  generate_github_pages  gradle-wrapper-update
maestro-local  nightly  nightlyReports  post-release  pr-checks  pull_request  quality
recordScreenshots  release  sonar  stale-issues  sync-enterprise-submodule  sync-localazy
sync-sas-strings  tests  triage-incoming  triage-labelled  validate-lfs
```

Disable by hand: Actions tab → the workflow → "…" → Disable workflow. Or, from a machine with `gh` signed in:

```
for w in build build_enterprise fork-pr-notice generate_github_pages gradle-wrapper-update maestro-local nightly nightlyReports post-release pr-checks pull_request quality recordScreenshots release sonar stale-issues sync-enterprise-submodule sync-localazy sync-sas-strings tests triage-incoming triage-labelled validate-lfs; do gh workflow disable "$w.yml" -R gureetk/stonechat-android; done
```

How GitHub shows them (checked through `gh api repos/gureetk/stonechat-android/actions/workflows`, which a builder chat can read):

- GitHub lists the workflows of the **default branch**. While `develop` was the default it listed 22, because `sonar.yml` was removed on `develop` after v26.11.1. It appears once `stonechat` is the default and must then be disabled too.
- Scheduled workflows show as `disabled_fork`: GitHub switches them off in forks by itself. The rest show as `disabled_manually` once the owner has disabled them.

**After every upstream merge**, compare `.github/workflows/` with the list above. A workflow file that Element added since the last merge is enabled by default in the fork. Ask the owner to disable it and add it to the list.

## How builders merge

Builders squash-merge their own pull request once CI is green, with the title `MNN: <title>`, and open pull requests through the REST API (`gh pr create` does not work).

## New files

Every new source or config file starts with:

```
Copyright (c) 2026 gureet

SPDX-License-Identifier: AGPL-3.0-only
Please see LICENSE files in the repository root for full details.
```

Use the comment syntax of the file type (`/* */` in Kotlin, `#` in YAML and Gradle properties). Use the current year for files created in later years. Markdown notes under `stonechat/` do not carry the header.

## Merge history

Upstream releases merged into `stonechat`, newest first.

| Date | Upstream tag | Pull request | Conflicts and notes |
|---|---|---|---|
| | | | |

## Ledger of edited Element files

Every Element file that Stonechat changes. Each edit in the file is marked with a `STONECHAT:` comment.

| Path | Reason | Milestone |
|---|---|---|
| `CLAUDE.md` | Load `stonechat/RULES.md` for every Claude chat, after Element's `AGENTS.md`. | M0 |
| `plugins/src/main/kotlin/config/BuildTimeConfig.kt` | Application ID, name, no Firebase, Element links off. | M1 |
| `settings.gradle.kts` | Include `:appicon:stonechat`. | M1 |
| `app/build.gradle.kts` | Use `projects.appicon.stonechat` instead of `appicon.element`. | M1 |
| `appconfig/src/main/kotlin/io/element/android/appconfig/ApplicationConfig.kt` | `PRODUCTION_APPLICATION_NAME` = "Stonechat". | M1 |
| `app/src/main/res/drawable/ic_notification.xml` (new file in an Element module) | Overrides `libraries/designsystem`'s notification icon by resource merging. | M1 |
| `app/src/main/res/values/stonechat_strings.xml` (new file in an Element module) | Overrides one English string that says "Element". | M1 |
| `README.md` | Rewritten for Stonechat: what it is, credit to Element X, license, how it is built. License line says AGPL-3.0-only. | Post-M1, M2 |
| `libraries/matrix/impl/src/main/kotlin/io/element/android/libraries/matrix/impl/auth/RustMatrixAuthenticationService.kt` | Password-login device name that other clients list: "Stonechat Android". | M2.5 |
| `features/login/impl/src/main/kotlin/io/element/android/features/login/impl/screens/qrcode/error/QrCodeErrorView.kt` | Preview app name "Stonechat". The runtime screen already uses the production name. | M2.5 |
| `appconfig/src/main/kotlin/io/element/android/appconfig/LearnMoreConfig.kt` | Learn-more links point to the Stonechat repository instead of element.io help pages. | M2.5 |
| `appnav/src/main/kotlin/io/element/android/appnav/LoggedInFlowNode.kt` | Starts the networks work for each session (`NetworksSessionStarter.start()` in `onCreate`): join bridge spaces, accept their chats, remember left chats. One constructor parameter and one call. | M4 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootView.kt` | "Networks" entry in Settings, after the first divider. New parameter `onOpenNetworks` with a default. | M4 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootNode.kt` | `Callback.navigateToNetworks()` (with an empty default body) passed to the view. | M4 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/PreferencesFlowNode.kt` | `NavTarget.Networks`, resolved with the injected `NetworksEntryPoint`. | M4 |
| `features/preferences/impl/build.gradle.kts` | Depends on `features:networks:api`; tests on `features:networks:test`. | M4 |
| `features/preferences/impl/src/test/kotlin/io/element/android/features/preferences/impl/DefaultPreferencesEntryPointTest.kt` | Passes `FakeNetworksEntryPoint` to the changed constructor. | M4 |

## Emulator smoke test

`stonechat/smoke/` and the job `smoke` in `stonechat-build.yml` (T1) install the debug APK on an emulator and sign in to the test rig. It edits no Element file. See `stonechat/smoke/README.md`.
