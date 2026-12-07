<!-- STONECHAT: README rewritten for Stonechat, so it no longer describes Element X. Element's original is at v26.11.1 upstream. Listed in stonechat/UPSTREAM.md. -->

# Stonechat

Stonechat is a free and open source [Matrix](https://matrix.org/) client for Android.

It is a fork of [Element X Android](https://github.com/element-hq/element-x-android), based on Element X v26.11.1, and it keeps Element X's architecture: a [Jetpack Compose](https://developer.android.com/jetpack/compose) interface over the [Matrix Rust SDK](https://github.com/matrix-org/matrix-rust-sdk).

Stonechat is in early development. It is not made by, and is not affiliated with, Element.

## Credit

Element X Android is made by [Element](https://element.io/) and its contributors. Stonechat aims to keep merging Element X releases. Every Element file that Stonechat changes is listed in [stonechat/UPSTREAM.md](stonechat/UPSTREAM.md).

## License

Stonechat is free software, licensed under the [GNU Affero General Public License, version 3 only](LICENSE) (AGPL-3.0-only), like Element X Android. Element's commercial license does not cover Stonechat.

Copyright (c) 2026 gureet for Stonechat's changes.

Copyright notices from Element X Android, kept as they were upstream:

Copyright (c) 2025 Element Creations Ltd.
Copyright (c) 2022 - 2025 New Vector Ltd.

## How it is built

Stonechat is built in GitHub Actions. The workflow is [`.github/workflows/stonechat-build.yml`](.github/workflows/stonechat-build.yml). It runs on every push to `stonechat` and on every pull request into it. It runs `./gradlew :app:assembleFdroidDebug` and attaches two debug APKs to the run: a universal one, and one for 64-bit ARM phones. The artifacts are kept for 30 days.

Milestone logs and build notes are in [stonechat/BUILD_LOG.md](stonechat/BUILD_LOG.md).
