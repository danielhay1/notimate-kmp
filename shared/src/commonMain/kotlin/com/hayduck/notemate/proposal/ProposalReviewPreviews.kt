package com.hayduck.notemate.proposal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.hayduck.notemate.designsystem.NotiMateTheme
import com.hayduck.notemate.domain.proposal.CalendarDate
import com.hayduck.notemate.domain.proposal.CalendarField
import com.hayduck.notemate.domain.proposal.CalendarTime
import com.hayduck.notemate.domain.proposal.ProposalExplanation
import com.hayduck.notemate.domain.proposal.ProposalState
import com.hayduck.notemate.today.NotificationAccessState
import com.hayduck.notemate.today.OnboardingLoadState
import com.hayduck.notemate.today.ProposalAlertPermission
import com.hayduck.notemate.today.TodayConfigurationUiState
import com.hayduck.notemate.today.TodayContent
import com.hayduck.notemate.today.TodayDestination
import com.hayduck.notemate.today.TodayProposalUiState
import com.hayduck.notemate.today.TodayResultsUiState
import com.hayduck.notemate.today.TodayTextFormatter
import com.hayduck.notemate.today.TodayUiState
import note_mate.shared.generated.resources.Res
import note_mate.shared.generated.resources.preview_automation
import note_mate.shared.generated.resources.preview_profile
import note_mate.shared.generated.resources.preview_source
import note_mate.shared.generated.resources.preview_title
import note_mate.shared.generated.resources.today_preview_date
import note_mate.shared.generated.resources.today_preview_stamp
import note_mate.shared.generated.resources.today_preview_time
import org.jetbrains.compose.resources.stringResource

@Preview(name = "Detail · light", group = "Proposal review", widthDp = 360, heightDp = 900)
@Composable
private fun ProposalReviewLightPreview() = ProposalReviewPreview()

@Preview(name = "Detail · dark", group = "Proposal review", widthDp = 360, heightDp = 900)
@Composable
private fun ProposalReviewDarkPreview() = ProposalReviewPreview(dark = true)

@Preview(
    name = "Detail · Hebrew", group = "Proposal review", locale = "he", widthDp = 360,
    heightDp = 900,
)
@Composable
private fun ProposalReviewHebrewPreview() = ProposalReviewPreview(rtl = true)

@Preview(
    name = "Detail · English · 200%", group = "Proposal review", locale = "en", widthDp = 320,
    heightDp = 1000,
)
@Composable
private fun ProposalReviewLargePreview() = ProposalReviewPreview(fontScale = 2f)

@Preview(
    name = "Detail · Hebrew dark · 200%", group = "Proposal review", locale = "he", widthDp = 320,
    heightDp = 1000,
)
@Composable
private fun ProposalReviewHebrewDarkLargePreview() = ProposalReviewPreview(
    dark = true, rtl = true, fontScale = 2f,
)

@Preview(name = "Detail · saved and ready", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewReadyPreview() = ProposalReviewPreview(lifecycle = ProposalState.READY)

@Preview(name = "Detail · failed", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewFailedPreview() = ProposalReviewPreview(lifecycle = ProposalState.FAILED)

@Preview(name = "Detail · expired", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewExpiredPreview() = ProposalReviewPreview(
    lifecycle = ProposalState.EXPIRED,
)

@Preview(name = "Detail · stale edits", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewStalePreview() = ProposalReviewPreview(stale = true)

@Preview(name = "Detail · discard", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewDiscardPreview() = ProposalReviewPreview(discard = true)

@Preview(name = "Detail · missing", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewMissingPreview() = ProposalReviewPreview(missing = true)

@Preview(name = "Detail · loading", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewLoadingPreview() = ProposalReviewPreview(
    loadState = ProposalDetailContent.Loading,
)

@Preview(name = "Detail · loading failed", group = "Proposal states", widthDp = 360)
@Composable
private fun ProposalReviewLoadFailedPreview() = ProposalReviewPreview(
    loadState = ProposalDetailContent.Failed,
)

@Preview(name = "Today and detail · expanded", group = "Proposal shell", widthDp = 1000)
@Composable
private fun ProposalReviewExpandedPreview() = ProposalReviewPreview(shell = true)

@Preview(
    name = "Today and detail · Hebrew dark · 200%", group = "Proposal shell", locale = "he",
    widthDp = 1000, heightDp = 1000,
)
@Composable
private fun ProposalReviewExpandedHebrewPreview() = ProposalReviewPreview(
    dark = true, rtl = true, fontScale = 2f, shell = true,
)

@Composable
private fun ProposalReviewPreview(
    dark: Boolean = false,
    rtl: Boolean = false,
    fontScale: Float = 1f,
    lifecycle: ProposalState = ProposalState.NEEDS_REVIEW,
    stale: Boolean = false,
    discard: Boolean = false,
    missing: Boolean = false,
    shell: Boolean = false,
    loadState: ProposalDetailContent? = null,
) {
    val density = LocalDensity.current
    val date = stringResource(Res.string.today_preview_date)
    val time = stringResource(Res.string.today_preview_time)
    val stamp = stringResource(Res.string.today_preview_stamp)
    val source = stringResource(Res.string.preview_source)
    val profile = stringResource(Res.string.preview_profile)
    val automation = stringResource(Res.string.preview_automation)
    val title = stringResource(Res.string.preview_title)
    val formatter = object : TodayTextFormatter {
        override fun date(value: CalendarDate): String = date
        override fun time(value: CalendarTime): String = time
        override fun timestamp(epochMilliseconds: Long): String = stamp
    }
    val complete = lifecycle == ProposalState.READY
    val expired = lifecycle == ProposalState.EXPIRED
    val form = ProposalEditForm(
        title, CalendarDate(2026, 10, 20),
        if (complete) CalendarTime(18, 0) else null,
        location = "",
        ambiguousFields = if (complete) emptySet() else setOf(CalendarField.DATE),
    )
    val state = ProposalReviewUiState(
        proposalId = "synthetic-proposal",
        content = loadState ?: if (missing) ProposalDetailContent.Missing
            else ProposalDetailContent.Ready(
            sourceName = source,
            profileName = profile,
            automationName = automation,
            lifecycle = lifecycle,
            explanation = ProposalExplanation.POSSIBLE_CALENDAR_EVENT,
            form = form,
            isExpired = expired,
            isStale = stale,
            hasUnsavedChanges = stale || discard,
            canEdit = !expired && !stale,
            canSave = discard,
            canRetry = lifecycle == ProposalState.FAILED,
            canDismiss = !expired && !stale && !discard,
        ),
        showDiscardConfirmation = discard,
    )
    CompositionLocalProvider(
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalDensity provides Density(density.density, fontScale),
    ) {
        NotiMateTheme(darkTheme = dark) {
            if (shell) {
                TodayContent(
                    state = TodayUiState(
                        onboarding = OnboardingLoadState.READY,
                        destination = TodayDestination.TODAY,
                        access = NotificationAccessState.GRANTED,
                        alerts = ProposalAlertPermission.DENIED,
                        configuration = TodayConfigurationUiState.Ready(profile, false, 0, 1),
                        results = TodayResultsUiState.Ready(
                            proposals = listOf(TodayProposalUiState(
                                id = "synthetic-proposal",
                                title = title,
                                date = form.date,
                                time = form.time,
                                location = null,
                                sourceName = source,
                                profileName = profile,
                                automationName = automation,
                                state = lifecycle,
                            )),
                            recentOutcomes = emptyList(),
                        ),
                    ),
                    onAction = {},
                    formatter = formatter,
                    detailState = state,
                )
            } else {
                ProposalDetailScreen(state, {}, formatter)
            }
        }
    }
}
