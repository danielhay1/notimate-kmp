# Implementation Plan: NotiMate Android MVP

## Architecture Summary

The scaffold already contains Android, iOS, and shared modules. The MVP should keep domain, state contracts, agent policy, and extraction schemas in `:shared`, while Android notification access and provider writes stay in Android-specific code.

The notification agent is a local policy engine. Its job is to decide, on device, how to handle a received notification: ignore it, classify it, extract structured data, defer safe local processing, or create a user-reviewable proposal.

## Proposed Ownership

- `shared/src/commonMain`
  - normalized notification models.
  - classification and extraction result contracts.
  - agent policy rules and action confidence thresholds.
  - privacy redaction rules.
  - MVVM state contracts and testable shared state holders.
  - `AutomationProfile`, Automation, Proposal, and privacy-safe Activity models.
  - proposal lifecycle and validation rules.
  - shared UI state contracts when cross-platform.
- `shared/src/androidMain`
  - Android implementations for shared abstractions only when they must be callable from shared code.
- `androidApp/src/main`
  - `NotificationListenerService`.
  - Notification Access and proposal-alert permission onboarding.
  - WorkManager orchestration.
  - Calendar insert intent and local proposal notification integration.
  - Android app navigation shell.
- `iosApp/`
  - iOS app host for shared UI.
  - no cross-app notification interception in MVP.

## Data Flow

1. `NotificationListenerService` receives a notification event.
2. Capture checks access, pause, monitored-source membership, and selected enabled
   Automation source selectors before reading content. Android maps only admitted
   input into a minimized shared `ObservedNotification`.
3. Repository supplies an atomic local configuration snapshot and owns privacy-safe
   processing metadata.
4. Local agent policy checks source, active Automation conditions, sensitivity, device conditions, and user settings.
5. Classifier routes the event to ignored, possible-calendar-event, unknown, or review-needed.
6. Deterministic extraction or local model inference runs only when device conditions are safe.
7. WorkManager may defer only work that does not require durably retaining raw notification content.
8. Schema validation converts extraction output into structured results or review-needed state.
9. Action engine creates a user-reviewable calendar proposal.
10. When allowed, NotiMate posts a proposal notification that opens Proposal Detail directly.
11. User-reviewed proposals continue to Android Calendar through `ACTION_INSERT`.
12. UI renders Today, Automations, Activity, and Settings from repository-owned state.

## Agent Autonomy Levels

- `Ignore`: deterministic local rules can suppress or ignore low-value notifications.
- `Draft`: useful notifications can become local structured proposals.
- `AutomaticAction`: validated local-LLM `OTP_CODE` extractions can be copied to the device clipboard with `EXTRA_IS_SENSITIVE` when an enabled `COPY_OTP_TO_CLIPBOARD` Automation uses `AUTOMATICALLY_PERFORM`, recording only a content-free `OTP_COPIED_TO_CLIPBOARD` Activity event.
- `Review`: sensitive, ambiguous, low-confidence, or schema-invalid results require user review.
- `ConfirmAndWrite`: external writes require explicit user confirmation; the calendar MVP delegates final save to Android Calendar.
- `Defer`: constrained work has an explicit outcome; WorkManager is conditional on
  separately approved privacy-safe structured retry data.

No MVP path should send raw notification text to a network service or allow model output to bypass schema and policy validation.

## AI Extraction Boundary

Create a `NotificationExtractor` interface in shared/domain terms. The first implementation may use deterministic rules behind the same interface to validate architecture before adding LiteRT or another current Google-recommended on-device inference runtime.

Extractor implementations return strict sealed results. They do not execute side effects. Action execution belongs behind Android platform action handlers and is reached only after policy validation.

## Source Of Truth

- User settings, monitored sources, Profiles, Automations, diagnostics, Proposals, and Activity records are repository-owned.
- Raw notification text is not a durable source of truth.
- Temporary raw payload handling stays in memory. Deferred work carries only privacy-safe structured data.
- Select local storage deliberately: Room for structured proposals and queryable records, DataStore or platform settings for lightweight preferences, and encrypted platform storage for secrets or sensitive credentials.
- UI state is derived from repository/domain state and must not own durable processing truth.

## Testing Strategy

- Common tests for classification, extraction contracts, privacy redaction, and action draft validation.
- Common tests for agent policy decisions and autonomy-level routing.
- Android tests for notification mapping, listener diagnostics, WorkManager behavior, notification deep links, and Calendar intent construction.
- iOS tests only for actual iOS-specific shared behavior.
- Mirror implementation paths in tests and name files with the same subject plus `Test`, for example `AgentPolicy.kt` and `AgentPolicyTest.kt`.
- Do not add UI tests for the MVP. Keep tests focused on logic, business rules, mappers, validation, persistence choices, and privacy behavior.
- Avoid testing framework/library behavior directly.

## Shared Domain Foundation Mapping

Task `005` implements pure contracts under `shared/src/commonMain/.../domain` and
focused tests in `commonTest`. Android host tests exercise those common contracts
for the Android-first MVP; this does not assert iOS runtime verification.

Source admission accepts only source metadata and must run before reading content.
Policy results are advisory and never execute external writes. Profile selection
is separate from global pause. Proposals retain an immutable origin snapshot,
typed ambiguity markers, and local calendar fields; Activity stores typed outcomes
and local identifiers, not free-text content. Redacted string representations are
defense in depth, not permission to log models or persist raw inputs.

Proposal creation starts at `Draft`; validation yields `Ready` or `NeedsReview`.
Dismissal, confirmed successful UI handoff, and expiry are terminal. Failure and
deferral remain retryable without durable raw payloads. Expiry and confidence
thresholds are injected rather than introducing unapproved defaults. The Android
Calendar adapter will resolve wall-clock fields and time-zone/DST ambiguity before
external handoff; this foundation does not implement that adapter.

## Open Decisions

- Qualified model and provisioning UX for the selected LiteRT-LM runtime.
- User-facing retention controls beyond the approved retain-until-deleted policy.
- Whether optional non-sensitive configuration sync ships in the first public release.
- Post-MVP action types and trusted confirmation policies.

## Task 007 Configuration Slice

The Android-first configuration repository uses Room for settings, monitored
application identifiers, Profiles, and their owned Automations. Keeping these in
one database supports atomic selection, pause, source, and ownership updates.
Shared APIs expose domain snapshots through Flow and main-safe suspend operations;
Room entities, converters, relations, and schema remain in `:androidApp`.

A missing installation initializes Personal with calendar suggestions enabled,
`AlwaysReview`, and no monitored applications. Existing unreadable or invalid data
causes a failure; it is not silently replaced. Profiles and Automations retain
their explicit order. The selected Profile survives pause and restart. Deleting
the selected Profile requires an existing replacement in the same transaction;
the last Profile or a Profile's last Automation cannot be deleted.

Capture observes complete committed configuration snapshots. Loading and storage
failure deny source admission; task `008` must supply a real available processor
before content can be read. The configuration observer is process-owned and stops
on storage failure; the repository failure remains observable to other callers.
Restart retries loading without deleting local data.

The database lives in Android's no-backup directory, and automatic app backup is
disabled. No sync, raw payload storage, queue, extraction, or UI is introduced.
Configuration is retained until explicitly edited or Android app data is cleared.
Application-level reset and local-control UI remain separate slices.

`03_UI_STATES_AND_CONTENT.md` lists an empty Profile state, while specification
Requirement 7 and `AutomationProfile` require at least one Automation. This slice
preserves the existing specification/domain invariant; empty Profile support
requires a separate aligned product decision.

## Task 007 Results Slice

`domain/results` owns the platform-neutral repository contract, owned joint snapshot,
revision guards, lifecycle commands, and content-free event mapping. Android owns
Room entities, strict mapping, schema, and application-scoped repository construction.
A separate `local-results.db` in `noBackupFilesDir` keeps configuration unchanged and
allows independent origin snapshots and activity references to outlive their source
records. Proposal and Activity relations share a singleton aggregate so Flow reads
complete committed snapshots. Ordering is creation/event time followed by identifier.

Create and lifecycle operations validate the current snapshot inside the same Room
transaction as proposal and Activity writes. Activity identifier collisions roll back
the proposal change. Updates require the expected revision and a monotonic clock;
expiry no-ops create no revision or Activity. Strict hydration rejects unknown enums,
partial date/time values, invalid state/fields, or invalid revision/timestamps without
resetting records. Standalone Activity insertion excludes proposal lifecycle events.

The approved interim policy retains records until explicit deletion. Nullable expiry
is preserved and only changes lifecycle state when commanded; no raw queue, scheduler,
automatic deletion, retention duration, or full reset is added. Clear Activity preserves
Proposals and configuration. Proposal deletion preserves existing Activity metadata.
No provider work happens in storage; handoff marking requires prior confirmation and
successful Calendar UI opening. Production capture stays unavailable pending separate
integration and model/device qualification.

Shared tests cover restoration, revisions, clocks, expiry, and metadata boundaries.
File-backed Android tests cover restart, concurrent updates, rollback, committed Flow
snapshots, deletion independence, corrupt data failure, and no-backup location.

## Task 008 Shared Extraction Slice

`domain/extraction` in commonMain owns the asynchronous extractor contract,
deterministic labeled-block adapter, strict streaming JSON decoder, resource-gate
contracts, and policy-to-Proposal pipeline. Tests mirror these files in commonTest.
The JSON library uses a custom decoder without adding a serialization compiler
plugin. Duplicate keys are rejected during decoding; parser exceptions never leave
the boundary, and debug input is disabled in decoder exceptions.

The pipeline resolves one explicitly requested Automation in the selected Profile
from a single configuration snapshot. It retains neither raw input nor a queue.
It returns structured local results to its caller; future storage must commit them
before production capture is enabled. Calendar origin labels are independent
snapshots. No repository, UI state holder, notification alerts, or Calendar adapter
is added; existing Room configuration/Flow and fail-closed capture wiring remain.

Confidence, sensitivity, clock, expiry, and threshold are injected without runtime
defaults. Complete candidates routed to review by policy produce a content-free
review outcome; incomplete/ambiguous fields may produce NeedsReview proposals.
Every Calendar candidate, including future adapter output, is schema-validated.

Heavy adapters require Ready and all resource readings Available. Unknown readings
deny heavy work. Deterministic fallback can still produce a Proposal, ignore, or
review outcome; unsupported fallback becomes a typed unavailable/deferred/failure
outcome. Cancellation propagates; ordinary adapter failure exposes no exception
details and attempts deterministic fallback for heavy work.

Parsing/language and schema limits are defined in the specification's Task 008
sections. Android time-zone/DST resolution stays with task 010. Download UI,
privacy-safe scheduled retry, calibrated confidence/sensitivity detection, and
production capture/storage integration remain later slices. WorkManager is absent
because there is no approved durable retry payload or scheduling policy.

## Task 008 Local Inference Extension

`LocalTextInference` is a suspend shared boundary over transient instructions/input
and a response schema. `LocalModelNotificationExtractor` encodes title/body as
untrusted data with explicit posting context and decodes `notification.v1`.
`NotificationAnalysis` separates classification and confidence/sensitivity signals
from the sealed `SuggestedNotificationAction`. `CalendarEvent` and `OtpCode` (`otp.v1`)
are the supported typed actions; new types extend the payload decoder/schema, policy,
and outcome explicitly. `COPY_OTP_TO_CLIPBOARD` is local-LLM-only (no deterministic
fallback) and requires `ConfirmationPolicy.AUTOMATICALLY_PERFORM` to emit a transient
`OtpClipboardCopy`. `AndroidOtpClipboardWriter` writes the code to `ClipboardManager`
with `EXTRA_IS_SENSITIVE = true` and appends a content-free `OTP_COPIED_TO_CLIPBOARD`
Activity record without persisting the OTP value. The existing pipeline applies one
configuration snapshot and the same policy to model and deterministic results.
Native/vendor types never enter commonMain.

The model's uncalibrated confidence is capped by the caller's assessment; caller
sensitivity cannot be cleared. Matching promotion classification returns review until a
separate filtering feature defines its behavior and permissions. Malformed/unsupported
model output requests review; runtime unavailability may use deterministic fallback.

Android's `inference/` owns LiteRT-LM 0.17.1, provisioned-model integrity/confinement,
explicit resource probes, and native lifecycle. CPU-only execution avoids GPU/native
manifest changes. All model/runtime budgets and resource thresholds are caller-owned.
Models are not bundled/downloaded; no target phone or model is implicitly qualified.
Fresh engines/conversations prevent cross-notification context. A tryLock rejects
overlapping input without a raw queue. Timeout/cancellation waits for native terminal
acknowledgement before close; blocking initialization has no hard interruption API.
Unit fakes verify project-owned cancellation, limits, isolation, and error mapping;
actual runtime memory/privacy/quality needs synthetic device qualification.

Production capture remains unavailable. This extension introduces no persistence,
UI, WorkManager, source-notification removal, or external action execution.

LiteRT-LM is the primary runtime for background notification interpretation. Gemini
Nano through ML Kit remains a possible foreground-only adapter: Google's current
[GenAI restrictions](https://developers.google.com/ml-kit/genai#background_usage)
block inference while the app is in the background, including foreground services.
Both would use the same shared advisory contract and validation; new runtime
availability never bypasses policy or enables a new action.

## Task 004 Initial Runtime UI

`designsystem` in commonMain extends Material 3 with the approved stable light/dark
palette, semantic container/content pairs, typography, spacing, and shapes.
ProcessingStatusBanner and ProposalCard consume immutable display state and emit
caller-owned actions. Proposal summaries accept localized, display-ready structured
text; they do not format domain dates, read storage, change lifecycle state, or
launch platform UI. Expired cards expose no lifecycle actions, and future callers
must still enforce revision, expiry, and confirmation guards.

Existing app and developer-tool UI adopt the theme without changing startup,
feature-key gates, or notification posting. Synthetic previews cover both themes,
English/Hebrew RTL, 200% text, and constrained/wider widths. Components adapt to
their available width without window queries; shell size-class ownership remains
deferred. No new state holder, navigation, permission flow, or production capture
integration is introduced. Remaining inventory ships with its screen tasks.

## Task 014 Developer Tooling

`featurekeys` in commonMain owns typed values, JSON validation, the app-owned
manager, startup ViewModel, and stateless editor/form UI. The JSON is a shared
Compose file resource. Android build-type source sets select a debug editor launcher
or normal release launcher; the app shell injects one manager into startup and
feature consumers. Swift `#if DEBUG` supplies the iOS build flag to its shared host.
Android private preferences and iOS UserDefaults store one typed override snapshot;
release never accesses it. Continue publishes only after a successful save.

The Android native sender and Activity live in debug sources. Both navigation and
posting check the first feature key. Posting uses an in-context permission request,
dedicated channel, and content-free public preview. Notification content stays
transient in the form and is passed only to the OS. Existing own-package filtering
and production capture remain unchanged. Pure shared and Android host tests cover
configuration/state/persistence/platform decisions; manual simulator validation
checks startup and delivery without adding UI tests.

## Task 009 Permission And Today Core

`today` in commonMain owns immutable presentation contracts, onboarding progress
contracts, pure result/status mapping, and a scope-injected state holder. An Android
ViewModel retains that holder across configuration changes. Configuration/results
Flows load and retry independently. Structured proposals are projected without
lifecycle writes; a cancellable deadline timer updates expiry presentation. Recent
Activity is limited to five typed outcomes for display without changing retention.

Android owns an atomic versioned progress file in `noBackupFilesDir`, current
Notification Access and alert-permission reads, contextual runtime requests, settings
launchers, and locale-aware date/time formatting. Foreground/settings return reads OS
truth; request/access history only informs education and revocation labels. Separate
one-time effects launch platform UI. Shared renderers neither launch permissions nor
call repositories. Shared navigation covers only onboarding, Today, and Permissions;
Back/forward transitions preserve local progress and Today scroll position.

The shared shell reads one Material adaptive window class and constrains the feed
and education to readable widths. Existing theme/banner/cards are reused; cards have
a display-only mode and Draft label, and unavailable banners can omit a nonexistent
recovery. English/Hebrew resources and synthetic previews cover important states.
`POST_NOTIFICATIONS` moves to the main manifest; debug sender code stays isolated.

Production capture remains unavailable, with no model provisioning, inference,
proposal alert delivery, source-selection UI, Profile switching, lifecycle actions,
or Calendar integration. Task `009` documents the remaining onboarding slices;
tasks `010`–`013` retain their existing feature ownership. Business/state/permission
mapping tests and manual emulator checks supply evidence; no UI tests are introduced.

## Task 010 First Proposal Review Slice

`proposal` in commonMain owns immutable detail contracts, bounded structured edits,
revision-aware observation and commands, dirty navigation decisions, exact expiry
projection, and transient picker requests. The existing `LocalResultsRepository`
remains the sole durable source of truth; its schema and atomic lifecycle/Activity
commands are reused without a migration. Successful commands reload current repository
truth. Failed/cancelled commands disable writes until explicit reload, covering
uncertain commits without automatic command replay.

Android retains the shared holder in `ProposalReviewViewModel`, hosts localized native
date/time pickers, invalidates queued picker sessions on stop/selection changes, and
saves only the route identifier in instance state. MainActivity delegates actions;
no raw fields, inference, provider work, or database entities enter navigation state.
Today uses existing ProposalCard summaries with a View details entry, while the shared
shell owns one adaptive window query and preserves list scroll/selection/edit ownership.
Detail's field/explanation renderers are feature-local Material components. Synthetic
previews cover English/Hebrew RTL, themes, larger text, and compact/expanded states.

Business/state tests cover edits, explicit ambiguity, incomplete saves, atomic command
arguments, dirty/stale/deleted selections, exact expiry, uncertain commits, cancellation,
and picker sessions. No UI tests are introduced. Calendar time semantics, handoff and
alerts/deep links remain separate task 010 slices; capture stays unavailable.

## OTP foundation integration boundary

OTP extraction validates exact, unique source membership before returning a transient outcome.
The Android adapter rejects stale/future input and locked/non-interactive devices, masks previews,
and completes a bounded audit attempt despite caller cancellation after starting a write.
Clipboard and audit are not atomic; storage failures must not trigger a clipboard retry.
Production capture remains disabled. Before activation, implement explicit opt-in and source controls,
revalidate current access/settings/Profile at the write boundary, cancel removed/updated notifications,
prevent duplicates, and qualify a provisioned local model on target devices. Android 15+ OTP redaction
cannot be bypassed by ordinary notification access. See `docs/android-otp-support.md`.
