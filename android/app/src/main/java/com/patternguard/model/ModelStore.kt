package com.patternguard.model

import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Atomic persistence of the trained baseline model at
 * `filesDir/model/baseline.json`. A failed write must leave the previous
 * model intact (write tmp, fsync, rename).
 */
class ModelStore(private val directory: File) {
    private val file = File(directory, FILE_NAME)
    private val atomic = AtomicFile(file)
    private val legacyTmp = File(directory, "$FILE_NAME.tmp")

    @Synchronized
    fun load(): ModelArtifact? {
        val input = try { atomic.openRead() } catch (error: FileNotFoundException) {
            if (file.exists() || File(directory, "$FILE_NAME.bak").exists()) throw error
            return null
        }
        return input.use { ModelArtifact.fromJson(JSONObject(it.bufferedReader(Charsets.UTF_8).readText())) }
    }

    @Synchronized
    fun swap(artifact: ModelArtifact) {
        artifact.validate()
        val bytes = artifact.toJson().toString().toByteArray(Charsets.UTF_8)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            output.flush()
            output.fd.sync()
            atomic.finishWrite(output)
        } catch (error: Throwable) {
            atomic.failWrite(output)
            throw error
        }
        if (!file.readBytes().contentEquals(bytes)) throw IOException("Could not publish the new model")
    }

    @Synchronized
    fun preserveRecoveryEvidence() {
        val sources = listOf(file, File(directory, "$FILE_NAME.bak"),
            File(directory, "$FILE_NAME.new"), legacyTmp).filter { it.isFile }
        if (sources.isEmpty()) return
        val evidence = File(directory, "recovery-evidence-${System.nanoTime()}")
        check(evidence.mkdirs()) { "Could not preserve the previous model" }
        sources.forEach { source ->
            val bytes = source.readBytes()
            val copy = File(evidence, source.name)
            copy.outputStream().use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            check(copy.readBytes().contentEquals(bytes)) { "Could not verify model evidence" }
        }
    }

    @Synchronized
    fun reset() {
        atomic.delete()
        legacyTmp.delete()
        check(!file.exists() && !legacyTmp.exists() && !File(directory, "$FILE_NAME.bak").exists() &&
            !File(directory, "$FILE_NAME.new").exists()) { "Could not remove the model" }
    }

    companion object {
        const val FILE_NAME = "baseline.json"
    }
}
