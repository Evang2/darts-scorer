# Changelog

## 1.1.0 — Unreleased

### Match history and recovery

- Find completed and unfinished matches in **All Matches** on the Players screen.
  Inspect match IDs, players, rules, leg results and winners, or resume a specific
  unfinished game. **Resume latest match** remains available.
- Confirm before Undo reopens a completed match.
- Distinguish database read failures from an empty history. A damaged match can be
  isolated while other results remain available.
- Review conflicting versions of the same match before a backup merge. The local
  game is retained when IDs match.

### Scoring and rematches

- Preview the active player's remaining score while typing. Clear resets the entry
  without changing the saved score or turn.
- Submit a visit immediately with **26**, **41**, **45**, **60**, **85** or **100**.
  Quick scores follow the same validation, bust and checkout rules as manual entry.
- Keep player cards in throwing order and highlight the active player in place.
  Reserve space for checkout information and feedback so the keypad stays in position.
- Move **Checkout** above the keypad and **Submit** to the bottom right. Replace
  backspace with a wider **Clear** key. **No Score / Bust** stays a one-tap action.
- Choose **Rematch** to start a new game with the same players and rules. The
  opening thrower rotates from the original starter. **Done** exits the scoreboard.

### Statistics and reports

- Separate **Checkout %** (successful double-outs per visit with a finishing attempt)
  from **Double %** (successful double-outs per dart aimed at a finishing double).
  Both percentages pool counts across the selected games.
- Use the optional **Misses** selector to distinguish zero attempts from an unknown
  count. Validate attempts against the visit total, including when adding missing
  historical counts. Show recorded-only rates when coverage is incomplete.
- Update charts, comparisons, CSV and PDF reports to reflect the new definitions.
  Spreadsheet users comparing against 1.0.1 should use **Double %** for the previous
  per-dart Checkout % metric.
- Filter by another participant in multiplayer games while keeping head-to-head
  statistics specific to two-player matches.

### Compatibility

Room remains at schema version 2 and JSON backups remain at format version 1.
Keep a dated local JSON copy before updating. Drive uploads replace the managed
snapshot. Backup conflict warnings do not reconcile divergent match histories.

## [1.0.1 — Beta](https://github.com/Evang2/darts-scorer/releases/tag/v1.0.1) — 2026-12-20

The first published beta included offline X01 scoring, configurable starting scores,
checkout suggestions, Undo and Redo, player profiles, saved matches, statistics,
charts and double-attempt tracking. It supported JSON backups, CSV and PDF reports
and optional Google Drive backup and restore for authorized testers.

This beta fixed a release startup crash and improved Google sign-in and checkout
tracking.
