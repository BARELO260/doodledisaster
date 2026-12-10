package com.doodledisaster.core

/** Partida guardada en el historial (solo lo que ya se reveló: nunca contenido secreto en curso). */
data class GameRecord(
    val id: String,
    val timestamp: Long,
    val langTag: String,
    val players: List<String>,
    val rounds: List<List<RevealChain>>,
)

object GameRecordCodec {
    private const val VERSION = 1

    fun encode(r: GameRecord): String = Json.stringify(
        mapOf(
            "v" to VERSION, "id" to r.id, "ts" to r.timestamp, "lang" to r.langTag, "players" to r.players,
            "rounds" to r.rounds.map { chains ->
                chains.map { c ->
                    mapOf("i" to c.index, "o" to c.ownerName, "e" to c.entries.map { e ->
                        buildMap<String, Any?> {
                            put("s", e.step); put("t", e.type.name); put("a", e.authorName)
                            e.authorSeat?.let { put("q", it) }
                            e.text?.let { put("x", it) }
                            e.strokes?.let { put("d", StrokeCodec.toJsonValue(it)) }
                            if (e.skipped) put("k", true)
                        }
                    })
                }
            },
        )
    )

    fun decode(s: String): GameRecord {
        val m = Json.parse(s).asMap()
        require((m["v"] as Double).toInt() == VERSION) { "unsupported version" }
        return GameRecord(
            id = m["id"] as String, timestamp = (m["ts"] as Double).toLong(), langTag = m["lang"] as String,
            players = m["players"].asList().map { it as String },
            rounds = m["rounds"].asList().map { round ->
                round.asList().map { c ->
                    val cm = c.asMap()
                    RevealChain((cm["i"] as Double).toInt(), cm["o"] as String, cm["e"].asList().map { e ->
                        val em = e.asMap()
                        RevealEntry(
                            step = (em["s"] as Double).toInt(), type = StepKind.valueOf(em["t"] as String),
                            authorSeat = (em["q"] as Double?)?.toInt(), authorName = em["a"] as String,
                            text = em["x"] as String?, strokes = em["d"]?.let { StrokeCodec.fromJsonValue(it) },
                            skipped = em["k"] == true,
                        )
                    })
                }
            },
        )
    }
}
