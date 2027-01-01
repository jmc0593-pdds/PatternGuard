package com.patternguard

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.patternguard.model.*
import com.patternguard.isolationforest.*
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.io.File

class ModelLifecycleTest {
    private fun artifact(): ModelArtifact {
        val config = IsolationForestConfig(numberOfTrees = 5, subsampleSize = 8)
        val dimensions = com.patternguard.features.FeatureSchema.indices(ModelConfig.featureSet).size
        val forest = IsolationForest.fit(List(12) { row -> DoubleArray(dimensions) { col -> (row + col).toDouble() } }, config)
        return ModelArtifact(forest.export(config), 0.5, "fpr_05", "2026-11-17T00:00:00Z", 12, 3)
    }

    private fun withStore(block: (ModelStore, File) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.cacheDir, "model-test-${System.nanoTime()}").apply { mkdirs() }
        try { block(ModelStore(directory), directory) } finally { directory.deleteRecursively() }
    }

    @Test fun versionTwoDatabaseMigratesWithoutChangingHistoricalVectors() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test-${System.nanoTime()}"
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        val assets = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
        val schema = JSONObject(assets.open("com.patternguard.data.PatternGuardDatabase/2.json")
            .bufferedReader().use { it.readText() }).getJSONObject("database")
        try {
            android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                    val indices = entity.optJSONArray("indices") ?: org.json.JSONArray()
                    for (i in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
                db.execSQL("INSERT INTO feature_vector VALUES (1, 'synthetic', 0, 30000000000, '1.1.0', ?, 10, 10, 'accel,gyro', 'synthetic', 1800000000000)",
                    arrayOf(List(29) { it.toDouble() }.joinToString(",")))
                db.version = 2
            }
            val room = androidx.room.Room.databaseBuilder(context, com.patternguard.data.PatternGuardDatabase::class.java, name)
                .addMigrations(com.patternguard.data.MIGRATION_2_3, com.patternguard.data.MIGRATION_3_4, com.patternguard.data.MIGRATION_4_5).build()
            try {
                val vector = room.captureDao().vectorsSince(0, "1.1.0").single()
                assertEquals(1L, vector.id)
                assertEquals(List(29) { it.toDouble() }, vector.values)
                assertEquals(1_800_000_000_000L, vector.persistedAtMillis)
                assertNull(vector.ownerLabel)
            } finally { room.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun recoveredDatasetAcceptanceUsesOnlyTheExplicitEmulatorCopy() = kotlinx.coroutines.runBlocking {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.getString("recoveredDataset") == "true")
        check(android.os.Build.HARDWARE in listOf("ranchu", "goldfish")) { "Acceptance is emulator-only" }
        val context = ApplicationProvider.getApplicationContext<PatternGuardApplication>()
        val container = context.container
        container.ready.await()
        assertEquals(com.patternguard.enrollment.EnrollmentManager.State.ACTIVE, container.enrollment.state.value)
        assertEquals(args.getString("expectedStart")!!.toLong(), container.enrollment.enrollmentStartedAtMillis)
        assertFalse(container.retrain.isEnabled)
        val before = container.repository.vectorsSince(0)
        assertEquals(args.getString("expectedVectors")!!.toInt(), before.size)
        val artifact = container.modelStore.load()!!
        val probe = List(com.patternguard.features.FeatureSchema.VECTOR_LENGTH) { it / 10.0 }
        val first = Scorer(ModelStore(File(context.filesDir, "model"))).evaluate(probe)!!
        val second = Scorer(ModelStore(File(context.filesDir, "model"))).evaluate(probe)!!
        assertEquals(first, second)
        val synthetic = before.first().copy(id = 0, sessionId = "recovery-acceptance-synthetic",
            windowStartNanos = 0, windowEndNanos = 30_000_000_000L, values = probe,
            persistedAtMillis = System.currentTimeMillis())
        assertTrue(container.enrollment.scoreWindow(synthetic))
        assertEquals(before, container.repository.vectorsSince(0))
        val summary = JSONObject()
            .put("vectors", before.size)
            .put("originalStartMillis", container.enrollment.enrollmentStartedAtMillis)
            .put("trainingVectors", artifact.trainingVectors)
            .put("calibrationVectors", artifact.calibrationVectors)
            .put("threshold", artifact.threshold)
            .put("syntheticProbeScore", first.score)
            .put("retrainingEnabled", container.retrain.isEnabled)
            .put("state", container.enrollment.state.value.name)
        File(context.filesDir, "recovery-acceptance.json").writeText(summary.toString(2))
    }

    @Test fun savedModelRoundTripsAndCanBeReplaced() = withStore { store, _ ->
        assertNull(store.load())
        val original = artifact()
        store.swap(original)
        val restored = store.load()!!
        val probe = DoubleArray(original.forest.let { com.patternguard.features.FeatureSchema.indices(ModelConfig.featureSet).size }) { it.toDouble() }
        assertEquals(IsolationForest.restore(original.forest).anomalyScore(probe), IsolationForest.restore(restored.forest).anomalyScore(probe), 0.0)
        store.swap(original.copy(threshold = 0.7))
        assertEquals(0.7, store.load()!!.threshold, 0.0)
    }

    @Test fun firstAnomalyCallLoadsBaseline() = withStore { _, directory ->
        File(directory, ModelStore.FILE_NAME).writeText(artifact().copy(threshold = 1.0).toJson().toString())
        val scorer = Scorer(ModelStore(directory))
        assertEquals(false, scorer.isAnomaly(List(com.patternguard.features.FeatureSchema.VECTOR_LENGTH) { 0.0 }))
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
            { it.getJSONObject("model_input").getJSONArray("indices").put(0, 99) },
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
        val vector = List(com.patternguard.features.FeatureSchema.VECTOR_LENGTH) { 0.0 }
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
