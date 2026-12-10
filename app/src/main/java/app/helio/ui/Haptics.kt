package app.helio.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Haptics matched to the action, not one pattern for everything.
 *
 * Compose 1.7.2 (compose-bom 2024.09.00) has only `LongPress` and `TextHandleMove` in
 * `HapticFeedbackType`, so a typed confirm or tick does not compile on this BOM. The meaningful
 * patterns come from the platform constants, each with the API floor it needs, and a fallback below
 * that floor rather than silence. minSdk is 28. See docs/APPLE_DESIGN_SPEC.md section 6.
 */
private fun View.feedback(constant: Int, fallback: Int) = performHapticFeedback(constant, fallback)

/** A save, a grant, a sync: something completed. CONFIRM is API 30; below that a soft-key tap. */
fun View.hapticConfirm() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    } else {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}

/** A selection that changed, such as a tab. SEGMENT_TICK is API 34; below that a soft-key tap. */
fun View.hapticSelect() {
    if (Build.VERSION.SDK_INT >= 34) {
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    } else {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}

/** A value snapping to a step, such as a slider. SEGMENT_FREQUENT_TICK is API 34; below that a clock tick. */
fun View.hapticStep() {
    if (Build.VERSION.SDK_INT >= 34) {
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
    } else {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}
