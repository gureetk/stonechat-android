# M07 Inbox badges and chips

Status: in progress
Date: 2026-12-08
Branch and pull request: `m/07-inbox-badges-and-chips`, pull request to follow
Upstream base: Element X v26.11.1, `stonechat` at `61e17fe` (M5 merged)

## Result

Work in progress. Written so far:

- Networks module: the registry walks nested spaces the network's bot created (communities, guild and category spaces) to four levels, with the creators check on every room and space found there. New `RoomOrigins` (manual tag, then tree, then bridge info read from the user's homeserver over HTTP, then nothing), with its stores and the trust rule.
- Inbox: badge at the avatar's bottom right, chips as the list's sticky header, the filter-empty line, hidden bridge rooms, and the long-press sheet with the Network item.

## How it was verified

Nothing has run yet. CI rounds are listed here as they happen.

## Changes

To be completed.

## Decisions

To be completed.

## Problems and open questions for the Director

## For the next hand test

## Handoff
