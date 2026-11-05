package com.patternguard.isolationforest

import kotlin.random.Random

/**
 * A single random isolation tree. Built over the row indices of a subsample;
 * nodes stop splitting at [maxDepth], at a single point, or when the
 * subsample is constant in every dimension.
 */
internal class IsolationTree(val root: IsolationNode) {

    fun pathLength(sample: DoubleArray): Double {
        var depth = 0
        var node = root
        while (node is IsolationNode.Internal) {
            node = if (sample[node.featureIndex] < node.splitValue) node.left else node.right
            depth++
        }
        return depth + averagePathLength(node.size)
    }

    companion object {
        fun build(
            data: List<DoubleArray>,
            indices: IntArray,
            maxDepth: Int,
            random: Random,
        ): IsolationTree = IsolationTree(grow(data, indices, depth = 0, maxDepth, random))

        private fun grow(
            data: List<DoubleArray>,
            indices: IntArray,
            depth: Int,
            maxDepth: Int,
            random: Random,
        ): IsolationNode {
            if (depth >= maxDepth || indices.size <= 1) {
                return IsolationNode.Leaf(indices.size)
            }
            val dims = data[0].size
            var min = data[indices[0]].copyOf()
            var max = min.copyOf()
            for (k in 1 until indices.size) {
                val row = data[indices[k]]
                for (d in 0 until dims) {
                    if (row[d] < min[d]) min[d] = row[d]
                    if (row[d] > max[d]) max[d] = row[d]
                }
            }
            val splittable = (0 until dims).filter { min[it] < max[it] }
            if (splittable.isEmpty()) {
                return IsolationNode.Leaf(indices.size)
            }
            val feature = splittable[random.nextInt(splittable.size)]
            val split = min[feature] + random.nextDouble() * (max[feature] - min[feature])
            val left = indices.filter { data[it][feature] < split }.toIntArray()
            val right = indices.filter { data[it][feature] >= split }.toIntArray()
            return IsolationNode.Internal(
                featureIndex = feature,
                splitValue = split,
                left = grow(data, left, depth + 1, maxDepth, random),
                right = grow(data, right, depth + 1, maxDepth, random),
                size = indices.size,
            )
        }
    }
}
