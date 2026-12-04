package com.hayduck.notemate.proposal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.hayduck.notemate.designsystem.NotiMateShapes
import com.hayduck.notemate.designsystem.NotiMateSpacing
import com.hayduck.notemate.domain.proposal.CalendarField
import com.hayduck.notemate.domain.proposal.ProposalExplanation
import com.hayduck.notemate.domain.proposal.ProposalIssue
import com.hayduck.notemate.domain.proposal.ProposalState
import com.hayduck.notemate.today.TodayTextFormatter
import note_mate.shared.generated.resources.Res
import note_mate.shared.generated.resources.review_ambiguous
import note_mate.shared.generated.resources.review_automation
import note_mate.shared.generated.resources.review_back
import note_mate.shared.generated.resources.review_busy
import note_mate.shared.generated.resources.review_calendar_unavailable
import note_mate.shared.generated.resources.review_choose_date
import note_mate.shared.generated.resources.review_choose_time
import note_mate.shared.generated.resources.review_clear_date
import note_mate.shared.generated.resources.review_clear_time
import note_mate.shared.generated.resources.review_close_message
import note_mate.shared.generated.resources.review_confirm_date
import note_mate.shared.generated.resources.review_confirm_location
import note_mate.shared.generated.resources.review_confirm_time
import note_mate.shared.generated.resources.review_confirm_title
import note_mate.shared.generated.resources.review_corrected
import note_mate.shared.generated.resources.review_deferred
import note_mate.shared.generated.resources.review_discard
import note_mate.shared.generated.resources.review_discard_body
import note_mate.shared.generated.resources.review_discard_title
import note_mate.shared.generated.resources.review_dismiss
import note_mate.shared.generated.resources.review_dismissed
import note_mate.shared.generated.resources.review_draft
import note_mate.shared.generated.resources.review_expired
import note_mate.shared.generated.resources.review_failed
import note_mate.shared.generated.resources.review_failure_status
import note_mate.shared.generated.resources.review_field_date
import note_mate.shared.generated.resources.review_field_location
import note_mate.shared.generated.resources.review_field_time
import note_mate.shared.generated.resources.review_field_title
import note_mate.shared.generated.resources.review_fields
import note_mate.shared.generated.resources.review_handed_off
import note_mate.shared.generated.resources.review_incomplete_save
import note_mate.shared.generated.resources.review_invalid_text
import note_mate.shared.generated.resources.review_keep_editing
import note_mate.shared.generated.resources.review_loading
import note_mate.shared.generated.resources.review_missing
import note_mate.shared.generated.resources.review_missing_date
import note_mate.shared.generated.resources.review_missing_time
import note_mate.shared.generated.resources.review_missing_title
import note_mate.shared.generated.resources.review_needs_review
import note_mate.shared.generated.resources.review_no_changes
import note_mate.shared.generated.resources.review_not_set
import note_mate.shared.generated.resources.review_origin_explanation
import note_mate.shared.generated.resources.review_origin_heading
import note_mate.shared.generated.resources.review_picker_unavailable
import note_mate.shared.generated.resources.review_possible_event
import note_mate.shared.generated.resources.review_profile
import note_mate.shared.generated.resources.review_ready
import note_mate.shared.generated.resources.review_reload
import note_mate.shared.generated.resources.review_reload_required
import note_mate.shared.generated.resources.review_retry
import note_mate.shared.generated.resources.review_retry_explanation
import note_mate.shared.generated.resources.review_revalidated
import note_mate.shared.generated.resources.review_save
import note_mate.shared.generated.resources.review_saved
import note_mate.shared.generated.resources.review_source
import note_mate.shared.generated.resources.review_stale
import note_mate.shared.generated.resources.review_title
import note_mate.shared.generated.resources.review_unsaved
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Renders transient structured edits; the caller guards mutations, Back, and native pickers. */
@Composable
fun ProposalDetailScreen(
    state: ProposalReviewUiState,
    onAction: (ProposalReviewAction) -> Unit,
    formatter: TodayTextFormatter,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    key(state.proposalId) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(NotiMateSpacing.space16),
            verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space24),
        ) {
            item(key = "heading") {
                Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space8)) {
                    ReviewButton(Res.string.review_back, enabled = !state.isBusy) {
                        onAction(ProposalReviewAction.Back)
                    }
                    ReviewHeading(stringResource(Res.string.review_title))
                }
            }
            state.message?.let { message ->
                item(key = "message") {
                    ExplanationPanel(
                        stringResource(when (message) {
                            ProposalReviewMessage.SAVED -> Res.string.review_saved
                            ProposalReviewMessage.REVALIDATED -> Res.string.review_revalidated
                            ProposalReviewMessage.PICKER_UNAVAILABLE ->
                                Res.string.review_picker_unavailable
                            ProposalReviewMessage.RELOAD_REQUIRED ->
                                Res.string.review_reload_required
                        }),
                        announce = true,
                    ) {
                        if (message == ProposalReviewMessage.RELOAD_REQUIRED) {
                            ReviewButton(Res.string.review_reload, enabled = !state.isBusy) {
                                onAction(ProposalReviewAction.Reload)
                            }
                        }
                        ReviewButton(Res.string.review_close_message) {
                            onAction(ProposalReviewAction.DismissMessage)
                        }
                    }
                }
            }
            if (state.isBusy) {
                item(key = "busy") {
                    Text(
                        stringResource(Res.string.review_busy),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            when (val content = state.content) {
                ProposalDetailContent.Loading -> item(key = "loading") {
                    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space12)) {
                        CircularProgressIndicator()
                        Text(stringResource(Res.string.review_loading))
                    }
                }
                ProposalDetailContent.Failed -> item(key = "failed") {
                    ExplanationPanel(stringResource(Res.string.review_failed)) {
                        ReviewButton(Res.string.review_reload, enabled = !state.isBusy) {
                            onAction(ProposalReviewAction.Reload)
                        }
                    }
                }
                ProposalDetailContent.Missing -> item(key = "missing") {
                    ExplanationPanel(stringResource(Res.string.review_missing))
                }
                is ProposalDetailContent.Ready -> {
                    item(key = "context") { ProposalContext(content) }
                    item(key = "status") { ProposalStatus(content, !state.isBusy, onAction) }
                    item(key = "fields") {
                        ProposalFields(content, !state.isBusy, formatter, onAction)
                    }
                    item(key = "actions") { ProposalActions(content, !state.isBusy, onAction) }
                }
            }
            item(key = "calendar-availability") {
                ExplanationPanel(stringResource(Res.string.review_calendar_unavailable))
            }
        }
    }
    if (state.showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { onAction(ProposalReviewAction.KeepEditing) },
            title = { Text(stringResource(Res.string.review_discard_title)) },
            text = { Text(stringResource(Res.string.review_discard_body)) },
            confirmButton = {
                TextButton(onClick = { onAction(ProposalReviewAction.DiscardAndClose) }) {
                    Text(stringResource(Res.string.review_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { onAction(ProposalReviewAction.KeepEditing) }) {
                    Text(stringResource(Res.string.review_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun ProposalContext(content: ProposalDetailContent.Ready) {
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space8)) {
        ReviewHeading(stringResource(Res.string.review_origin_heading))
        Text(stringResource(Res.string.review_source, content.sourceName))
        Text(stringResource(Res.string.review_profile, content.profileName))
        Text(stringResource(Res.string.review_automation, content.automationName))
        Text(
            stringResource(Res.string.review_origin_explanation),
            style = MaterialTheme.typography.bodySmall,
        )
        ExplanationPanel(stringResource(when (content.explanation) {
            ProposalExplanation.POSSIBLE_CALENDAR_EVENT -> Res.string.review_possible_event
            ProposalExplanation.USER_CORRECTED_FIELDS -> Res.string.review_corrected
        }))
    }
}

@Composable
private fun ProposalStatus(
    content: ProposalDetailContent.Ready,
    enabled: Boolean,
    onAction: (ProposalReviewAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space12)) {
        val status = when {
            content.isExpired -> Res.string.review_expired
            else -> when (content.lifecycle) {
                ProposalState.DRAFT -> Res.string.review_draft
                ProposalState.NEEDS_REVIEW -> Res.string.review_needs_review
                ProposalState.READY -> Res.string.review_ready
                ProposalState.DEFERRED -> Res.string.review_deferred
                ProposalState.FAILED -> Res.string.review_failure_status
                ProposalState.EXPIRED -> Res.string.review_expired
                ProposalState.DISMISSED -> Res.string.review_dismissed
                ProposalState.HANDED_OFF -> Res.string.review_handed_off
            }
        }
        Text(stringResource(status), style = MaterialTheme.typography.titleMedium)
        if (content.isStale) {
            ExplanationPanel(stringResource(Res.string.review_stale)) {
                ReviewButton(Res.string.review_reload, enabled) {
                    onAction(ProposalReviewAction.Reload)
                }
            }
        }
    }
}

@Composable
private fun ProposalFields(
    content: ProposalDetailContent.Ready,
    enabled: Boolean,
    formatter: TodayTextFormatter,
    onAction: (ProposalReviewAction) -> Unit,
) {
    val form = content.form
    val editable = content.canEdit && enabled
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space24)) {
        ReviewHeading(stringResource(Res.string.review_fields))
        ProposalTextField(
            label = Res.string.review_field_title,
            value = form.title,
            editable = editable,
            missing = ProposalIssue.MISSING_TITLE in form.issues,
            invalid = ProposalEditError.INVALID_TITLE in form.errors,
            missingExplanation = Res.string.review_missing_title,
            onValueChange = { onAction(ProposalReviewAction.EditTitle(it)) },
        ) { AmbiguityExplanation(CalendarField.TITLE, form, editable, onAction) }
        ProposalPickerField(
            label = Res.string.review_field_date,
            value = form.date?.let(formatter::date),
            editable = editable,
            chooseLabel = Res.string.review_choose_date,
            clearLabel = Res.string.review_clear_date,
            missingExplanation = Res.string.review_missing_date,
            onChoose = { onAction(ProposalReviewAction.ChooseDate) },
            onClear = { onAction(ProposalReviewAction.ClearDate) },
        ) { AmbiguityExplanation(CalendarField.DATE, form, editable, onAction) }
        ProposalPickerField(
            label = Res.string.review_field_time,
            value = form.time?.let(formatter::time),
            editable = editable,
            chooseLabel = Res.string.review_choose_time,
            clearLabel = Res.string.review_clear_time,
            missingExplanation = Res.string.review_missing_time,
            onChoose = { onAction(ProposalReviewAction.ChooseTime) },
            onClear = { onAction(ProposalReviewAction.ClearTime) },
        ) { AmbiguityExplanation(CalendarField.TIME, form, editable, onAction) }
        ProposalTextField(
            label = Res.string.review_field_location,
            value = form.location,
            editable = editable,
            missing = false,
            invalid = ProposalEditError.INVALID_LOCATION in form.errors,
            onValueChange = { onAction(ProposalReviewAction.EditLocation(it)) },
        ) { AmbiguityExplanation(CalendarField.LOCATION, form, editable, onAction) }
    }
}

@Composable
private fun ProposalTextField(
    label: StringResource,
    value: String,
    editable: Boolean,
    missing: Boolean,
    invalid: Boolean,
    missingExplanation: StringResource? = null,
    onValueChange: (String) -> Unit,
    explanation: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space8)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(label)) },
            readOnly = !editable,
            isError = missing || invalid,
            supportingText = if (missing || invalid) {
                {
                    Column {
                        if (invalid) FieldError(Res.string.review_invalid_text)
                        if (missing && missingExplanation != null) FieldError(missingExplanation)
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        explanation()
    }
}

@Composable
private fun ProposalPickerField(
    label: StringResource,
    value: String?,
    editable: Boolean,
    chooseLabel: StringResource,
    clearLabel: StringResource,
    missingExplanation: StringResource,
    onChoose: () -> Unit,
    onClear: () -> Unit,
    explanation: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space8)) {
        OutlinedTextField(
            value = value ?: stringResource(Res.string.review_not_set),
            onValueChange = {},
            label = { Text(stringResource(label)) },
            readOnly = true,
            isError = value == null,
            supportingText = if (value == null) {
                { FieldError(missingExplanation) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
        )
        if (editable) {
            ReviewButton(chooseLabel, onClick = onChoose)
            if (value != null) ReviewButton(clearLabel, onClick = onClear)
        }
        explanation()
    }
}

@Composable
private fun AmbiguityExplanation(
    field: CalendarField,
    form: ProposalEditForm,
    editable: Boolean,
    onAction: (ProposalReviewAction) -> Unit,
) {
    if (field !in form.ambiguousFields) return
    ExplanationPanel(stringResource(Res.string.review_ambiguous)) {
        if (editable) {
            ReviewButton(when (field) {
                CalendarField.TITLE -> Res.string.review_confirm_title
                CalendarField.DATE -> Res.string.review_confirm_date
                CalendarField.TIME -> Res.string.review_confirm_time
                CalendarField.LOCATION -> Res.string.review_confirm_location
            }) { onAction(ProposalReviewAction.ConfirmField(field)) }
        }
    }
}

@Composable
private fun ProposalActions(
    content: ProposalDetailContent.Ready,
    enabled: Boolean,
    onAction: (ProposalReviewAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space12)) {
        if (content.canEdit) {
            Text(stringResource(Res.string.review_incomplete_save))
            Text(stringResource(if (content.hasUnsavedChanges) {
                Res.string.review_unsaved
            } else {
                Res.string.review_no_changes
            }))
            Button(
                onClick = { onAction(ProposalReviewAction.Save) },
                enabled = enabled && content.canSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = NotiMateSpacing.space48),
            ) { Text(stringResource(Res.string.review_save)) }
        }
        if (content.canRetry) {
            Text(stringResource(Res.string.review_retry_explanation))
            ReviewButton(Res.string.review_retry, enabled) {
                onAction(ProposalReviewAction.Retry)
            }
        }
        if (content.canDismiss) {
            ReviewButton(Res.string.review_dismiss, enabled) {
                onAction(ProposalReviewAction.Dismiss)
            }
        }
    }
}

@Composable
private fun ReviewHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun FieldError(message: StringResource) {
    Text(
        stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ExplanationPanel(
    text: String,
    announce: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    Surface(
        shape = NotiMateShapes.compactPanel,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(NotiMateSpacing.space12)
                .then(if (announce) Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                } else Modifier),
            verticalArrangement = Arrangement.spacedBy(NotiMateSpacing.space8),
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            actions()
        }
    }
}

@Composable
private fun ReviewButton(
    label: StringResource,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = NotiMateSpacing.space48),
    ) { Text(stringResource(label)) }
}
