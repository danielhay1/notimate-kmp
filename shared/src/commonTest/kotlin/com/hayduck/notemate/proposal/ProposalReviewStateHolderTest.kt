package com.hayduck.notemate.proposal

import com.hayduck.notemate.domain.activity.ActivityEvent
import com.hayduck.notemate.domain.activity.ActivityRecord
import com.hayduck.notemate.domain.proposal.CalendarDate
import com.hayduck.notemate.domain.proposal.CalendarField
import com.hayduck.notemate.domain.proposal.CalendarFields
import com.hayduck.notemate.domain.proposal.CalendarProposal
import com.hayduck.notemate.domain.proposal.CalendarTime
import com.hayduck.notemate.domain.proposal.ProposalOrigin
import com.hayduck.notemate.domain.proposal.ProposalState
import com.hayduck.notemate.domain.results.LocalResults
import com.hayduck.notemate.domain.results.LocalResultsRepository
import com.hayduck.notemate.domain.results.ProposalChange
import com.hayduck.notemate.domain.results.StoredCalendarProposal
import com.hayduck.notemate.domain.results.activityEvent
import com.hayduck.notemate.domain.results.activityRecord
import com.hayduck.notemate.domain.results.applyChange
import com.hayduck.notemate.domain.results.asNewStoredProposal
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ProposalReviewStateHolderTest {
    @Test
    fun opensRepositorySnapshotWithImmutableOriginAndNoWrites() = runTest {
        val fixture = fixture()
        open(fixture)

        val content = fixture.holder.ready()
        assertEquals("Synthetic application", content.sourceName)
        assertEquals("Synthetic profile", content.profileName)
        assertEquals("Synthetic automation", content.automationName)
        assertEquals(ProposalState.READY, content.lifecycle)
        assertEquals(fields, content.form.fields)
        assertFalse(content.hasUnsavedChanges)
        assertFalse(content.canSave)
        assertTrue(content.canEdit)
        assertTrue(content.canDismiss)
        assertFalse(content.canRetry)
        assertEquals(0, fixture.repository.attempts.size)
    }

    @Test
    fun savesStructuredEditWithCapturedRevisionAndOneAtomicAuditEvent() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        assertTrue(fixture.holder.ready().canSave)
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()

        val stored = fixture.repository.single()
        assertEquals("Edited synthetic event", stored.proposal.fields.title)
        assertEquals(origin, stored.proposal.origin)
        assertEquals(100L, stored.proposal.createdAtEpochMilliseconds)
        assertEquals(1L, stored.revision)
        assertEquals(0L, fixture.repository.attempts.single().expectedRevision)
        assertEquals(1_000L, fixture.repository.attempts.single().now)
        assertEquals(ActivityEvent.PROPOSAL_EDITED,
            fixture.repository.values.value.activity.single().event)
        assertFalse(fixture.holder.ready().hasUnsavedChanges)
        assertEquals(ProposalReviewMessage.SAVED, fixture.holder.state.value.message)
    }

    @Test
    fun incompleteEditsCanBeSavedAndAmbiguityRequiresExplicitConfirmation() = runTest {
        val fixture = fixture(proposal(ambiguity = setOf(CalendarField.TIME)))
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle(""))
        fixture.holder.onAction(ProposalReviewAction.ClearDate)
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()

        val incomplete = fixture.repository.single().proposal
        assertEquals(ProposalState.NEEDS_REVIEW, incomplete.state)
        assertNull(incomplete.fields.title)
        assertNull(incomplete.fields.date)
        assertEquals(setOf(CalendarField.TIME), incomplete.ambiguousFields)
        fixture.holder.onAction(ProposalReviewAction.ConfirmField(CalendarField.TIME))
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()
        assertTrue(fixture.repository.single().proposal.ambiguousFields.isEmpty())
        assertEquals(ProposalState.NEEDS_REVIEW, fixture.repository.single().proposal.state)
        assertEquals(2, fixture.repository.values.value.activity.size)
    }

    @Test
    fun invalidStructuredTextBlocksSaveWithoutDiscardingForm() = runTest {
        val fixture = fixture()
        open(fixture)
        for (invalid in listOf("x".repeat(257), "Synthetic\nevent", "Synthetic\u0085event")) {
            fixture.holder.onAction(ProposalReviewAction.EditTitle(invalid))
            assertEquals(setOf(ProposalEditError.INVALID_TITLE), fixture.holder.ready().form.errors)
            assertFalse(fixture.holder.ready().canSave)
            fixture.holder.onAction(ProposalReviewAction.Save)
            runCurrent()
            assertEquals(invalid, fixture.holder.ready().form.title)
        }
        fixture.holder.onAction(ProposalReviewAction.EditTitle("x".repeat(256)))
        fixture.holder.onAction(ProposalReviewAction.EditLocation("Synthetic\tlocation"))
        assertEquals(setOf(ProposalEditError.INVALID_LOCATION), fixture.holder.ready().form.errors)
        fixture.holder.onAction(ProposalReviewAction.EditLocation("x".repeat(256)))
        assertTrue(fixture.holder.ready().canSave)
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun editingBackToOriginalClearsDirtyState() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        fixture.holder.onAction(ProposalReviewAction.EditTitle(requireNotNull(fields.title)))
        assertFalse(fixture.holder.ready().hasUnsavedChanges)
        assertFalse(fixture.holder.ready().canSave)
        fixture.holder.onAction(ProposalReviewAction.Back)
        assertNull(fixture.holder.state.value.proposalId)
    }

    @Test
    fun dirtyBackCanKeepEditingOrDiscardWithoutRepositoryMutation() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditLocation("Edited synthetic location"))
        fixture.holder.onAction(ProposalReviewAction.Back)
        assertTrue(fixture.holder.state.value.showDiscardConfirmation)
        fixture.holder.onAction(ProposalReviewAction.KeepEditing)
        assertFalse(fixture.holder.state.value.showDiscardConfirmation)
        assertTrue(fixture.holder.ready().hasUnsavedChanges)
        fixture.holder.onAction(ProposalReviewAction.Back)
        fixture.holder.onAction(ProposalReviewAction.DiscardAndClose)
        assertNull(fixture.holder.state.value.proposalId)
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun dirtyNewSelectionWaitsForDiscardDecision() = runTest {
        val first = proposal()
        val second = proposal(id = "second-proposal")
        val fixture = fixture(first, second)
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        fixture.holder.open("second-proposal")
        assertEquals("proposal", fixture.holder.state.value.proposalId)
        assertTrue(fixture.holder.state.value.showDiscardConfirmation)
        fixture.holder.onAction(ProposalReviewAction.KeepEditing)
        fixture.holder.onAction(ProposalReviewAction.Back)
        fixture.holder.onAction(ProposalReviewAction.DiscardAndClose)
        assertNull(fixture.holder.state.value.proposalId)
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        fixture.holder.open("second-proposal")
        fixture.holder.onAction(ProposalReviewAction.DiscardAndClose)
        runCurrent()
        assertEquals("second-proposal", fixture.holder.state.value.proposalId)
        assertFalse(fixture.holder.ready().hasUnsavedChanges)
    }

    @Test
    fun cleanExternalRevisionIsAdoptedWhileDirtyRevisionRequiresExplicitReload() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.repository.externalChange(ProposalChange.Edit(
            fields.copy(title = "External synthetic event"), emptySet()))
        runCurrent()
        assertEquals("External synthetic event", fixture.holder.ready().form.title)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Unsaved synthetic event"))
        fixture.repository.externalChange(ProposalChange.Edit(
            fields.copy(title = "Newest synthetic event"), emptySet()))
        runCurrent()

        assertEquals("Unsaved synthetic event", fixture.holder.ready().form.title)
        assertTrue(fixture.holder.ready().isStale)
        assertFalse(fixture.holder.ready().canSave)
        fixture.holder.onAction(ProposalReviewAction.Save)
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        fixture.holder.onAction(ProposalReviewAction.Retry)
        runCurrent()
        assertTrue(fixture.repository.attempts.isEmpty())
        fixture.holder.onAction(ProposalReviewAction.Reload)
        assertTrue(fixture.holder.state.value.showDiscardConfirmation)
        fixture.holder.onAction(ProposalReviewAction.KeepEditing)
        assertEquals("Unsaved synthetic event", fixture.holder.ready().form.title)
        fixture.holder.onAction(ProposalReviewAction.Reload)
        fixture.holder.onAction(ProposalReviewAction.DiscardAndClose)
        runCurrent()
        assertEquals("Newest synthetic event", fixture.holder.ready().form.title)
        assertFalse(fixture.holder.ready().isStale)
        assertFalse(fixture.holder.ready().hasUnsavedChanges)
    }

    @Test
    fun dirtyDeletedProposalPreservesFormButCannotOverwriteDeletion() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Unsaved synthetic event"))
        fixture.repository.removeAll()
        runCurrent()
        assertFalse(fixture.holder.ready().canSave)
        assertTrue(fixture.holder.ready().isStale)
        assertEquals("Unsaved synthetic event", fixture.holder.ready().form.title)
        fixture.holder.onAction(ProposalReviewAction.Reload)
        fixture.holder.onAction(ProposalReviewAction.DiscardAndClose)
        runCurrent()
        assertIs<ProposalDetailContent.Missing>(fixture.holder.state.value.content)
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun missingSelectionAndObservationFailureCanReload() = runTest {
        val fixture = fixture()
        fixture.holder.open("missing")
        runCurrent()
        assertIs<ProposalDetailContent.Missing>(fixture.holder.state.value.content)
        fixture.repository.failObservation = true
        fixture.holder.open("proposal")
        runCurrent()
        assertIs<ProposalDetailContent.Failed>(fixture.holder.state.value.content)
        fixture.repository.failObservation = false
        fixture.holder.onAction(ProposalReviewAction.Reload)
        runCurrent()
        assertEquals(ProposalState.READY, fixture.holder.ready().lifecycle)
        fixture.repository.removeAll()
        runCurrent()
        assertIs<ProposalDetailContent.Missing>(fixture.holder.state.value.content)
    }

    @Test
    fun expiryAtExactDeadlineBlocksAllCommandsWithoutWritingExpiry() = runTest {
        val fixture = fixture(proposal(expiresAt = 1_100))
        open(fixture)
        advanceTimeBy(99)
        runCurrent()
        assertFalse(fixture.holder.ready().isExpired)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        advanceTimeBy(1)
        runCurrent()
        assertTrue(fixture.holder.ready().isExpired)
        assertFalse(fixture.holder.ready().canSave)
        assertFalse(fixture.holder.ready().canEdit)
        assertFalse(fixture.holder.ready().canDismiss)
        fixture.holder.onAction(ProposalReviewAction.Save)
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        fixture.holder.onAction(ProposalReviewAction.Retry)
        runCurrent()
        assertTrue(fixture.repository.attempts.isEmpty())
        assertEquals(ProposalState.READY, fixture.repository.single().proposal.state)
    }

    @Test
    fun foregroundRefreshAndActionsRecheckWallClockBeforeExpiryTimerDispatch() = runTest {
        var clock = 1_000L
        val fixture = fixture(proposal(expiresAt = 1_100), currentTime = { clock })
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        clock = 1_100
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()
        assertTrue(fixture.holder.ready().isExpired)
        assertTrue(fixture.repository.attempts.isEmpty())

        clock = 1_000
        val foreground = fixture(proposal(expiresAt = 1_100), currentTime = { clock })
        open(foreground)
        assertFalse(foreground.holder.ready().isExpired)
        clock = 1_100
        foreground.holder.refresh()
        assertTrue(foreground.holder.ready().isExpired)
        assertFalse(foreground.holder.ready().canDismiss)
        assertTrue(foreground.repository.attempts.isEmpty())
    }

    @Test
    fun terminalRecordsAreReadOnlyAndDoNotReplayLifecycleCommands() = runTest {
        val draft = proposal().proposal
        for (terminal in listOf(draft.dismiss(100), draft.markHandedOff(100),
            proposal(expiresAt = 900).proposal.expire(900))) {
            val stored = StoredCalendarProposal(terminal, 1,
                if (terminal.state == ProposalState.EXPIRED) 900 else 100)
            val fixture = fixture(stored)
            open(fixture)
            assertFalse(fixture.holder.ready().canEdit)
            assertFalse(fixture.holder.ready().canDismiss)
            assertFalse(fixture.holder.ready().canRetry)
            fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
            fixture.holder.onAction(ProposalReviewAction.Save)
            fixture.holder.onAction(ProposalReviewAction.Dismiss)
            fixture.holder.onAction(ProposalReviewAction.Retry)
            runCurrent()
            assertTrue(fixture.repository.attempts.isEmpty())
        }
    }

    @Test
    fun retryOnlyRevalidatesDraftFailedAndDeferredRecords() = runTest {
        val draft = CalendarProposal.draft("proposal", origin, fields, 100)
        for (retryable in listOf(draft, draft.fail(100), draft.defer(100))) {
            val fixture = fixture(StoredCalendarProposal(retryable, 0, 100))
            open(fixture)
            assertTrue(fixture.holder.ready().canRetry)
            fixture.holder.onAction(ProposalReviewAction.Retry)
            runCurrent()
            assertEquals(ProposalChange.Validate, fixture.repository.attempts.single().change)
            assertEquals(ProposalState.READY, fixture.repository.single().proposal.state)
            assertEquals(ActivityEvent.PROPOSAL_VALIDATED,
                fixture.repository.values.value.activity.single().event)
            assertEquals(ProposalReviewMessage.REVALIDATED, fixture.holder.state.value.message)
        }
    }

    @Test
    fun dirtyFormBlocksDismissAndRetryUntilSavedOrDiscarded() = runTest {
        val fixture = fixture(StoredCalendarProposal(
            CalendarProposal.draft("proposal", origin, fields, 100), 0, 100))
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        assertFalse(fixture.holder.ready().canDismiss)
        assertFalse(fixture.holder.ready().canRetry)
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        fixture.holder.onAction(ProposalReviewAction.Retry)
        runCurrent()
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun delayedDismissBlocksRepeatedCommandsAndBackAndCommitsOnce() = runTest {
        val fixture = fixture()
        open(fixture)
        val gate = CompletableDeferred<Unit>()
        fixture.repository.changeGate = gate
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        runCurrent()
        assertTrue(fixture.holder.state.value.isBusy)
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        fixture.holder.onAction(ProposalReviewAction.Back)
        fixture.holder.onAction(ProposalReviewAction.Retry)
        assertEquals("proposal", fixture.holder.state.value.proposalId)
        gate.complete(Unit)
        runCurrent()
        assertEquals(1, fixture.repository.attempts.size)
        assertEquals(1, fixture.repository.values.value.activity.size)
        assertEquals(ProposalState.DISMISSED, fixture.holder.ready().lifecycle)
        assertFalse(fixture.holder.state.value.isBusy)
    }

    @Test
    fun revisionRaceRejectsWriteAndRequiresReloadBeforeAnotherAttempt() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        val gate = CompletableDeferred<Unit>()
        fixture.repository.changeGate = gate
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()
        fixture.repository.externalChange(ProposalChange.Dismiss)
        gate.complete(Unit)
        runCurrent()
        assertEquals(ProposalReviewMessage.RELOAD_REQUIRED, fixture.holder.state.value.message)
        assertFalse(fixture.holder.ready().canSave)
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()
        assertEquals(1, fixture.repository.attempts.size)
        assertEquals(ProposalState.DISMISSED, fixture.repository.single().proposal.state)
        assertEquals(1, fixture.repository.values.value.activity.size)
    }

    @Test
    fun failureAfterCommitDoesNotAutomaticallyRetryOrDuplicateAudit() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.repository.failAfterCommit = true
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        runCurrent()
        assertEquals(ProposalReviewMessage.RELOAD_REQUIRED, fixture.holder.state.value.message)
        assertFalse(fixture.holder.ready().canDismiss)
        fixture.holder.onAction(ProposalReviewAction.Dismiss)
        runCurrent()
        assertEquals(1, fixture.repository.attempts.size)
        assertEquals(1, fixture.repository.values.value.activity.size)
        fixture.repository.failAfterCommit = false
        fixture.holder.onAction(ProposalReviewAction.Reload)
        runCurrent()
        assertEquals(ProposalState.DISMISSED, fixture.holder.ready().lifecycle)
        assertFalse(fixture.holder.ready().canDismiss)
        assertEquals(1, fixture.repository.values.value.activity.size)
    }

    @Test
    fun cancelledMutationRequiresExplicitReloadBeforeAnotherWrite() = runTest {
        val fixture = fixture()
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        fixture.repository.cancelBeforeCommit = true
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()

        assertFalse(fixture.holder.state.value.isBusy)
        assertEquals(ProposalReviewMessage.RELOAD_REQUIRED, fixture.holder.state.value.message)
        assertFalse(fixture.holder.ready().canSave)
        fixture.holder.onAction(ProposalReviewAction.Save)
        runCurrent()
        assertEquals(1, fixture.repository.attempts.size)
        assertTrue(fixture.repository.values.value.activity.isEmpty())
    }

    @Test
    fun pickerResultsCannotEditAnotherSelectionOrClosedDetail() = runTest {
        val fixture = fixture(proposal(), proposal(id = "second-proposal"))
        val effects = mutableListOf<ProposalReviewEffect>()
        backgroundScope.launch { fixture.holder.effects.collect { effects += it } }
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.ChooseDate)
        runCurrent()
        val first = assertIs<ProposalReviewEffect.PickDate>(effects.single())
        fixture.holder.open("second-proposal")
        runCurrent()
        fixture.holder.onDateSelected(first.session, CalendarDate(2027, 3, 4))
        assertEquals(fields.date, fixture.holder.ready().form.date)
        assertFalse(fixture.holder.ready().hasUnsavedChanges)
        fixture.holder.onAction(ProposalReviewAction.ChooseTime)
        runCurrent()
        val second = assertIs<ProposalReviewEffect.PickTime>(effects.last())
        fixture.holder.onAction(ProposalReviewAction.Back)
        fixture.holder.onTimeSelected(second.session, CalendarTime(12, 30))
        assertNull(fixture.holder.state.value.proposalId)
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun cancelledAndSupersededPickerSessionsAreIgnored() = runTest {
        val fixture = fixture()
        val effects = mutableListOf<ProposalReviewEffect>()
        backgroundScope.launch { fixture.holder.effects.collect { effects += it } }
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.ChooseDate)
        runCurrent()
        val cancelled = assertIs<ProposalReviewEffect.PickDate>(effects.single())
        fixture.holder.pickerCancelled()
        fixture.holder.onAction(ProposalReviewAction.ChooseDate)
        runCurrent()
        val current = assertIs<ProposalReviewEffect.PickDate>(effects.last())
        assertTrue(cancelled.session != current.session)
        fixture.holder.onDateSelected(cancelled.session, CalendarDate(2027, 3, 4))
        assertEquals(fields.date, fixture.holder.ready().form.date)
        fixture.holder.onDateSelected(current.session, CalendarDate(2027, 4, 5))
        assertEquals(CalendarDate(2027, 4, 5), fixture.holder.ready().form.date)
        assertTrue(fixture.holder.ready().hasUnsavedChanges)
    }

    @Test
    fun externalRevisionAndDeletionInvalidateOpenPickerSessions() = runTest {
        val fixture = fixture()
        val effects = mutableListOf<ProposalReviewEffect>()
        backgroundScope.launch { fixture.holder.effects.collect { effects += it } }
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.ChooseDate)
        runCurrent()
        val outdated = assertIs<ProposalReviewEffect.PickDate>(effects.single())
        assertTrue(fixture.holder.isPickerActive(outdated.session))

        val updatedDate = CalendarDate(2027, 5, 6)
        fixture.repository.externalChange(ProposalChange.Edit(
            fields.copy(date = updatedDate), emptySet()))
        runCurrent()
        assertFalse(fixture.holder.isPickerActive(outdated.session))
        fixture.holder.onDateSelected(outdated.session, CalendarDate(2027, 3, 4))
        assertEquals(updatedDate, fixture.holder.ready().form.date)
        assertFalse(fixture.holder.ready().hasUnsavedChanges)

        fixture.holder.onAction(ProposalReviewAction.ChooseDate)
        runCurrent()
        val deleted = assertIs<ProposalReviewEffect.PickDate>(effects.last())
        assertTrue(fixture.holder.isPickerActive(deleted.session))
        fixture.repository.removeAll()
        runCurrent()
        assertFalse(fixture.holder.isPickerActive(deleted.session))
        fixture.holder.onDateSelected(deleted.session, CalendarDate(2027, 7, 8))
        assertIs<ProposalDetailContent.Missing>(fixture.holder.state.value.content)
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    @Test
    fun unavailablePickerPreservesUnsavedEditsAndAllowsFreshPickerSession() = runTest {
        val fixture = fixture()
        val effects = mutableListOf<ProposalReviewEffect>()
        backgroundScope.launch { fixture.holder.effects.collect { effects += it } }
        open(fixture)
        fixture.holder.onAction(ProposalReviewAction.EditTitle("Edited synthetic event"))
        fixture.holder.onAction(ProposalReviewAction.ChooseTime)
        runCurrent()
        val unavailable = assertIs<ProposalReviewEffect.PickTime>(effects.single())
        fixture.holder.pickerUnavailable()

        assertEquals(ProposalReviewMessage.PICKER_UNAVAILABLE, fixture.holder.state.value.message)
        assertFalse(fixture.holder.isPickerActive(unavailable.session))
        assertEquals("Edited synthetic event", fixture.holder.ready().form.title)
        assertTrue(fixture.holder.ready().hasUnsavedChanges)
        fixture.holder.onAction(ProposalReviewAction.ChooseTime)
        runCurrent()
        val reopened = assertIs<ProposalReviewEffect.PickTime>(effects.last())
        assertTrue(fixture.holder.isPickerActive(reopened.session))
        fixture.holder.onTimeSelected(unavailable.session, CalendarTime(9, 10))
        assertEquals(fields.time, fixture.holder.ready().form.time)
        fixture.holder.onTimeSelected(reopened.session, CalendarTime(11, 12))
        assertEquals(CalendarTime(11, 12), fixture.holder.ready().form.time)
        assertEquals("Edited synthetic event", fixture.holder.ready().form.title)
        assertFalse(fixture.holder.isPickerActive(reopened.session))
        assertTrue(fixture.repository.attempts.isEmpty())
    }

    private fun TestScope.fixture(
        vararg stored: StoredCalendarProposal,
        currentTime: (() -> Long)? = null,
    ): Fixture {
        val repository = ReviewResultsRepository(
            if (stored.isEmpty()) listOf(proposal()) else stored.toList())
        var activitySequence = 0
        val holder = ProposalReviewStateHolder(repository, backgroundScope,
            now = { currentTime?.invoke() ?: (1_000 + testScheduler.currentTime) },
            activityId = { "synthetic-activity-${++activitySequence}" })
        return Fixture(holder, repository)
    }

    private fun TestScope.open(fixture: Fixture) {
        fixture.holder.open("proposal")
        runCurrent()
    }

    private fun ProposalReviewStateHolder.ready(): ProposalDetailContent.Ready =
        assertIs<ProposalDetailContent.Ready>(state.value.content)

    private class Fixture(
        val holder: ProposalReviewStateHolder,
        val repository: ReviewResultsRepository,
    )
}

private val origin = ProposalOrigin("profile", "Synthetic profile", "automation",
    "Synthetic automation", "synthetic.application", "Synthetic application")
private val fields = CalendarFields("Synthetic event", CalendarDate(2027, 1, 2),
    CalendarTime(18, 5), "Synthetic location")

private fun proposal(
    id: String = "proposal",
    expiresAt: Long? = null,
    ambiguity: Set<CalendarField> = emptySet(),
): StoredCalendarProposal = CalendarProposal.draft(id, origin, fields, 100, expiresAt, ambiguity)
    .validate(100).asNewStoredProposal()

private class ReviewResultsRepository(
    initial: List<StoredCalendarProposal>,
) : LocalResultsRepository {
    val values = MutableStateFlow(LocalResults(initial, emptyList()))
    val attempts = mutableListOf<ChangeAttempt>()
    var failObservation = false
    var failAfterCommit = false
    var cancelBeforeCommit = false
    var changeGate: CompletableDeferred<Unit>? = null

    override val results: Flow<LocalResults> get() = flow {
        check(!failObservation) { "Synthetic observation failure" }
        emitAll(values)
    }

    override suspend fun get(): LocalResults = values.value

    override suspend fun changeProposal(
        proposalId: String,
        expectedRevision: Long,
        change: ProposalChange,
        activityId: String,
        nowEpochMilliseconds: Long,
    ): StoredCalendarProposal {
        attempts += ChangeAttempt(expectedRevision, change, nowEpochMilliseconds)
        changeGate?.await()
        if (cancelBeforeCommit) throw CancellationException("Synthetic mutation cancellation")
        val next = commit(proposalId, expectedRevision, change, activityId, nowEpochMilliseconds)
        check(!failAfterCommit) { "Synthetic uncertain commit failure" }
        return next
    }

    fun externalChange(change: ProposalChange) {
        val current = single()
        commit(current.proposal.id, current.revision, change,
            "external-activity-${current.revision}", 1_000)
    }

    fun removeAll() {
        values.value = LocalResults(emptyList(), values.value.activity)
    }

    fun single(): StoredCalendarProposal = values.value.proposals.single()

    private fun commit(
        proposalId: String,
        expectedRevision: Long,
        change: ProposalChange,
        activityId: String,
        now: Long,
    ): StoredCalendarProposal {
        val current = values.value.proposals.single { it.proposal.id == proposalId }
        check(values.value.activity.none { it.id == activityId })
        val next = current.applyChange(expectedRevision, change, now)
        val activity = next.proposal.activityRecord(activityId, change.activityEvent, now)
        values.value = LocalResults(values.value.proposals.map {
            if (it.proposal.id == proposalId) next else it
        }, values.value.activity + activity)
        return next
    }

    override suspend fun createProposal(
        proposal: CalendarProposal,
        activityId: String,
    ): StoredCalendarProposal = unexpected()

    override suspend fun appendActivity(activity: ActivityRecord) = unexpected()
    override suspend fun clearActivity() = unexpected()
    override suspend fun deleteProposal(proposalId: String, expectedRevision: Long) = unexpected()
    private fun unexpected(): Nothing = error("Unexpected repository mutation")

    class ChangeAttempt(val expectedRevision: Long, val change: ProposalChange, val now: Long)
}
