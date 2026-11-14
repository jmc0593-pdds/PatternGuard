package com.patternguard.model

import org.json.JSONObject
import java.io.File

/**
 * Atomic persistence of the trained baseline model at
 * `filesDir/model/baseline.json`. A failed write must leave the previous
 * model intact (write tmp, fsync, rename).
 */
class ModelStore(private val directory: File) {
    private val file = File(directory, FILE_NAME)
    private val tmp = File(directory, "$FILE_NAME.tmp")

    fun load(): ModelArtifact? {
        if (!file.isFile) return null
        return ModelArtifact.fromJson(JSONObject(file.readText()))
    }

    @Synchronized
    fun swap(artifact: ModelArtifact) {
        directory.mkdirs()
        tmp.writeText(artifact.toJson().toString())
        tmp.outputStream().fd.sync()
        check(tmp.renameTo(file) || run { file.delete(); tmp.renameTo(file) }) {
            "Could not move the new model into place"
        }
    }

    @Synchronized
    fun reset() {
        tmp.delete()
        file.delete()
    }

    companion object {
        const val FILE_NAME = "baseline.json"
    }
}
