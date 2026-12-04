package com.hayduck.notemate.proposal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hayduck.notemate.domain.results.LocalResultsRepository
import java.util.UUID

internal class ProposalReviewViewModel(repository: LocalResultsRepository) : ViewModel() {
    val screen = ProposalReviewStateHolder(
        repository, viewModelScope, activityId = { UUID.randomUUID().toString() },
    )
}
