package com.patternguard

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.patternguard.model.*
import com.patternguard.isolationforest.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ModelLifecycleTest {
    private fun artifact(): ModelArtifact {
        val config = IsolationForestConfig(numberOfTrees = 5, subsampleSize = 8)
        val forest = IsolationForest.fit(List(12) { row -> DoubleArray(17) { col -> (row + col).toDouble() } }, config)
        return ModelArtifact(forest.export(config), 0.5, "fpr_05", "2026-11-17T00:00:00Z", 12, 3)
    }

    private fun withStore(block: (ModelStore, File) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.cacheDir, "model-test-${System.nanoTime()}").apply { mkdirs() }
        try { block(ModelStore(directory), directory) } finally { directory.deleteRecursively() }
    }

    @Test fun savedModelRoundTripsAndCanBeReplaced() = withStore { store, _ ->
        assertNull(store.load())
        val original = artifact()
        store.swap(original)
        val restored = store.load()!!
        val probe = DoubleArray(17) { it.toDouble() }
        assertEquals(IsolationForest.restore(original.forest).anomalyScore(probe), IsolationForest.restore(restored.forest).anomalyScore(probe), 0.0)
        store.swap(original.copy(threshold = 0.7))
        assertEquals(0.7, store.load()!!.threshold, 0.0)
    }

    @Test fun firstAnomalyCallLoadsBaseline() = withStore { _, directory ->
        File(directory, ModelStore.FILE_NAME).writeText(artifact().copy(threshold = 1.0).toJson().toString())
        val scorer = Scorer(ModelStore(directory))
        assertEquals(false, scorer.isAnomaly(List(29) { 0.0 }))
        assertEquals(1.0, scorer.threshold()!!, 0.0)
    }

    @Test fun malformedAndIncompatibleArtifactsAreRejected() {
        val mutations: List<(org.json.JSONObject) -> Unit> = listOf(
            { it.put("format_version", 99) },
            { it.put("extraction_schema_version", "invalid") },
            { it.put("window_ms", 1) },
            { it.put("threshold", -0.1) },
            { it.put("threshold", 1.1) },
            { it.put("threshold", "NaN") },
            { it.put("threshold", "Infinity") },
            { it.put("operating_point", "unknown") },
            { it.put("calibration_vectors", -1) },
            { it.getJSONObject("model_input").getJSONArray("names").put(0, "wrong") },
            { it.getJSONArray("trees").getJSONObject(0).put("feature", 99) },
            { it.getJSONArray("trees").getJSONObject(0).put("size", 0) },
            { it.put("normalizer", -1.0) },
            { it.getJSONObject("config").put("numberOfTrees", 1) },
            { it.put("training_vectors", 0) },
            { it.put("trained_at", "invalid") },
            { it.getJSONObject("model_input").getJSONArray("indices").put(0, 0) },
            { it.getJSONArray("trees").getJSONObject(0).put("leafSize", 1).put("feature", 0) },
        )
        mutations.forEach { mutate ->
            val json = artifact().toJson()
            mutate(json)
            assertThrows(Exception::class.java) { ModelArtifact.fromJson(json) }
        }
    }

    @Test fun corruptFileIsPreservedAndInvalidationReloads() = withStore { store, directory ->
        val file = File(directory, ModelStore.FILE_NAME)
        file.writeText("not json")
        assertThrows(Exception::class.java) { store.load() }
        assertEquals("not json", file.readText())
        file.writeText(artifact().toJson().toString())
        val scorer = Scorer(store)
        val vector = List(29) { 0.0 }
        val score = scorer.score(vector)!!
        store.swap(artifact().copy(threshold = score))
        scorer.invalidate()
        assertEquals(false, scorer.isAnomaly(vector))
        store.swap(artifact().copy(threshold = Math.nextDown(score)))
        scorer.invalidate()
        assertEquals(true, scorer.isAnomaly(vector))
    }

    @Test fun interruptedWriteAndLegacyBackupRecoverPreviousModel() = withStore { store, directory ->
        store.swap(artifact())
        File(directory, "${ModelStore.FILE_NAME}.new").writeText("partial write")
        assertEquals(0.5, ModelStore(directory).load()!!.threshold, 0.0)
        val file = File(directory, ModelStore.FILE_NAME)
        assertTrue(file.renameTo(File(directory, "${ModelStore.FILE_NAME}.bak")))
        file.writeText("interrupted legacy replacement")
        assertEquals(0.5, ModelStore(directory).load()!!.threshold, 0.0)
    }

    @Test fun invalidReplacementPreservesPreviousBaseline() = withStore { store, _ ->
        store.swap(artifact())
        assertThrows(Exception::class.java) { store.swap(artifact().copy(threshold = Double.NaN)) }
        val valid = artifact()
        val root = valid.forest.trees.first() as ArtifactNode.Internal
        val inconsistent = valid.forest.copy(trees = listOf(root.copy(size = root.size + 1)) + valid.forest.trees.drop(1))
        assertThrows(IllegalArgumentException::class.java) { store.swap(valid.copy(forest = inconsistent)) }
        assertEquals(0.5, store.load()!!.threshold, 0.0)
    }
}
