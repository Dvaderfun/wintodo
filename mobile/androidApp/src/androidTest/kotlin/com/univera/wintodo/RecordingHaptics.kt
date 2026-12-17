package com.univera.wintodo

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

internal class RecordingHaptics(private val onEvent: (HapticFeedbackType) -> Unit = {}) : HapticFeedback {
    private val recorded = mutableListOf<HapticFeedbackType>()
    val events: List<HapticFeedbackType> get() = recorded

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        recorded += hapticFeedbackType
        onEvent(hapticFeedbackType)
    }
}
