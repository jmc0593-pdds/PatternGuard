package com.patternguard.isolationforest

import kotlin.math.ln
import kotlin.math.log2

/**
 * Average path length of an unsuccessful BST search over `n` points, used to
 * normalize isolation path lengths. Returns 0 for n <= 1.
 */
internal fun averagePathLength(n: Int): Double {
    if (n <= 1) return 0.0
    if (n == 2) return 1.0
    return 2.0 * harmonic(n - 1) - 2.0 * (n - 1) / n
}

// Euler-Mascheroni approximation identical to scikit-learn's _average_path_length.
private fun harmonic(n: Int): Double = ln(n.toDouble()) + 0.5772156649

internal fun ceilLog2(n: Int): Double = log2(n.toDouble()).let { kotlin.math.ceil(it) }
