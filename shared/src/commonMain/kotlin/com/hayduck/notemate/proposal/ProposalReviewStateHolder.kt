package com.hayduck.notemate.proposal

import com.hayduck.notemate.domain.proposal.CalendarDate
import com.hayduck.notemate.domain.proposal.CalendarField
import com.hayduck.notemate.domain.proposal.CalendarTime
import com.hayduck.notemate.domain.proposal.ProposalState
import com.hayduck.notemate.domain.results.LocalResultsRepository
import com.hayduck.notemate.domain.results.ProposalChange
import com.hayduck.notemate.domain.results.StoredCalendarProposal
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Coordinates revision-guarded local review without inference or external actions.
 * The platform supplies a retained main-thread scope and cancels it on owner destruction.
 * Edits remain in memory; only explicit Save writes them to the repository.
 */
class ProposalReviewStateHolder(
    private val repository: LocalResultsRepository,
    private val scope: CoroutineScope,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val activityId: () -> String,
) {
    private val mutableState = MutableStateFlow(ProposalReviewUiState())
    val state = mutableState.asStateFlow()
    private val effectChannel = Channel<ProposalReviewEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    private var observation: Job? = null
    private var expiry: Job? = null
    private var base: StoredCalendarProposal? = null
    private var latest: StoredCalendarProposal? = null
    private var form: ProposalEditForm? = null
    private var hasSnapshot = false
    private var mustReload = false
    private var pendingNavigation: Navigation? = null
    private var session = 0L
    private var pickerField: CalendarField? = null

    /** Selects by identifier; switching away from unsaved edits requires a discard decision. */
    fun open(proposalId: String) {
        if (proposalId.isBlank() || proposalId == state.value.proposalId) return
        requestNavigation(Navigation.Select(proposalId))
    }

    fun onAction(action: ProposalReviewAction) {
        if (state.value.isBusy) return
        if (state.value.showDiscardConfirmation) {
            when (action) {
                ProposalReviewAction.KeepEditing, ProposalReviewAction.Back -> {
                    pendingNavigation = null
                    mutableState.value = state.value.copy(showDiscardConfirmation = false)
                    project()
                }
                ProposalReviewAction.DiscardAndClose -> {
                    val destination = pendingNavigation ?: return
                    pendingNavigation = null
                    navigate(destination)
                }
                else -> Unit
            }
            return
        }
        project()
        when (action) {
            ProposalReviewAction.Back -> requestNavigation(Navigation.Close)
            ProposalReviewAction.Reload -> requestNavigation(Navigation.Reload)
            ProposalReviewAction.DismissMessage ->
                mutableState.value = state.value.copy(message = null)
            ProposalReviewAction.Save -> mutate(ProposalChange.Edit(
                form?.fields ?: return, form?.ambiguousFields ?: return,
            ))
            ProposalReviewAction.Dismiss -> mutate(ProposalChange.Dismiss)
            ProposalReviewAction.Retry -> mutate(ProposalChange.Validate)
            is ProposalReviewAction.EditTitle -> edit { old -> old.updated(title = action.value) }
            is ProposalReviewAction.EditLocation ->
                edit { old -> old.updated(location = action.value) }
            is ProposalReviewAction.ConfirmField -> edit { old ->
                old.updated(ambiguity = old.ambiguousFields - action.field)
            }
            ProposalReviewAction.ClearDate -> edit { it.updated(date = null) }
            ProposalReviewAction.ClearTime -> edit { it.updated(time = null) }
            ProposalReviewAction.ChooseDate -> pick(CalendarField.DATE)
            ProposalReviewAction.ChooseTime -> pick(CalendarField.TIME)
            ProposalReviewAction.KeepEditing, ProposalReviewAction.DiscardAndClose -> Unit
        }
    }

    /** Accepts only the still-active picker session for the current detail and field. */
    fun onDateSelected(session: Long, date: CalendarDate) {
        if (this.session != session || pickerField != CalendarField.DATE) return
        pickerField = null
        project()
        edit { it.updated(date = date) }
    }

    fun onTimeSelected(session: Long, time: CalendarTime) {
        if (this.session != session || pickerField != CalendarField.TIME) return
        pickerField = null
        project()
        edit { it.updated(time = time) }
    }

    /** Cancels pending picker results, including those queued across a lifecycle stop. */
    fun pickerCancelled() {
        pickerField = null
        session++
    }

    /** Queued picker effects are usable only while their selection and edit guards still hold. */
    fun isPickerActive(session: Long): Boolean {
        project()
        return this.session == session && pickerField != null &&
            (state.value.content as? ProposalDetailContent.Ready)?.canEdit == true
    }

    /** A failed platform picker launch leaves structured edits available for another selection. */
    fun pickerUnavailable() {
        pickerCancelled()
        mutableState.value = state.value.copy(message = ProposalReviewMessage.PICKER_UNAVAILABLE)
    }

    /** Rechecks wall-clock deadlines after foreground return without changing stored lifecycle. */
    fun refresh() = project()

    private fun pick(field: CalendarField) {
        val content = state.value.content as? ProposalDetailContent.Ready ?: return
        if (!content.canEdit || pickerField != null) return
        pickerField = field
        session++
        val effect = when (field) {
            CalendarField.DATE -> ProposalReviewEffect.PickDate(session, content.form.date)
            CalendarField.TIME -> ProposalReviewEffect.PickTime(session, content.form.time)
            else -> return
        }
        if (effectChannel.trySend(effect).isFailure) pickerCancelled()
    }

    private fun edit(transform: (ProposalEditForm) -> ProposalEditForm) {
        val content = state.value.content as? ProposalDetailContent.Ready ?: return
        if (!content.canEdit) return
        form = transform(content.form)
        mutableState.value = state.value.copy(message = null)
        project()
    }

    private fun isDirty(): Boolean {
        val saved = base ?: return false
        return form?.sameContent(saved.toForm()) == false
    }

    private fun requestNavigation(destination: Navigation) {
        if (state.value.isBusy || state.value.showDiscardConfirmation) return
        if (isDirty()) {
            pendingNavigation = destination
            mutableState.value = state.value.copy(showDiscardConfirmation = true)
            pickerCancelled()
            project()
        } else {
            navigate(destination)
        }
    }

    private fun navigate(destination: Navigation) {
        when (destination) {
            Navigation.Close -> {
                observation?.cancel()
                expiry?.cancel()
                pickerCancelled()
                base = null
                latest = null
                form = null
                hasSnapshot = false
                mutableState.value = ProposalReviewUiState()
            }
            Navigation.Reload -> state.value.proposalId?.let { observe(it) }
            is Navigation.Select -> observe(destination.id)
        }
    }

    private fun observe(id: String, message: ProposalReviewMessage? = null, busy: Boolean = false) {
        observation?.cancel()
        expiry?.cancel()
        pickerCancelled()
        base = null
        latest = null
        form = null
        hasSnapshot = false
        mustReload = false
        mutableState.value = ProposalReviewUiState(proposalId = id, isBusy = busy, message = message)
        observation = scope.launch {
            try {
                repository.results.collect { results ->
                    val next = results.proposals.firstOrNull { it.proposal.id == id }
                    if (hasSnapshot && latest?.revision != next?.revision) pickerCancelled()
                    hasSnapshot = true
                    latest = next
                    project()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                expiry?.cancel()
                mustReload = true
                if (isDirty()) {
                    mutableState.value = state.value.copy(
                        message = ProposalReviewMessage.RELOAD_REQUIRED,
                    )
                    project()
                } else {
                    hasSnapshot = false
                    mutableState.value = state.value.copy(content = ProposalDetailContent.Failed)
                }
            }
        }
    }

    private fun project() {
        if (!hasSnapshot) return
        if (!isDirty()) {
            base = latest
            form = latest?.toForm()
        }
        val saved = base
        val editing = form
        if (saved == null || editing == null) {
            mutableState.value = state.value.copy(content = ProposalDetailContent.Missing)
            return
        }
        val proposal = saved.proposal
        val currentTime = now()
        val isExpired = proposal.state == ProposalState.EXPIRED ||
            proposal.expiresAtEpochMilliseconds?.let { currentTime >= it } == true
        val stale = mustReload || latest?.revision != saved.revision
        val dirty = isDirty()
        val actionable = proposal.state !in setOf(
            ProposalState.DISMISSED, ProposalState.HANDED_OFF, ProposalState.EXPIRED,
        ) && !isExpired && !stale && !state.value.isBusy &&
            !state.value.showDiscardConfirmation
        val origin = proposal.origin
        mutableState.value = state.value.copy(content = ProposalDetailContent.Ready(
            sourceName = origin.applicationName,
            profileName = origin.profileName,
            automationName = origin.automationName,
            lifecycle = proposal.state,
            explanation = proposal.explanation,
            form = editing,
            isExpired = isExpired,
            isStale = stale,
            hasUnsavedChanges = dirty,
            canEdit = actionable,
            canSave = actionable && dirty && editing.errors.isEmpty(),
            canDismiss = actionable && !dirty,
            canRetry = actionable && !dirty && proposal.state in setOf(
                ProposalState.DRAFT, ProposalState.DEFERRED, ProposalState.FAILED,
            ),
        ))
        expiry?.cancel()
        proposal.expiresAtEpochMilliseconds?.takeIf { it > currentTime }?.let { deadline ->
            expiry = scope.launch {
                delay((deadline - currentTime).coerceAtLeast(1))
                project()
            }
        }
    }

    private fun mutate(change: ProposalChange) {
        val content = state.value.content as? ProposalDetailContent.Ready ?: return
        val allowed = when (change) {
            is ProposalChange.Edit -> content.canSave
            ProposalChange.Dismiss -> content.canDismiss
            ProposalChange.Validate -> content.canRetry
            else -> false
        }
        if (!allowed) return
        val saved = base ?: return
        val id = state.value.proposalId ?: return
        mutableState.value = state.value.copy(isBusy = true, message = null)
        pickerCancelled()
        project()
        scope.launch {
            try {
                repository.changeProposal(id, saved.revision, change, activityId(), now())
                // A fresh observation also handles a later concurrent mutation or deletion.
                observe(id, if (change is ProposalChange.Edit) {
                    ProposalReviewMessage.SAVED
                } else if (change == ProposalChange.Validate) {
                    ProposalReviewMessage.REVALIDATED
                } else null, busy = true)
            } catch (cancelled: CancellationException) {
                mustReload = true
                mutableState.value = state.value.copy(message = ProposalReviewMessage.RELOAD_REQUIRED)
                throw cancelled
            } catch (_: Exception) {
                // Cancellation and storage errors can arrive after commit; never replay the command.
                mustReload = true
                mutableState.value = state.value.copy(message = ProposalReviewMessage.RELOAD_REQUIRED)
            } finally {
                mutableState.value = state.value.copy(isBusy = false)
                project()
            }
        }
    }

    private sealed interface Navigation {
        data object Close : Navigation
        data object Reload : Navigation
        data class Select(val id: String) : Navigation
    }
}

private fun StoredCalendarProposal.toForm(): ProposalEditForm = proposal.let {
    ProposalEditForm(it.fields.title.orEmpty(), it.fields.date, it.fields.time,
        it.fields.location.orEmpty(), it.ambiguousFields)
}

private fun ProposalEditForm.updated(
    title: String = this.title,
    date: CalendarDate? = this.date,
    time: CalendarTime? = this.time,
    location: String = this.location,
    ambiguity: Set<CalendarField> = ambiguousFields,
): ProposalEditForm = ProposalEditForm(title, date, time, location, ambiguity)
