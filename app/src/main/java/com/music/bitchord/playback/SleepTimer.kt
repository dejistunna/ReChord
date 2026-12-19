package com.music.bitchord.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * Sleep timer. Holds a deadline; [PlaybackService] watches it and pauses
 * playback once it passes.
 *
 * A deadline rather than a countdown: nothing has to tick for the timer to
 * stay accurate, so it survives the player UI being dismissed, and any
 * observer can work out how long is left for itself. elapsedRealtime, not
 * wall clock, so changing the system time can't cut a timer short.
 */
object SleepTimer {

    /** Deadline on [SystemClock.elapsedRealtime], or null when no timer is set. */
    val deadline = MutableStateFlow<Long?>(null)

    /** The preset that was chosen, so the picker can tick it. Null when off. */
    val minutes = MutableStateFlow<Int?>(null)

    /**
     * Pause when the current track ends instead of after a fixed wait.
     *
     * Deliberately not expressed as a deadline of "duration minus position":
     * seeking, crossfade and a queue that reorders itself would all leave that
     * number wrong, whereas the track ending is an event the player reports.
     */
    val afterTrack = MutableStateFlow(false)

    /**
     * Video id of the queue track the listener picked as the stopping point,
     * or null when no stopping point is set. Playback pauses when this track
     * ends. Unlike [afterTrack], which applies to whatever is playing now,
     * this one waits for a named track and leaves every other track alone.
     */
    val afterMediaId = MutableStateFlow<String?>(null)

    /** Durations offered in the picker. */
    val PRESETS = listOf(15, 30, 45, 60)

    /** The custom picker moves in steps this size, from one step up to [MAX_MINUTES]. */
    const val STEP_MINUTES = 5

    /** Longest custom duration: twelve hours. */
    const val MAX_MINUTES = 720

    /** The custom duration a slider at [fraction] (0..1) of its travel stands for. */
    fun minutesAt(fraction: Float): Int {
        val raw = STEP_MINUTES + fraction.coerceIn(0f, 1f) * (MAX_MINUTES - STEP_MINUTES)
        return (raw / STEP_MINUTES).roundToInt() * STEP_MINUTES
    }

    /** Where [minutes] sits along the custom slider, the inverse of [minutesAt]. */
    fun fractionOf(minutes: Int): Float =
        (minutes - STEP_MINUTES).toFloat() / (MAX_MINUTES - STEP_MINUTES)

    /** Whether any kind of timer is currently armed. */
    val isRunning: Boolean get() = deadline.value != null || afterTrack.value || afterMediaId.value != null

    fun start(minutes: Int) {
        afterTrack.value = false
        afterMediaId.value = null
        this.minutes.value = minutes
        deadline.value = SystemClock.elapsedRealtime() + minutes * 60_000L
    }

    /** Pause once the track playing right now finishes. */
    fun startAfterTrack() {
        minutes.value = null
        deadline.value = null
        afterMediaId.value = null
        afterTrack.value = true
    }

    /** Pause once the queue track with [mediaId] finishes. */
    fun stopAfter(mediaId: String) {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
        afterMediaId.value = mediaId
    }

    /** Clears only the chosen stopping track, leaving other timers alone. */
    fun clearStopAfter() {
        afterMediaId.value = null
    }

    fun cancel() {
        minutes.value = null
        deadline.value = null
        afterTrack.value = false
        afterMediaId.value = null
    }

    /**
     * Whether the end of [mediaId] should pause playback. True for the
     * "after this song" timer, and for the chosen stopping track only.
     */
    fun pausesAtEndOf(mediaId: String?): Boolean =
        afterTrack.value || (mediaId != null && afterMediaId.value == mediaId)

    /** What a track transition does to the chosen stopping point. */
    enum class StopPointResult { NONE, PAUSE_AND_CLEAR, CLEAR_ONLY }

    /**
     * [stoppingPoint] is the track the listener picked; [finishedMediaId] is
     * the track that just left playback. A finished track pauses, a skipped
     * one only clears the stopping point, and any other track leaves it set.
     */
    fun stopPointResult(
        stoppingPoint: String?,
        finishedMediaId: String?,
        ended: Boolean,
    ): StopPointResult = when {
        stoppingPoint == null || stoppingPoint != finishedMediaId -> StopPointResult.NONE
        ended -> StopPointResult.PAUSE_AND_CLEAR
        else -> StopPointResult.CLEAR_ONLY
    }

    /** How long is left, or null when no timer is running. */
    fun remainingMs(): Long? =
        deadline.value?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }

    /** Duration of the volume fade-out before playback stops (30 seconds). */
    const val FADE_OUT_DURATION_MS = 30_000L

    /**
     * Volume multiplier (0.0f..1.0f) for [remainingMs] milliseconds before deadline.
     * When fade is active and under [fadeDurationMs], volume decreases linearly to 0.
     */
    fun calculateFadeVolume(
        remainingMs: Long,
        fadeDurationMs: Long = FADE_OUT_DURATION_MS,
        fadeOutEnabled: Boolean = true,
    ): Float {
        if (!fadeOutEnabled || remainingMs >= fadeDurationMs) return 1f
        if (remainingMs <= 0L || fadeDurationMs <= 0L) return 0f
        return (remainingMs.toFloat() / fadeDurationMs.toFloat()).coerceIn(0f, 1f)
    }
}
