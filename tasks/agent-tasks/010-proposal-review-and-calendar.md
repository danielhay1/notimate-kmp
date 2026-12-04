# 010 — Proposal Review And Calendar

**Status:** First review slice implemented; delivery evidence in its pull request
**Depends on:** 008, 009
**Expected branch:** `feature/task010-proposal-review` (base: `dev` at `ff039e5`)

Before editing, verify the checked-out branch. If blocked by a mismatch, tell the
task invoker. The approved Git plan authorizes task-scoped delivery under repository
`AGENTS.md`; merges and protected-branch changes remain user-only.

## Outcome

Let users review and edit calendar proposals, then hand them to Android Calendar
without overstating completion.

## Scope

- Build Proposal Detail with editable structured calendar fields.
- Explain ambiguous or missing information.
- Add proposal notifications with Review and Dismiss actions.
- Deep link to detail with a normal back stack.
- Launch `ACTION_INSERT` and handle missing or failed handlers.

## Guardrails

- Require confirmation before the external Calendar handoff.
- Report `Opened in Calendar` unless creation can be verified.
- Never include sensitive proposal text in logs or test artifacts.

## Done When

- [ ] Review, edit, dismiss, retry, expiry, and handoff paths are covered.
- [ ] Swiping an alert does not delete the in-app proposal.

## Validation

- `./gradlew :shared:allTests :shared:check :androidApp:assembleDebug`
- Manual Calendar handler and deep-link checks.

## Approved First Review Slice

After PR #15 merged, the approved isolated slice adds repository-backed Proposal
Detail and Today entry points without changing permission onboarding. Users can
edit the existing title, date, start time, and optional location, explicitly confirm
ambiguous fields, save incomplete structured information, or dismiss a saved proposal.
Draft, Failed, and Deferred records can revalidate their saved fields; this never
reprocesses a notification or schedules inference.

Origin snapshots, creation, and expiry remain immutable. Commands use the displayed
revision and the existing atomic proposal/Activity repository. Dirty edits survive
configuration changes in the retained state holder, but are not saved in Android
instance state. Only the selected identifier is restored after process recreation;
the latest committed fields are reloaded. Back, selection changes, and explicit
reload require a discard decision when edits exist. Dirty or stale proposals cannot
be dismissed or revalidated. Failed or cancelled mutations require reload because
the database may already have committed.

Expiry is projected at the exact caller-supplied deadline and rechecked before
actions and on foreground return. It blocks edits and commands without synthesizing
an expiry audit, deletion, scheduler, or retention duration. Terminal records remain
read-only. Missing or unreadable records expose safe recovery rather than reset.

Shared renderers use immutable state/actions and the existing theme/cards. Android
owns localized date/time pickers and lifecycle. Compact windows show one destination;
expanded windows can show Today and Detail together, with one selected item and edit
state. Only approved structured fields are persisted; no raw input or OTP is used.

## Remaining Task 010 Slices

- Confirm the end-time, timezone/DST, and timed/all-day product choices. Current
  `CalendarFields` stores one local date and start time; there is no approved duration
  default. The design screen's end time needs a separately specified model/migration.
- Explicitly confirmed Calendar `ACTION_INSERT`, recoverable missing/failed handler
  paths, and truthful post-launch handoff recording, including external-launch versus
  database-update races. The current slice has no Calendar launch button or permission.
- Production proposal-alert adapter/integration contract, Review/Dismiss actions,
  direct Activity PendingIntents, normal cold/warm back stacks, stable identity,
  lock-screen safety, channel/permission gates, stale links, and swipe independence.
- Manual Calendar-handler, deep-link, and proposal-alert checks after those adapters
  exist. Full task acceptance remains unchecked until these slices are delivered.

Production capture stays `PROCESSOR_UNAVAILABLE`. This slice does not enable model
processing, OTP automation, provider writes, Profile management, or task 011.

## Observed Local Validation — 2026-12-04

- Passed `:shared:allTests :shared:check`: 142 shared tests on Android host and
  142 on the iOS simulator, including 23 focused review-state tests.
- Passed `:androidApp:testDebugUnitTest` (54 tests), `:androidApp:lintDebug`,
  `:androidApp:assembleDebug`, and `:androidApp:assembleRelease`.
- Passed all 24 CI-policy/secret-scan-script regression tests. No UI tests added.
- Installed/launched the debug APK on the local Pixel 8 API 35 emulator. Synthetic
  repository fixtures verified Today/detail navigation and list return position,
  origin snapshots, native time selection, explicit ambiguity confirmation,
  unsaved Back/keep/discard, successful Save and Dismiss, and expired read-only detail.
  SQLite inspection confirmed one revision/typed audit per successful command.
- Checked English/light, Hebrew RTL/dark, 200% text, native dark date selection,
  and portrait/landscape list-detail rendering. Configuration changes retained
  dirty edits; the final synthetic preview confirmed detail scroll across resize.
  Visible labels, hierarchy order and wrapped actions were inspected.
- Removed only the manual synthetic fixtures/audits and restored theme, text size,
  app locale and orientation. No production capture or end-to-end ingestion claimed.

Physical-device/OEM behavior, TalkBack/VoiceOver, Android process-death restoration,
and iOS visuals remain unverified. Calendar, alerts and deep-link checks remain
deferred with their unimplemented slices. Hosted checks and independent exact-head
review are separate delivery gates; local evidence does not substitute for them.
