package com.patternguard.model

import com.patternguard.extraction.GuardConfig
import com.patternguard.features.FeatureSchema
import com.patternguard.features.FeatureSet
import com.patternguard.isolationforest.ArtifactNode
import com.patternguard.isolationforest.ForestArtifact
import com.patternguard.isolationforest.IsolationForestConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON mapping for `filesDir/model/baseline.json` per
 * docs/architecture/android_app/model_lifecycle.md.
 *
 * The stored anomaly score is an Isolation Forest score in (0,1], higher =
 * more anomalous; it is NOT a probability that the current user is the owner.
 */
data class ModelArtifact(
    val forest: ForestArtifact,
    val threshold: Double,
    val operatingPoint: String,
    val trainedAtIso: String,
    val trainingVectors: Int,
    val calibrationVectors: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("format_version", FORMAT_VERSION)
        .put("extraction_schema_version", FeatureSchema.VERSION)
        .put("window_ms", WINDOW_MILLIS)
        .put("model_input", JSONObject()
            .put("feature_set", FEATURE_SET_NAME)
            .put("indices", JSONArray(MODEL_INDICES.toList()))
            .put("names", JSONArray(MODEL_INDICES.map { FeatureSchema.names[it] })))
        .put("config", JSONObject()
            .put("numberOfTrees", forest.config.numberOfTrees)
            .put("subsampleSize", forest.config.subsampleSize)
            .put("maxDepth", forest.config.maxDepth)
            .put("randomSeed", forest.config.randomSeed))
        .put("normalizer", forest.normalizer)
        .put("trees", JSONArray(forest.trees.map { nodeToJson(it) }))
        .put("threshold", threshold)
        .put("operating_point", operatingPoint)
        .put("trained_at", trainedAtIso)
        .put("training_vectors", trainingVectors)
        .put("calibration_vectors", calibrationVectors)

    companion object {
        const val FORMAT_VERSION = 1
        const val WINDOW_MILLIS = 30_000L
        const val FEATURE_SET_NAME = "motion_only"
        val MODEL_INDICES: IntArray get() = FeatureSchema.indices(FeatureSet.MOTION_ONLY)
        init {
            check(WINDOW_MILLIS * 1_000_000L == GuardConfig.WINDOW_NANOS) {
                "Artifact window_ms must match the capture window"
            }
        }

        fun fromJson(json: JSONObject): ModelArtifact {
            require(json.getInt("format_version") == FORMAT_VERSION) { "Unsupported format_version" }
            require(json.getString("extraction_schema_version") == FeatureSchema.VERSION) {
                "Schema mismatch: artifact expects a different extraction schema. Recalibrate."
            }
            require(json.getLong("window_ms") == WINDOW_MILLIS) { "Window duration mismatch" }
            val input = json.getJSONObject("model_input")
            require(input.getString("feature_set") == FEATURE_SET_NAME) { "Unexpected feature_set" }
            val indices = input.getJSONArray("indices").let { a -> IntArray(a.length()) { a.getInt(it) } }
            require(indices.contentEquals(MODEL_INDICES)) { "Model input indices mismatch" }
            val cfg = json.getJSONObject("config")
            val config = IsolationForestConfig(
                numberOfTrees = cfg.getInt("numberOfTrees"),
                subsampleSize = cfg.getInt("subsampleSize"),
                maxDepth = cfg.getInt("maxDepth"),
                randomSeed = cfg.getLong("randomSeed"),
            )
            val treesJson = json.getJSONArray("trees")
            val forest = ForestArtifact(
                dimensions = indices.size,
                normalizer = json.getDouble("normalizer"),
                config = config,
                trees = List(treesJson.length()) { nodeFromJson(treesJson.getJSONObject(it)) },
            )
            return ModelArtifact(
                forest = forest,
                threshold = json.getDouble("threshold"),
                operatingPoint = json.getString("operating_point"),
                trainedAtIso = json.getString("trained_at"),
                trainingVectors = json.getInt("training_vectors"),
                calibrationVectors = json.getInt("calibration_vectors"),
            )
        }

        private fun nodeToJson(node: ArtifactNode): JSONObject = when (node) {
            is ArtifactNode.Internal -> JSONObject()
                .put("feature", node.featureIndex)
                .put("split", node.splitValue)
                .put("size", node.size)
                .put("left", nodeToJson(node.left))
                .put("right", nodeToJson(node.right))
            is ArtifactNode.Leaf -> JSONObject().put("leafSize", node.size)
        }

        private fun nodeFromJson(json: JSONObject): ArtifactNode =
            if (json.has("leafSize")) {
                ArtifactNode.Leaf(size = json.getInt("leafSize"))
            } else {
                ArtifactNode.Internal(
                    featureIndex = json.getInt("feature"),
                    splitValue = json.getDouble("split"),
                    left = nodeFromJson(json.getJSONObject("left")),
                    right = nodeFromJson(json.getJSONObject("right")),
                    size = json.getInt("size"),
                )
            }
    }
}
