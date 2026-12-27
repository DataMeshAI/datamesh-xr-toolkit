// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import androidx.xr.runtime.Session
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.PointSourceParams
import androidx.xr.scenecore.SpatialAudioTrackBuilder

/**
 * An [XrSoundPlayer] whose sounds come from [source], for example the panel the control is on, through SceneCore's
 * spatial audio (a point source on each sound's `AudioTrack`). Use it in a Jetpack XR session with spatial audio; where
 * the device cannot spatialise, the system plays the sound unspatialised. Your app depends on SceneCore to pass an
 * [Entity] and [Session].
 *
 * @param session the Jetpack XR session.
 * @param source the entity the sounds come from.
 * @param sampleRate the PCM sample rate, Hz.
 */
public class SpatialSoundPlayer(
    session: Session,
    source: Entity,
    sampleRate: Int = XrSoundSynth.DefaultSampleRate,
) : XrSoundPlayer by AudioTrackSoundPlayer(
    sampleRate,
    { builder -> SpatialAudioTrackBuilder.setPointSourceParams(session, builder, PointSourceParams(), source) },
)
