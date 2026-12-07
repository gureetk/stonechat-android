# M03 Networks core

Status: in progress
Date: 2026-12-07
Branch and pull request: `m/03-networks-core`, pull request to follow
Upstream base: Element X v26.11.1 (`stonechat` at `a86d36c`, after M2.5)

## Result
In progress. Code for discovery, the bridge client, the registry, membership and persistence is written, and its 74 plain unit tests pass in the builder's workspace (see "How it was verified"). CI has not run yet.

## How it was verified
- Builder workspace, before the first push: the `api`, `impl` and `test` sources (except `impl/.../sdk/`, which needs Element's modules) compiled and ran as a plain JVM Gradle project with the same Kotlin (2.4.21), OkHttp (5.5.1), kotlinx-serialization (1.12.0), coroutines (1.11.0), JUnit 4, Truth and Turbine versions as the version catalog, and small stand-ins for `RoomId`, `UserId` and Timber. 74 tests, 0 failures; the 4 rig tests skipped as designed. This is not the Android build.
- CI: not yet.

## Changes
To be completed.

## Decisions
To be completed.

## Problems and open questions for the Director
To be completed.

## For the next hand test
Nothing to try: nothing in this milestone is visible or called by the app.

## Handoff
To be completed.
