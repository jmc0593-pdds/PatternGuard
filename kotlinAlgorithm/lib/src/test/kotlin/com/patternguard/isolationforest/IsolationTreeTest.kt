package com.patternguard.isolationforest

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IsolationTreeTest {

    // Fixed fixture tree:
    //         [feature 0 < 1.5]            size 4
    //         /            \
    //   Leaf(1)      [feature 1 < 2.5]     size 3
    //                /          \
    //            Leaf(2)      Leaf(1)
    private fun fixtureTree() = IsolationTree(
        IsolationNode.Internal(
            featureIndex = 0,
            splitValue = 1.5,
            left = IsolationNode.Leaf(1),
            right = IsolationNode.Internal(
                featureIndex = 1,
                splitValue = 2.5,
                left = IsolationNode.Leaf(2),
                right = IsolationNode.Leaf(1),
                size = 3,
            ),
            size = 4,
        )
    )

    @Test
    fun fixedTreeProducesExactPathLengths() {
        val tree = fixtureTree()
        // Routes left at root: depth 1 + c(1) = 1 + 0 = 1
        assertEquals(1.0, tree.pathLength(doubleArrayOf(0.0, 0.0)))
        // Right, then left: depth 2 + c(2) = 2 + 1 = 3
        assertEquals(3.0, tree.pathLength(doubleArrayOf(2.0, 1.0)))
        // Right, then right: depth 2 + c(1) = 2
        assertEquals(2.0, tree.pathLength(doubleArrayOf(2.0, 5.0)))
        // Boundary value goes right (< is strict)
        assertEquals(3.0, tree.pathLength(doubleArrayOf(1.5, 1.0)))
    }

    @Test
    fun constantDatasetProducesImmediateLeaf() {
        val data = List(5) { doubleArrayOf(3.0, -1.0) }
        val tree = IsolationTree.build(data, intArrayOf(0, 1, 2, 3, 4), maxDepth = 8, random = Random(0))
        assertTrue(tree.root is IsolationNode.Leaf)
        assertEquals(5, tree.root.size)
    }

    @Test
    fun maxDepthStopsSplittingEarly() {
        val data = listOf(
            doubleArrayOf(0.0), doubleArrayOf(1.0), doubleArrayOf(2.0),
            doubleArrayOf(3.0), doubleArrayOf(4.0), doubleArrayOf(5.0),
        )
        val tree = IsolationTree.build(data, intArrayOf(0, 1, 2, 3, 4, 5), maxDepth = 0, random = Random(0))
        assertTrue(tree.root is IsolationNode.Leaf)
        assertEquals(6, tree.root.size)
        assertEquals(averagePathLength(6), tree.pathLength(doubleArrayOf(0.0)))
    }

    @Test
    fun builtTreeIsDeterministicForSameSeed() {
        val data = List(30) { doubleArrayOf(it.toDouble(), (it % 7).toDouble()) }
        val indices = IntArray(30) { it }
        val a = IsolationTree.build(data, indices, maxDepth = 8, random = Random(7))
        val b = IsolationTree.build(data, indices, maxDepth = 8, random = Random(7))
        val probe = doubleArrayOf(2.5, 3.0)
        assertEquals(a.pathLength(probe), b.pathLength(probe))
        assertEquals(a.root, b.root)
    }
}
