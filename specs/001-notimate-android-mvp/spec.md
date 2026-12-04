# Specification: NotiMate Android MVP

## Overview

Build the Android-first MVP of NotiMate: an on-device smart notification manager that observes selected notification sources, identifies possible calendar events, extracts structured data locally, and creates user-reviewed proposals.

The preferred agent behavior is local-first: every received notification is minimized, classified, and handled on device whenever possible. The agent should produce validated structured proposals and policy decisions, not free-form autonomous side effects.

The first complete action journey is a calendar-event proposal. Reminders, financial records, other actions, automatic profile switching, and direct provider writes remain post-MVP candidates.
The OTP extraction and Android clipboard foundation is implemented separately; its production
activation and user opt-in controls remain pending integration and model/device qualification.

## Requirement 1: Permission Onboarding

**User story:** As a privacy-conscious user, I want a clear onboarding flow before granting notification access so that I understand what NotiMate can read and what stays on device.

### Acceptance Criteria

1. The app explains why notification access is required before opening Android settings.
2. The app states that raw notification content is processed locally.
3. The app detects whether notification access is granted.
4. The app handles denied, granted, and revoked permission states.
5. The app separately explains proposal alerts before requesting `POST_NOTIFICATIONS` on Android 13 or later.
6. If proposal notifications are denied or disabled, processing can continue and proposals remain available in the app.
7. Login is not required to complete onboarding or use the local product.

## Requirement 2: Notification Interception

**User story:** As a user, I want NotiMate to observe incoming notifications so that useful events can be detected automatically.

### Acceptance Criteria

1. Android registers a `NotificationListenerService`.
2. The service extracts only the minimum fields needed for processing.
3. The service processes only sources allowed by the user's monitored-source settings and active Profile.
4. The service records privacy-safe diagnostics when listener connection changes.
5. The product does not claim access to full message or conversation history.

## Requirement 3: Local Classification And Extraction

**User story:** As a user, I want NotiMate to identify possible calendar events without manually reviewing every notification.

### Acceptance Criteria

1. Notifications are classified into possible-calendar-event, ignored, unknown, or review-needed outcomes.
2. Extracted output uses strict structured models.
3. Ambiguous extraction is marked for review instead of auto-action.
4. Raw payloads are not logged or sent to the network.
5. Model output is validated against schemas before any action draft is created.
6. Low-confidence extraction produces `review-needed`, not an automatic action.
7. When optional local generative AI is unavailable, supported deterministic processing and structured automation management remain usable.

## Requirement 4: On-Device Agent Policy

**User story:** As a user, I want the notification agent to act conservatively and privately so that useful automation does not become surprising or unsafe.

### Acceptance Criteria

1. The default policy is on-device processing for received notifications.
2. The agent can automatically ignore deterministic low-value notifications.
3. The agent can create structured action drafts for useful notifications.
4. The agent cannot write to external providers without user confirmation in the MVP.
5. The agent routes sensitive or ambiguous notifications to review, except explicitly opted-in,
   validated OTP clipboard copying under the narrow policy below.
6. If local inference is unavailable, the agent falls back to deterministic rules, structured review, or deferred local work that does not durably retain raw notification text.

## Requirement 5: Calendar Proposal

**User story:** As a user, I want a possible event found in a notification to become an editable calendar proposal that I control.

### Acceptance Criteria

1. A possible event can produce a local structured proposal containing editable title, date, time, and location fields.
2. Proposal Detail identifies the originating source, Profile, and Automation without exposing raw notification history.
3. Ambiguous or missing required fields are highlighted for review.
4. The user can continue to Android Calendar through a pre-filled `ACTION_INSERT` intent.
5. The MVP does not request direct calendar read/write permission.
6. The product uses `Opened in Calendar` unless event creation is verifiably completed.
7. Failed handoffs expose recoverable errors without sensitive content.

## Requirement 6: Today And Controls

**User story:** As a user, I want visibility and control over what NotiMate processed.

### Acceptance Criteria

1. Today shows processing state, the active Profile, proposals needing attention, and recent privacy-safe outcomes.
2. Users can choose monitored notification sources.
3. Users can inspect structured proposals without exposing raw notification history.
4. Users can pause notification processing.
5. Swiping away a proposal notification removes the alert but does not reject the underlying proposal.
6. The notification body and `Review` action open the specific Proposal Detail destination directly.
7. An explicit `Dismiss` action rejects the proposal.

## Requirement 7: Notification Profiles And Automations

**User story:** As a user, I want to group notification automations into selectable Notification Profiles so that I can change how NotiMate behaves.

### Acceptance Criteria

1. Every local installation has at least one Notification Profile.
2. Exactly one Profile is active while processing is enabled in the MVP.
3. A Profile contains one or more user-visible Automations.
4. Each Automation defines sources, conditions, an action, and a confirmation policy.
5. Switching Profiles affects newly received notifications only.
6. Existing proposals retain their originating Profile and Automation.
7. Pausing processing does not delete or replace the selected Profile.
8. Profile management lives under Automations rather than Account settings.
9. External actions use `Always review` in the MVP.
10. The implementation model is named `AutomationProfile`; `Account` remains reserved for login and sync.

## Requirement 8: Optional Account And Sync

**User story:** As a user, I want NotiMate to work without an account and to opt into supported configuration backup only when I choose.

### Acceptance Criteria

1. Core local features work while signed out.
2. Sign-in is offered contextually for backup and sync, not as an onboarding gate.
3. Enabling backup requires a separate explicit opt-in after sign-in.
4. Raw notification content, proposal content, model prompts, and activity history are never synced.
5. Signing out stops future sync without deleting local Profiles and Automations.
6. Sensitive free-text conditions remain local unless a separately specified client-side encryption design is implemented.

## Local Configuration Persistence

Task `007` first delivers Android-local settings, monitored applications, Profiles,
and Automations through one atomic repository source of truth. Settings survive
restart. A missing installation starts with Personal, calendar suggestions using
`AlwaysReview`, and no selected sources. Invalid or unreadable existing storage
must not be silently reset or admit notification content.

Configuration remains local and is excluded from automatic platform backup.
Optional account backup remains a separate explicit opt-in capability.

## Local Results Persistence

The approved interim task `007` policy retains structured Proposals and content-free
Activity records until explicitly deleted. No automatic retention duration is added.
Expiry remains nullable and caller-supplied; reaching an explicit deadline makes a
Proposal non-actionable, and an expiry command records `Expired` without deleting
its structured fields. No scheduler or default expiry duration is implied.

Proposal origin labels are immutable snapshots independent of later configuration
edits or deletion. Proposal commands and their typed Activity records commit
atomically. A stale revision or backwards update clock is rejected. Existing invalid
storage fails without resetting or skipping rows. All results stay local and outside
automatic platform backup; raw notification text and model responses are excluded.

Clearing Activity deletes only audit metadata, leaving Proposals and configuration
intact. Explicit Proposal deletion checks the current revision and leaves existing
Activity references intact. Full local reset and UI confirmation flows remain later
slices; this repository exposes no account or cloud deletion.

## Product Design Authority

Approved screen, flow, state, domain, and design requirements live in `docs/product-design/`.

## Task 008 First Extraction Slice

The first deterministic adapter accepts an English labeled block from minimized
title/body: `Event:`, `Meeting:`, or `Appointment:` supplies a structured title;
`Date:` accepts only `YYYY-MM-DD`; `Time:` accepts only 24-hour `HH:mm`; `Location:`
is optional. Labels are case-insensitive, separated by newlines or semicolons.
Missing fields and repeated or invalid date/time fields require review. Unknown
labels or surrounding narrative are unsupported; unrelated content remains unknown,
and empty content can be ignored. No relative-date, Hebrew-label, natural-language,
duration, time-zone, or DST interpretation is implied. Structured titles may use
Unicode; English/Hebrew UI and locale-aware display remain later UI requirements.

Extractor output is advisory. The `calendar.v1` JSON contract requires exactly
`schema`, `title`, `date`, `time`, `location`, and `ambiguousFields`. Calendar text
fields may be null; ambiguity names use `TITLE`, `DATE`, `TIME`, or `LOCATION`.
Unknown or duplicate keys, wrong types, invalid dates/times, duplicate ambiguity
names, or unsupported schemas are rejected without exposing input in errors.

Inputs are limited to the existing capture bounds (256 title and 4096 body
characters); extracted title/location fields allow at most 256 characters without
control characters. Model output is limited to 8192 characters. These are processing
bounds, not retention policies. Confidence assessment, threshold, sensitivity,
creation time, and nullable expiry are explicit caller policies; this slice adds
no runtime confidence calibration, expiry duration, or retention default.

The shared pipeline rechecks selected-Profile/source admission, Automation
conditions, schema validity, and conservative policy before producing a local
Proposal or typed ignore/review/defer/failure outcome. Low-confidence or sensitive
complete candidates cannot become Ready proposals. Required-field uncertainty
produces NeedsReview. Ready still requires user confirmation before external writes.

Basic rules work without local AI. Heavy work requires Ready plus known available
memory, battery, and thermal signals; otherwise deterministic fallback runs. A
deferred outcome retains no raw input and schedules no retry. Production capture
remains unavailable until durable structured proposal/activity ownership, production
integration, and model/device qualification are complete.

## Task 008 Local Model Interpretation

The approved extension makes an on-device model the primary interpreter when it
is provisioned and resources permit. It receives only the admitted, bounded title
and body, as untrusted JSON data, plus caller-resolved local date/time at posting,
time-zone identifier, and locale. No conversation history, tools, network request,
raw storage, or automatic model download is part of inference.

`notification.v1` requires exactly `schema`, `classification`, `confidence`,
`isSensitive`, and `suggestedAction`. Classification is independent of action:
`POSSIBLE_CALENDAR_EVENT`, `OTP_CODE`, `PROMOTIONAL`, `IGNORED`, `UNKNOWN`, or
`REVIEW_NEEDED`. Confidence must be a JSON number in 0..1; sensitivity must be a
JSON boolean. The tentative model score can only lower the caller's confidence
assessment, and model sensitivity can only add review requirements. Calibration
remains unqualified.

The supported suggestions are `{type: calendar_event, calendar: <calendar.v1>}` and
`{type: otp_code, otp: <otp.v1>}`. A calendar classification requires `calendar.v1`;
an `OTP_CODE` classification requires `otp.v1` (`schema: "otp.v1"` and a 4–8 character
ASCII alphanumeric `code` containing at least one digit); other classifications require
null. Unknown action types, duplicate keys at every level, mismatched classifications,
invalid nested schemas, or malformed output cannot create proposals or clipboard copies.
Matching promotion classification currently yields review, including for an Ignore
Automation; no promotion filtering or source notification cancellation ships.

`COPY_OTP_TO_CLIPBOARD` is local-LLM-only (requiring `LocalAiState.READY` and available
memory, battery, and thermal resources; unavailable or constrained states do not fall
back to deterministic rules) and executes only when the selected enabled Automation is
configured with `ConfirmationPolicy.AUTOMATICALLY_PERFORM`, schema validation succeeds,
confidence meets the caller threshold, and `isSensitive` is false. For OTP analysis, this flag
indicates unrelated sensitive details; the OTP itself is always sensitive. The code must match
the only distinct 4–8 character ASCII alphanumeric token containing a digit in the received
title/body. Invented, partial-token, and multiple-candidate results require review. The validated OTP
remains transient in memory: `AndroidOtpClipboardWriter` writes it to `ClipboardManager`
with `ClipDescription.EXTRA_IS_SENSITIVE = true` (`"android.content.extra.IS_SENSITIVE"`)
so Android 13+ masks the preview overlay, and appends a content-free
`OTP_COPIED_TO_CLIPBOARD` Activity record after the platform write call returns. The adapter rejects input older than
60 seconds, future timestamps, locked devices, and non-interactive devices. Once a write starts,
caller cancellation cannot interrupt the bounded five-second audit attempt. Audit failures may
occur after copying; callers must not retry the clipboard action. Clipboard and Room cannot form
an atomic transaction, and process death can still leave a write without an audit. Android's write
API has no acknowledgement; a normal return cannot prove that device policy accepted the write.

Android 15+ may redact OTP content before delivery to an ordinary third-party notification
listener, regardless of target SDK. NotiMate cannot infer or reconstruct hidden codes. The
restricted `RECEIVE_SENSITIVE_NOTIFICATIONS` permission is not a user-grantable runtime
permission; the MVP does not request special roles, privileged grants, or protection bypasses.
Notification access is separately granted by the user; `POST_NOTIFICATIONS` only authorizes
NotiMate's own alerts. No SMS, inbox, accessibility, overlay, or clipboard runtime permission
is required for this adapter. The sensitive clipboard flag masks previews, not access or encryption.

This slice is a foundation, not an enabled end-to-end feature. Production capture still returns
`PROCESSOR_UNAVAILABLE`. Before activation, integrate explicit opt-in, selected sources/Profile,
model provisioning and qualification, access/settings revalidation at the write boundary,
notification update/removal cancellation, and duplicate prevention. No raw retry queue is allowed.
See [Android OTP support](../../docs/android-otp-support.md) for platform evidence.

Future actions add a typed suggestion, strict payload decoder and response-schema
branch, policy mapping, and proposal outcome. They retain source/Automation admission,
resource checks, validation, and confirmation. Unknown versions/actions fail closed.
Model interpretation never changes the user's configured Automation or executes it.

Relative dates may be interpreted against explicit posting context; uncertain facts
remain null and marked ambiguous. Absolute dates/times are validated independently.
Android time-zone/DST resolution and external handoff remain task 010.

Android uses pinned LiteRT-LM 0.17.1 with CPU inference on supported 64-bit processes.
The caller supplies an immutable, separately provisioned `.litertlm` file under
app-private no-backup storage, its verified SHA256, and model/device-qualified context,
output, memory, battery, thermal, thread, size, and timeout limits. No default model,
automatic downloader, UI, or new network permission is introduced. Unknown resource
readings deny heavy inference; rules remain usable on unsupported devices.

Each request owns a fresh conversation, with native logs and cache disabled. Busy
admission does not queue raw requests. Native cancellation is requested on timeout,
caller cancellation, or output overflow; cleanup waits for native completion before
closing JNI resources. Native initialization and cancellation acknowledgement can
exceed the deadline. A stalled runtime remains busy rather than deleting active
resources; this limitation requires target-device qualification before activation.

## Initial Runtime Design System

Task `004` supplies shared theme foundations, ProcessingStatusBanner, and
ProposalCard from the approved design-system contract. Components render explicit
immutable state with localized labels and caller-owned events. They do not enable
processing, schedule retries, persist content, or perform external actions.
Synthetic previews support English/Hebrew RTL, both themes, and large text.
Permission/Today screens and production integration remain separate tasks.

## Developer Feature Keys

Task `014` adds one shared bundled JSON of typed feature defaults and an injected
shared manager. Release loads only JSON defaults and opens the app. Debug startup
shows every key, default, and editable effective value in a scrollable shared editor.
Boolean values use switches; Int/Float/Double values use validated numeric fields;
String values use text fields. Continue saves overrides separately, updates the
manager, and enters the normal app. Overrides survive relaunches and app updates
until edited, app data is cleared, or the app is uninstalled; the JSON never changes.
Invalid defaults or unreadable storage block startup; failed saves allow retry.
Stale or malformed overrides use current defaults with a visible notice.

The initial `notificationTestingEnabled` boolean defaults to false. In Android debug
builds it gates a manual title/body notification form and native posting. Permission
requests occur on Send; denied or blocked notifications expose settings/retry. Posted
notifications hide input in lock-screen public previews and open the normal app on
tap. Form content is transient and validation uses synthetic input. The Android
sender is absent from release. Task `009` adds the normal-app alert permission
declaration and contextual education. iOS shares keys and the debug
editor but has no native sender in this slice. Own-package capture filtering and
fail-closed production extraction remain unchanged. See `docs/feature-keys.md`.

## Task 009 Permission And Today Core

The approved first slice implements Android privacy/permission education and a
repository-backed Today feed. Onboarding step, prior verified Notification Access,
and outgoing-alert request history are stored locally outside automatic backup.
Current grants are verified from Android after settings return and on foreground
entry; stored history distinguishes revoked access without inventing a grant.
Declining access or alerts never deletes configuration or results. Contextual alert
requests are separate from listener access and do not enable processing or delivery.

Today shows the selected Profile, source and enabled-Automation counts, global pause
preference, stored structured proposals, and the latest five content-free Activity
outcomes. The presentation limit does not change retention. Dismissed/handed-off
proposals are excluded from the queue. Explicit expiry deadlines change display
without mutating storage or generating events. Other saved proposals are view-only
until task `010`; no lifecycle action or Calendar handoff is implemented here.

Configuration and results load/fail/retry independently. Existing results remain
accessible when Notification Access or alert permission is lost. Processing stays
unavailable because production capture is still gated, even with grants and an
unpaused preference. No claim of running basic extraction, model readiness, download,
automatic retry, or proposal delivery is made. The actual repository starter Profile
is displayed; additional example automations and monitored sources are not seeded.

Shared stateless UI supports English/Hebrew RTL, both themes, large text, and readable
window-based sizing. Android owns lifecycle, permissions, settings launchers, local
progress storage, and locale-aware date/time display. iOS retains its existing host
and developer startup; it does not gain Android-equivalent notification access.
Monitored-source selection and remaining canonical onboarding are later task `009`
slices. Profile switching/management remains task `011`; full primary navigation,
Activity, and Settings follow their working destinations rather than placeholder tabs.

## Task 010 First Proposal Review Slice

Today opens a stored Proposal by identifier. Detail exposes immutable source,
Profile, and Automation origin snapshots, structured field editors, and explicit
missing/ambiguous-field guidance. Android localized date/time pickers choose local
wall-clock fields without assigning an instant, timezone, end time, or duration.
The existing title/location bounds of 256 characters without control characters
also apply to manual edits. Empty required fields can be saved as NeedsReview;
ambiguity clears only through an explicit field confirmation.

Save and Dismiss use revision-guarded repository commands with atomic typed Activity
records. Draft, Failed, and Deferred proposals can revalidate saved structured fields;
this does not rerun extraction or imply that a deferred retry was scheduled. Dirty
edits must be saved or discarded before Dismiss or revalidation. Stale revisions or
deleted records cannot be overwritten. Unconfirmed writes, including cancellation,
require explicit reload before another mutation, since commit may have occurred.

Unsaved edits are retained across Android configuration changes in memory. They do
not enter saved instance state; only the selected identifier is restored after
process recreation. Navigation or reload away from dirty edits requires a discard
decision. Explicit expiry deadlines block mutations immediately, without writing
automatic lifecycle events or adding a scheduler. Missing/storage-failed and terminal
records have safe read-only/reload/Back behavior. Resizing preserves selection and edits.

Calendar handoff and proposal alerts/deep links remain later task 010 slices. Detail
states that saving updates the local proposal only. End-time, timezone/DST and all-day
semantics need explicit product decisions before Calendar integration. Production
capture and automatic OTP actions remain unavailable.
