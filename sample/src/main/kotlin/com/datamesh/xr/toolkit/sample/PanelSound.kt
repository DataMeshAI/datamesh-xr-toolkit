// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.xr.runtime.Session
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.ui.audio.AudioTrackSoundPlayer
import com.datamesh.xr.toolkit.ui.audio.SpatialSoundPlayer
import com.datamesh.xr.toolkit.ui.audio.XrSound
import com.datamesh.xr.toolkit.ui.audio.XrSoundPlayer

/** The logcat tag for the device pages' sounds. */
internal const val SoundTag = "XrToolkitSound"

/**
 * A sound player for a device page whose sounds come from [source] (a panel or target) as a SceneCore point source
 * ([SpatialSoundPlayer]), when there is a [session], the entity exists and the session has spatial audio. Otherwise
 * (no session yet, the panel not made, or no spatial audio in the current mode) it is the plain, non-spatial
 * [AudioTrackSoundPlayer]. Every sound is logged under [SoundTag] with the player that played it. Released when it
 * leaves the composition or the entity changes.
 */
@Composable
internal fun rememberPanelSoundPlayer(session: Session?, source: Entity?, name: String): XrSoundPlayer {
    val player = remember(session, source) {
        val spatial = session != null && source != null &&
            runCatching { SpatialCapability.SPATIAL_AUDIO in session.scene.spatialCapabilities }.getOrDefault(false)
        if (spatial) LoggedSoundPlayer(SpatialSoundPlayer(session!!, source!!), "spatial, from $name")
        else LoggedSoundPlayer(AudioTrackSoundPlayer(), "non-spatial")
    }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

/** [player], logging each sound with [how] it plays. */
private class LoggedSoundPlayer(private val player: XrSoundPlayer, private val how: String) : XrSoundPlayer {
    override fun play(sound: XrSound, volume: Float) {
        Log.i(SoundTag, "play ${sound.name.lowercase()} ($how)")
        player.play(sound, volume)
    }

    override fun release() = player.release()
}
