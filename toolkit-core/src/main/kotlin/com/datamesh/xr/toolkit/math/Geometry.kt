// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.math

import kotlin.math.sqrt

/*
 * Small, allocation-light vector maths for the pure parts of the toolkit (recognizers, solvers). It does not depend on
 * the Jetpack XR libraries, so everything built on it runs in plain JVM unit tests. Frames follow Android XR:
 * right-handed, metres, +Y up, -Z ahead.
 */

/**
 * A point or a direction, in metres.
 *
 * @property x the x component (right).
 * @property y the y component (up).
 * @property z the z component (toward the viewer; -Z is ahead).
 */
public data class Vec3(val x: Float, val y: Float, val z: Float) {
    /** The component-wise sum of this vector and [o]. */
    public operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)

    /** The component-wise difference of this vector and [o]. */
    public operator fun minus(o: Vec3): Vec3 = Vec3(x - o.x, y - o.y, z - o.z)

    /** This vector scaled by [s]. */
    public operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)

    /** This vector pointing the other way. */
    public operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)

    /** The dot product of this vector and [o]. */
    public infix fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    /** The cross product of this vector and [o] (right-handed). */
    public infix fun cross(o: Vec3): Vec3 = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    /** The Euclidean length. */
    public val length: Float get() = sqrt(this dot this)

    /** This direction at length 1. A (near) zero vector returns [ZERO]. */
    public fun normalized(): Vec3 = length.let { if (it < 1e-6f) ZERO else this * (1f / it) }

    /** The distance from this point to [o]. */
    public fun distanceTo(o: Vec3): Float {
        // Written out (no temporary vector); the same arithmetic as (this - o).length.
        val dx = x - o.x; val dy = y - o.y; val dz = z - o.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** Common constants. */
    public companion object {
        /** (0, 0, 0). */
        public val ZERO: Vec3 = Vec3(0f, 0f, 0f)

        /** World up, +Y. */
        public val UP: Vec3 = Vec3(0f, 1f, 0f)

        /** Ahead, -Z. */
        public val FORWARD: Vec3 = Vec3(0f, 0f, -1f)

        /** Right, +X. */
        public val RIGHT: Vec3 = Vec3(1f, 0f, 0f)
    }
}

/**
 * A unit rotation quaternion.
 *
 * @property x the x component of the vector part.
 * @property y the y component of the vector part.
 * @property z the z component of the vector part.
 * @property w the scalar part.
 */
public data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
    /** The rotation that applies [o] first and then this rotation. */
    public operator fun times(o: Quat): Quat = Quat(
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
        w * o.w - x * o.x - y * o.y - z * o.z,
    )

    /** The inverse rotation (the conjugate, as this is a unit quaternion). */
    public fun inverse(): Quat = Quat(-x, -y, -z, w)

    /** [v] turned by this rotation. */
    public fun rotate(v: Vec3): Vec3 = rotate(x, y, z, w, v.x, v.y, v.z, -0f, -0f, -0f)

    /** Constants and constructors. */
    public companion object {
        /** No rotation. */
        public val IDENTITY: Quat = Quat(0f, 0f, 0f, 1f)

        /** A turn of [radians] about [axis] (normalised here). */
        public fun axisAngle(axis: Vec3, radians: Float): Quat {
            val a = axis.normalized(); val s = kotlin.math.sin(radians / 2); val c = kotlin.math.cos(radians / 2)
            return Quat(a.x * s, a.y * s, a.z * s, c)
        }

        /**
         * The rotation whose -Z points along [forward] and whose +Y is as close to [up] as it can be: a camera's
         * "look rotation" in Android XR's convention.
         */
        public fun lookRotation(forward: Vec3, up: Vec3 = Vec3.UP): Quat {
            val f = forward.normalized()
            val zAxis = -f
            var xAxis = (up cross zAxis).normalized()
            if (xAxis == Vec3.ZERO) xAxis = (Vec3.RIGHT cross zAxis).normalized().let { if (it == Vec3.ZERO) Vec3.RIGHT else it }
            val yAxis = zAxis cross xAxis
            return fromAxes(xAxis, yAxis, zAxis)
        }

        /** The rotation taking the unit axes to [xAxis], [yAxis] and [zAxis] (orthonormal, right-handed). */
        public fun fromAxes(xAxis: Vec3, yAxis: Vec3, zAxis: Vec3): Quat {
            val m00 = xAxis.x; val m01 = yAxis.x; val m02 = zAxis.x
            val m10 = xAxis.y; val m11 = yAxis.y; val m12 = zAxis.y
            val m20 = xAxis.z; val m21 = yAxis.z; val m22 = zAxis.z
            val trace = m00 + m11 + m22
            return if (trace > 0f) {
                val s = sqrt(trace + 1f) * 2f
                Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s)
            } else if (m00 > m11 && m00 > m22) {
                val s = sqrt(1f + m00 - m11 - m22) * 2f
                Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
            } else if (m11 > m22) {
                val s = sqrt(1f + m11 - m00 - m22) * 2f
                Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s)
            } else {
                val s = sqrt(1f + m22 - m00 - m11) * 2f
                Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s)
            }
        }
    }
}

/**
 * (vx, vy, vz) turned by the quaternion (qx, qy, qz, qw), plus (ox, oy, oz): `v' = v + w t + q × t` with
 * `t = 2 (q × v)`, written out so that it allocates only the result. The operations are those of the vector form, in
 * the same order, so the results are the same to the bit. Pass -0 for no offset: -0 + a is a for every a.
 */
@Suppress("NOTHING_TO_INLINE")
private inline fun rotate(
    qx: Float, qy: Float, qz: Float, qw: Float, vx: Float, vy: Float, vz: Float, ox: Float, oy: Float, oz: Float,
): Vec3 {
    val tx = (qy * vz - qz * vy) * 2f
    val ty = (qz * vx - qx * vz) * 2f
    val tz = (qx * vy - qy * vx) * 2f
    val rx = vx + tx * qw + (qy * tz - qz * ty)
    val ry = vy + ty * qw + (qz * tx - qx * tz)
    val rz = vz + tz * qw + (qx * ty - qy * tx)
    return Vec3(ox + rx, oy + ry, oz + rz)
}

/** [v] turned by the inverse of [this] rotation: `inverse().rotate(v)` without the temporary quaternion, same result. */
internal fun Quat.inverseRotate(v: Vec3): Vec3 = rotate(-x, -y, -z, w, v.x, v.y, v.z, -0f, -0f, -0f)

/**
 * A position and a rotation: the pose of a hand joint, the head or a panel in some parent frame.
 *
 * @property position where the local origin is, in the parent frame.
 * @property rotation how the local axes are turned relative to the parent's.
 */
public data class Pose3(val position: Vec3 = Vec3.ZERO, val rotation: Quat = Quat.IDENTITY) {
    /** A point given in this pose's local frame, expressed in the parent frame. */
    public fun transformPoint(local: Vec3): Vec3 =
        rotate(rotation.x, rotation.y, rotation.z, rotation.w, local.x, local.y, local.z, position.x, position.y, position.z)

    /** A point of the parent frame, expressed in this pose's local frame. */
    public fun inverseTransformPoint(p: Vec3): Vec3 = rotate(
        -rotation.x, -rotation.y, -rotation.z, rotation.w, p.x - position.x, p.y - position.y, p.z - position.z, -0f, -0f, -0f,
    )

    /** [child] (given in this pose's frame) expressed in the parent frame. */
    public fun compose(child: Pose3): Pose3 = Pose3(transformPoint(child.position), rotation * child.rotation)

    /** The pose that undoes this one. */
    public fun inverse(): Pose3 { val r = rotation.inverse(); return Pose3(r.rotate(-position), r) }

    /** The local -Z axis in the parent frame (where this pose looks). */
    public val forward: Vec3 get() = rotation.rotate(Vec3.FORWARD)

    /** The local +Y axis in the parent frame. */
    public val up: Vec3 get() = rotation.rotate(Vec3.UP)

    /** The local +X axis in the parent frame. */
    public val right: Vec3 get() = rotation.rotate(Vec3.RIGHT)
}

/**
 * A ray: a start point and a direction, in some frame (usually ActivitySpace). Used by far pointing (a hand ray) and
 * placement (tap to place).
 *
 * @property origin where the ray starts.
 * @property direction where it points; unit length when built with [of].
 */
public data class Ray3(val origin: Vec3, val direction: Vec3) {
    /** The point [t] along the ray (metres when [direction] is unit length). */
    public fun at(t: Float): Vec3 = origin + direction * t

    /**
     * The distance along the ray to the plane through [point] with normal [normal], or null when the ray runs parallel
     * to the plane or the plane is behind the origin. Either side of the plane counts.
     */
    public fun intersectPlane(point: Vec3, normal: Vec3): Float? {
        val denom = direction dot normal
        if (kotlin.math.abs(denom) < 1e-6f) return null
        val t = ((point - origin) dot normal) / denom
        return t.takeIf { it >= 0f }
    }

    /** This ray expressed in the local frame of [pose] (for example a panel's), from the parent frame. */
    public fun toLocal(pose: Pose3): Ray3 =
        Ray3(pose.inverseTransformPoint(origin), pose.rotation.inverse().rotate(direction))

    /** Construction helpers. */
    public companion object {
        /** A ray from [origin] along [direction], normalised. */
        public fun of(origin: Vec3, direction: Vec3): Ray3 = Ray3(origin, direction.normalized())
    }
}
