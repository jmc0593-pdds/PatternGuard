package com.patternguard.isolationforest

internal fun validateSamples(samples: List<DoubleArray>): Int {
    require(samples.isNotEmpty()) { "Training data must not be empty" }
    val dims = samples[0].size
    require(dims > 0) { "Samples must have at least one dimension" }
    samples.forEachIndexed { index, sample ->
        require(sample.size == dims) {
            "Inconsistent dimension at row $index: expected $dims, got ${sample.size}"
        }
        require(sample.all { it.isFinite() }) {
            "Non-finite value at row $index"
        }
    }
    return dims
}

internal fun validateQuery(sample: DoubleArray, dims: Int) {
    require(sample.size == dims) {
        "Query dimension mismatch: expected $dims, got ${sample.size}"
    }
    require(sample.all { it.isFinite() }) { "Query contains non-finite values" }
}
