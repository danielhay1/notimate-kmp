package com.hayduck.notemate.proposal

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.repeatOnLifecycle
import com.hayduck.notemate.domain.proposal.CalendarDate
import com.hayduck.notemate.domain.proposal.CalendarTime
import java.util.Calendar

/** Native pickers are transient and dismissed on stop; only a live session can update edits. */
@Composable
internal fun ProposalReviewPlatform(
    activity: ComponentActivity,
    screen: ProposalReviewStateHolder,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { screen.refresh() }
    LaunchedEffect(activity, screen) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var picker: Dialog? = null
            try {
                screen.effects.collect { effect ->
                    val session = when (effect) {
                        is ProposalReviewEffect.PickDate -> effect.session
                        is ProposalReviewEffect.PickTime -> effect.session
                    }
                    if (!screen.isPickerActive(session)) return@collect
                    val current = Calendar.getInstance()
                    val theme = if (activity.resources.configuration.uiMode and
                        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                    ) {
                        android.R.style.Theme_Material_Dialog_Alert
                    } else {
                        android.R.style.Theme_Material_Light_Dialog_Alert
                    }
                    val dialog = when (effect) {
                        is ProposalReviewEffect.PickDate -> DatePickerDialog(
                            activity,
                            theme,
                            { _, year, month, day ->
                                screen.onDateSelected(session, CalendarDate(year, month + 1, day))
                            },
                            effect.date?.year ?: current.get(Calendar.YEAR),
                            effect.date?.month?.minus(1) ?: current.get(Calendar.MONTH),
                            effect.date?.day ?: current.get(Calendar.DAY_OF_MONTH),
                        )
                        is ProposalReviewEffect.PickTime -> TimePickerDialog(
                            activity,
                            theme,
                            { _, hour, minute ->
                                screen.onTimeSelected(session, CalendarTime(hour, minute))
                            },
                            effect.time?.hour ?: current.get(Calendar.HOUR_OF_DAY),
                            effect.time?.minute ?: current.get(Calendar.MINUTE),
                            DateFormat.is24HourFormat(activity),
                        )
                    }
                    picker = dialog
                    dialog.setOnDismissListener { screen.pickerCancelled() }
                    try {
                        dialog.show()
                    } catch (_: RuntimeException) {
                        screen.pickerUnavailable()
                    }
                }
            } finally {
                picker?.setOnDismissListener(null)
                picker?.dismiss()
                screen.pickerCancelled()
            }
        }
    }
}
