package com.doodledisaster.app.data

import android.content.Context
import com.doodledisaster.core.GameRecord
import com.doodledisaster.core.GameRecordCodec
import java.io.File

/** Historial en archivos JSON dentro del almacenamiento privado de la app (no requiere permisos). */
class HistoryStore(context: Context, private val max: Int = 30) {
    private val dir = File(context.filesDir, "history").apply { mkdirs() }

    private fun file(id: String) = File(dir, "${id.filter { it.isLetterOrDigit() || it == '-' }}.json")

    @Synchronized
    fun save(r: GameRecord) {
        val tmp = File(dir, "${r.id}.tmp")
        tmp.writeText(GameRecordCodec.encode(r))
        if (!tmp.renameTo(file(r.id))) { file(r.id).writeText(tmp.readText()); tmp.delete() }
        prune()
    }

    @Synchronized
    fun list(): List<GameRecord> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { runCatching { GameRecordCodec.decode(it.readText()) }.getOrNull() }
            .sortedByDescending { it.timestamp }

    @Synchronized
    fun get(id: String): GameRecord? = runCatching { GameRecordCodec.decode(file(id).readText()) }.getOrNull()

    @Synchronized
    fun delete(id: String) { file(id).delete() }

    private fun prune() {
        val all = (dir.listFiles { f -> f.name.endsWith(".json") } ?: return).sortedByDescending { it.lastModified() }
        all.drop(max).forEach { it.delete() }
    }
}
