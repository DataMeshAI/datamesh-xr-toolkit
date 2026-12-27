// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs

/**
 * The text form of [HandRecording] (version 1). Header line:
 *
 *     {"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw"}
 *
 * then one line per frame:
 *
 *     {"t":33,"head":[x,y,z,qx,qy,qz,qw],"left":{"tracked":true,"joints":[[x,y,z,qx,qy,qz,qw],...]},"right":null}
 *
 * A pose is 7 numbers: position in millimetres (1 decimal) and the rotation quaternion x, y, z, w (4 decimals).
 * `joints` has the 26 joints in [HandJoint] order, `null` for a joint not reported, or is empty when the hand reports
 * none. `head`, `left` and `right` are `null` when absent.
 */
internal object HandRecordingFormat {
    private val joints = HandJoint.entries

    fun header(): String =
        """{"format":"${HandRecording.FORMAT_NAME}","version":${HandRecording.FORMAT_VERSION},"position":"mm","rotation":"xyzw"}"""

    fun checkHeader(line: String) {
        val h = MiniJson.parse(line) as? Map<*, *> ?: throw IllegalArgumentException("header is not an object")
        require(h["format"] == HandRecording.FORMAT_NAME) { "not a hand recording (format ${h["format"]})" }
        val version = (h["version"] as? Double)?.toInt() ?: throw IllegalArgumentException("header has no version")
        require(version in 1..HandRecording.FORMAT_VERSION) {
            "format version $version is newer than this reader (${HandRecording.FORMAT_VERSION})"
        }
    }

    fun frameLine(f: HandsFrame): String = buildString {
        append("{\"t\":").append(f.timeMs)
        append(",\"head\":"); pose(f.head)
        append(",\"left\":"); hand(f.left)
        append(",\"right\":"); hand(f.right)
        append('}')
    }

    private fun StringBuilder.hand(h: HandFrame?) {
        if (h == null) { append("null"); return }
        append("{\"tracked\":").append(h.tracked).append(",\"joints\":[")
        if (h.joints.isNotEmpty()) {
            joints.forEachIndexed { k, j -> if (k > 0) append(','); pose(h.joints[j]) }
        }
        append("]}")
    }

    private fun StringBuilder.pose(p: Pose3?) {
        if (p == null) { append("null"); return }
        append('[')
        num(p.position.x * 1000f, 1); append(','); num(p.position.y * 1000f, 1); append(','); num(p.position.z * 1000f, 1)
        append(','); num(p.rotation.x, 4); append(','); num(p.rotation.y, 4); append(','); num(p.rotation.z, 4)
        append(','); num(p.rotation.w, 4)
        append(']')
    }

    /** [v] rounded to [decimals], without trailing zeros and independent of the default locale. */
    private fun StringBuilder.num(v: Float, decimals: Int) {
        require(v.isFinite()) { "a pose holds a non-finite number ($v)" }
        var scale = 1L
        repeat(decimals) { scale *= 10 }
        val r = Math.round(v.toDouble() * scale)
        if (r < 0) append('-')
        val a = abs(r)
        append(a / scale)
        var frac = a % scale
        if (frac == 0L) return
        var digits = decimals
        while (frac % 10 == 0L) { frac /= 10; digits-- }
        append('.').append(frac.toString().padStart(digits, '0'))
    }

    fun parseFrame(line: String): HandsFrame {
        val o = MiniJson.parse(line) as? Map<*, *> ?: throw IllegalArgumentException("frame is not an object")
        val t = (o["t"] as? Double) ?: throw IllegalArgumentException("frame has no time \"t\"")
        return HandsFrame(
            left = parseHand(o["left"], HandSide.LEFT),
            right = parseHand(o["right"], HandSide.RIGHT),
            head = parsePose(o["head"], "head"),
            timeMs = t.toLong(),
        )
    }

    private fun parseHand(v: Any?, side: HandSide): HandFrame? {
        if (v == null) return null
        val o = v as? Map<*, *> ?: throw IllegalArgumentException("${side.name.lowercase()} is not an object")
        val tracked = o["tracked"] as? Boolean ?: throw IllegalArgumentException("${side.name.lowercase()} has no \"tracked\"")
        val list = (o["joints"] ?: emptyList<Any?>()) as? List<*>
            ?: throw IllegalArgumentException("${side.name.lowercase()} joints is not an array")
        require(list.isEmpty() || list.size == joints.size) { "${side.name.lowercase()} has ${list.size} joints, not ${joints.size}" }
        val map = LinkedHashMap<HandJoint, Pose3>()
        list.forEachIndexed { k, p -> parsePose(p, joints[k].name)?.let { map[joints[k]] = it } }
        return HandFrame(side, tracked, map)
    }

    private fun parsePose(v: Any?, what: String): Pose3? {
        if (v == null) return null
        val a = v as? List<*> ?: throw IllegalArgumentException("$what is not an array")
        require(a.size == 7) { "$what has ${a.size} numbers, not 7" }
        val n = a.map { (it as? Double)?.toFloat() ?: throw IllegalArgumentException("$what holds a non-number") }
        return Pose3(Vec3(n[0] / 1000f, n[1] / 1000f, n[2] / 1000f), Quat(n[3], n[4], n[5], n[6]))
    }
}
