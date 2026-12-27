// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState

/** Plays [XrSound]s. Call from the main thread; [release] when done. */
public interface XrSoundPlayer {
    /** Plays [sound] at [volume] (0..1), restarting it if it is already playing. */
    public fun play(sound: XrSound, volume: Float)

    /** Frees the player's audio resources; it plays nothing afterwards. */
    public fun release()
}

/**
 * The default player: each sound synthesised once ([XrSoundSynth]) into its own static [AudioTrack], tagged as UI
 * sonification. Tracks are created on first use.
 */
public class AudioTrackSoundPlayer internal constructor(
    private val sampleRate: Int,
    private val customize: (AudioTrack.Builder) -> Unit,
) : XrSoundPlayer {
    /** A player at [sampleRate] Hz. */
    public constructor(sampleRate: Int = XrSoundSynth.DefaultSampleRate) : this(sampleRate, {})

    private val tracks = HashMap<XrSound, AudioTrack>()
    private var released = false

    private fun builder(bytes: Int): AudioTrack.Builder = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        )
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(bytes)
        .also(customize)

    private fun track(sound: XrSound): AudioTrack? = tracks[sound] ?: runCatching {
        val pcm = XrSoundSynth.pcm(sound, sampleRate)
        builder(pcm.size * 2).build().also { it.write(pcm, 0, pcm.size); tracks[sound] = it }
    }.getOrNull()

    override fun play(sound: XrSound, volume: Float) {
        if (released) return
        val t = track(sound) ?: return
        runCatching {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.setVolume(volume.coerceIn(0f, 1f))
            t.play()
        }
    }

    override fun release() {
        released = true
        tracks.values.forEach { it.release() }
        tracks.clear()
    }
}

/** An [AudioTrackSoundPlayer] for the composition, released when it leaves. */
@Composable
public fun rememberXrSoundPlayer(): XrSoundPlayer {
    val player = remember { AudioTrackSoundPlayer() }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

/**
 * Plays [feedback]'s sounds on [player] as [visual] changes ([soundsFor]): hover, press and release for a button drawn
 * from poke or far pointing. Put it next to the control; it draws nothing.
 */
@Composable
public fun PressSoundEffect(visual: PressVisual, player: XrSoundPlayer, feedback: XrAudioFeedback = XrAudioFeedback()) {
    val current = rememberUpdatedState(visual)
    val settings = rememberUpdatedState(feedback)
    LaunchedEffect(player) {
        var previous = current.value
        snapshotFlow { current.value }.collect { v ->
            soundsFor(previous, v).forEach { settings.value.play(player, it) }
            previous = v
        }
    }
}

/**
 * Plays [feedback]'s sounds on [player] as a control's [state] changes ([soundsFor]): hover, press, release and toggle,
 * from any input. Put it next to the control; it draws nothing.
 */
@Composable
public fun InteractionSoundEffect(state: InteractionState, player: XrSoundPlayer, feedback: XrAudioFeedback = XrAudioFeedback()) {
    val current = rememberUpdatedState(state)
    val settings = rememberUpdatedState(feedback)
    LaunchedEffect(player) {
        var previous = current.value
        snapshotFlow { current.value }.collect { s ->
            soundsFor(previous, s).forEach { settings.value.play(player, it) }
            previous = s
        }
    }
}
