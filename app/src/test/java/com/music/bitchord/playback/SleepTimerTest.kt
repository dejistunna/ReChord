package com.music.bitchord.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.lang.reflect.Proxy

class SleepTimerTest {

    @Test
    fun customSliderSpansOneStepToTwelveHours() {
        assertEquals(SleepTimer.STEP_MINUTES, SleepTimer.minutesAt(0f))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesAt(1f))
        // Dragged past either end, it stays inside the range.
        assertEquals(SleepTimer.STEP_MINUTES, SleepTimer.minutesAt(-0.5f))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesAt(1.5f))
    }

    @Test
    fun customSliderLandsOnWholeSteps() {
        for (i in 0..100) {
            assertEquals(0, SleepTimer.minutesAt(i / 100f) % SleepTimer.STEP_MINUTES)
        }
    }

    @Test
    fun fractionOfIsTheInverseOfMinutesAt() {
        for (minutes in SleepTimer.STEP_MINUTES..SleepTimer.MAX_MINUTES step SleepTimer.STEP_MINUTES) {
            assertEquals(minutes, SleepTimer.minutesAt(SleepTimer.fractionOf(minutes)))
        }
    }

    @Test
    fun calculateFadeVolumeKeepsFullVolumeWhenDisabledOrOutsideWindow() {
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(45_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(30_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(1.0f, SleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = false), 0.001f)
    }

    @Test
    fun calculateFadeVolumeFadesLinearlyDuringLastThirtySeconds() {
        assertEquals(0.5f, SleepTimer.calculateFadeVolume(15_000L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.25f, SleepTimer.calculateFadeVolume(7_500L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, SleepTimer.calculateFadeVolume(0L, fadeOutEnabled = true), 0.001f)
        assertEquals(0.0f, SleepTimer.calculateFadeVolume(-100L, fadeOutEnabled = true), 0.001f)
    }

    private fun fakePlayer(): Player = Proxy.newProxyInstance(
        Player::class.java.classLoader,
        arrayOf(Player::class.java),
    ) { _, _, _ -> null } as Player

    @Test
    fun `sleep pause uses the session wrapper when one exists`() {
        val session = fakePlayer()
        val local = fakePlayer()
        assertSame(session, sleepPauseTarget(session, local))
    }

    @Test
    fun `sleep pause falls back to the local player without a session`() {
        val local = fakePlayer()
        assertSame(local, sleepPauseTarget(null, local))
    }

    @Test
    fun `sleep pause tolerates a torn-down service`() {
        assertEquals(null, sleepPauseTarget(null, null))
    }

    @Test
    fun `chosen stop track pauses only when its own track ends`() {
        assertEquals(
            SleepTimer.StopPointResult.PAUSE_AND_CLEAR,
            SleepTimer.stopPointResult("song-a", "song-a", ended = true),
        )
        assertEquals(
            SleepTimer.StopPointResult.NONE,
            SleepTimer.stopPointResult("song-a", "song-b", ended = true),
        )
        assertEquals(
            SleepTimer.StopPointResult.NONE,
            SleepTimer.stopPointResult(null, "song-a", ended = true),
        )
    }

    @Test
    fun `skipping the chosen stop track clears it without pausing`() {
        assertEquals(
            SleepTimer.StopPointResult.CLEAR_ONLY,
            SleepTimer.stopPointResult("song-a", "song-a", ended = false),
        )
    }

    @Test
    fun `stop after track is cancelled by cancel and by another timer`() {
        SleepTimer.stopAfter("song-a")
        assertEquals("song-a", SleepTimer.afterMediaId.value)
        SleepTimer.clearStopAfter()
        assertEquals(null, SleepTimer.afterMediaId.value)

        SleepTimer.stopAfter("song-a")
        SleepTimer.startAfterTrack()
        assertEquals(null, SleepTimer.afterMediaId.value)

        SleepTimer.stopAfter("song-a")
        SleepTimer.cancel()
        assertEquals(null, SleepTimer.afterMediaId.value)
    }

    @Test
    fun `stop after track does not pause a different track`() {
        SleepTimer.stopAfter("song-a")
        assertEquals(false, SleepTimer.pausesAtEndOf("song-b"))
        assertEquals(true, SleepTimer.pausesAtEndOf("song-a"))
        SleepTimer.cancel()
    }
}
