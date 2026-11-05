package com.patternguard.isolationforest

internal sealed interface IsolationNode {
    val size: Int

    data class Internal(
        val featureIndex: Int,
        val splitValue: Double,
        val left: IsolationNode,
        val right: IsolationNode,
        override val size: Int,
    ) : IsolationNode

    data class Leaf(override val size: Int) : IsolationNode
}
