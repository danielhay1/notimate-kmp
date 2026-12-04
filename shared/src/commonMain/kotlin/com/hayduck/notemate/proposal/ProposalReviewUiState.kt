package com.hayduck.notemate.proposal

import com.hayduck.notemate.domain.proposal.CalendarDate
import com.hayduck.notemate.domain.proposal.CalendarField
import com.hayduck.notemate.domain.proposal.CalendarFields
import com.hayduck.notemate.domain.proposal.CalendarTime
import com.hayduck.notemate.domain.proposal.ProposalExplanation
import com.hayduck.notemate.domain.proposal.ProposalIssue
import com.hayduck.notemate.domain.proposal.ProposalState
import com.hayduck.notemate.domain.proposal.validationIssues

enum class ProposalEditError { INVALID_TITLE, INVALID_LOCATION }

/** Transient structured edits; callers explicitly confirm every ambiguous field. */
class ProposalEditForm(
    val title: String,
    val date: CalendarDate?,
    val time: CalendarTime?,
    val location: String,
    ambiguousFields: Set<CalendarField>,
) {
    private val ambiguity = ambiguousFields.toSet()
    val ambiguousFields: Set<CalendarField> get() = ambiguity.toSet()
    val fields: CalendarFields get() = CalendarFields(
        title.takeUnless { it.isBlank() }, date, time, location.takeUnless { it.isBlank() },
    )
    val issues: Set<ProposalIssue> get() = fields.validationIssues(ambiguity)
    val errors: Set<ProposalEditError> get() = buildSet {
        if (!title.isValidStructuredText()) add(ProposalEditError.INVALID_TITLE)
        if (!location.isValidStructuredText()) add(ProposalEditError.INVALID_LOCATION)
    }

    internal fun sameContent(other: ProposalEditForm): Boolean = title == other.title &&
        date == other.date && time == other.time && location == other.location &&
        ambiguity == other.ambiguity

    override fun toString(): String = "ProposalEditForm(content=[REDACTED])"
}

private fun String.isValidStructuredText(): Boolean = length <= 256 &&
    none { it.code < 32 || it.code in 127..159 }

sealed interface ProposalDetailContent {
    data object Loading : ProposalDetailContent
    data object Failed : ProposalDetailContent
    data object Missing : ProposalDetailContent

    /** Origin labels are immutable repository snapshots, independent of the active Profile. */
    class Ready(
        val sourceName: String,
        val profileName: String,
        val automationName: String,
        val lifecycle: ProposalState,
        val explanation: ProposalExplanation,
        val form: ProposalEditForm,
        val isExpired: Boolean,
        val isStale: Boolean,
        val hasUnsavedChanges: Boolean,
        val canEdit: Boolean,
        val canSave: Boolean,
        val canRetry: Boolean,
        val canDismiss: Boolean,
    ) : ProposalDetailContent {
        override fun toString(): String = "ProposalDetailContent.Ready(content=[REDACTED])"
    }
}

enum class ProposalReviewMessage { SAVED, REVALIDATED, PICKER_UNAVAILABLE, RELOAD_REQUIRED }

/** A selected identifier is the detail route; structured edits never enter saved instance state. */
data class ProposalReviewUiState(
    val proposalId: String? = null,
    val content: ProposalDetailContent = ProposalDetailContent.Loading,
    val isBusy: Boolean = false,
    val showDiscardConfirmation: Boolean = false,
    val message: ProposalReviewMessage? = null,
)

sealed interface ProposalReviewAction {
    data object Back : ProposalReviewAction
    data object KeepEditing : ProposalReviewAction
    data object DiscardAndClose : ProposalReviewAction
    data object Reload : ProposalReviewAction
    data object Save : ProposalReviewAction
    data object Dismiss : ProposalReviewAction
    data object Retry : ProposalReviewAction
    data object DismissMessage : ProposalReviewAction
    class EditTitle(val value: String) : ProposalReviewAction {
        override fun toString(): String = "EditTitle([REDACTED])"
    }
    class EditLocation(val value: String) : ProposalReviewAction {
        override fun toString(): String = "EditLocation([REDACTED])"
    }
    data class ConfirmField(val field: CalendarField) : ProposalReviewAction
    data object ChooseDate : ProposalReviewAction
    data object ChooseTime : ProposalReviewAction
    data object ClearDate : ProposalReviewAction
    data object ClearTime : ProposalReviewAction
}

/** Android owns localized pickers. A session prevents late results editing another selection. */
sealed interface ProposalReviewEffect {
    data class PickDate(val session: Long, val date: CalendarDate?) : ProposalReviewEffect
    data class PickTime(val session: Long, val time: CalendarTime?) : ProposalReviewEffect
}
