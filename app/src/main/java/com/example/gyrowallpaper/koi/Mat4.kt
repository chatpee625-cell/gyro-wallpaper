package com.example.gyrowallpaper.koi

import kotlin.math.cos
import kotlin.math.sin

/** 4x4 行列（OpenGL と同じ列優先）。Android に依存しない。 */
internal object Mat4 {
    fun identity() = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0 until 4) for (row in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + row] * b[c * 4 + k]
            r[c * 4 + row] = s
        }
        return r
    }

    fun mul(vararg ms: FloatArray): FloatArray = ms.reduce { acc, m -> mul(acc, m) }

    fun translate(x: Float, y: Float, z: Float) = identity().also { it[12] = x; it[13] = y; it[14] = z }

    fun scale(x: Float, y: Float = x, z: Float = x) = identity().also { it[0] = x; it[5] = y; it[10] = z }

    fun rotX(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return identity().also { it[5] = c; it[6] = s; it[9] = -s; it[10] = c }
    }

    fun rotY(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return identity().also { it[0] = c; it[2] = -s; it[8] = s; it[10] = c }
    }

    fun rotZ(a: Float): FloatArray {
        val c = cos(a); val s = sin(a)
        return identity().also { it[0] = c; it[1] = s; it[4] = -s; it[5] = c }
    }

    fun frustum(l: Float, r: Float, b: Float, t: Float, n: Float, f: Float) = FloatArray(16).also {
        it[0] = 2f * n / (r - l)
        it[5] = 2f * n / (t - b)
        it[8] = (r + l) / (r - l)
        it[9] = (t + b) / (t - b)
        it[10] = -(f + n) / (f - n)
        it[11] = -1f
        it[14] = -2f * f * n / (f - n)
    }

    /** 列ベクトルで直接組み立てる（任意の軸を持つ円柱など） */
    fun fromColumns(c0: FloatArray, c1: FloatArray, c2: FloatArray, origin: FloatArray) = floatArrayOf(
        c0[0], c0[1], c0[2], 0f,
        c1[0], c1[1], c1[2], 0f,
        c2[0], c2[1], c2[2], 0f,
        origin[0], origin[1], origin[2], 1f,
    )
}
