package com.kinvault.app

import androidx.compose.animation.core.CubicBezierEasing

/** Shared motion rhythm: no overshoot, short feedback, calm surface transitions. */
internal object KinMotion {
    const val Press = 100
    const val Feedback = 160
    const val Transition = 240
    const val Surface = 280
    const val Data = 450
    val Ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
