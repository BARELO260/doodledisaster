package com.doodledisaster.core.online

import com.doodledisaster.core.*

data class OnlinePlayer(
    val id: String, val name: String, val avatar: Int,
    val connected: Boolean, val gone: Boolean, val isHost: Boolean, val submitted: Boolean,
)

data class OnlineSettings(
    val maxPlayers: Int, val turnSeconds: Int, val rounds: Int,
    /** "mixed" | "easy" | "medium" | "hard" */
    val difficulty: String, val categories: List<String>, val turnPairs: Int, val lang: String,
)

data class OnlineSource(val type: StepKind, val text: String?, val strokes: List<Stroke>?, val skipped: Boolean)

data class OnlineTurn(
    val round: Int, val rounds: Int, val step: Int, val steps: Int, val kind: StepKind,
    val totalMs: Long, val remainingMsAtReceive: Long,
    /** Reloj local (nanoTime) al recibir el estado: el tiempo restante se calcula sin depender del reloj del servidor. */
    val receivedAtNanos: Long,
    val submitted: Boolean, val source: OnlineSource,
) {
    fun remainingMs(nowNanos: Long): Long =
        (remainingMsAtReceive - (nowNanos - receivedAtNanos) / 1_000_000).coerceAtLeast(0)
}

data class OnlineReveal(val revealed: Int, val isLastRound: Boolean, val chains: List<RevealChain>) {
    val totalEntries: Int get() = chains.sumOf { it.entries.size }
}

data class OnlineYou(val id: String, val seat: Int?, val isHost: Boolean)

data class OnlineState(
    val code: String,
    /** "lobby" | "turn" | "reveal" | "finished" */
    val phase: String,
    val hostId: String,
    val you: OnlineYou,
    val settings: OnlineSettings,
    val players: List<OnlinePlayer>,
    val turn: OnlineTurn?,
    val reveal: OnlineReveal?,
    val gameRound: Int?, val gameRounds: Int?, val aborted: Boolean,
)

object OnlineProtocol {
    fun parseState(m: Map<String, Any?>, nowNanos: Long): OnlineState {
        val you = m["you"].asMap()
        val s = m["settings"].asMap()
        val game = m["game"]?.asMap()
        return OnlineState(
            code = m["code"] as String, phase = m["phase"] as String, hostId = m["hostId"] as String,
            you = OnlineYou(you["id"] as String, (you["seat"] as Double?)?.toInt(), you["isHost"] == true),
            settings = OnlineSettings(
                (s["maxPlayers"] as Double).toInt(), (s["turnSeconds"] as Double).toInt(), (s["rounds"] as Double).toInt(),
                s["difficulty"] as String, s["categories"].asList().map { it as String }, (s["turnPairs"] as Double).toInt(), s["lang"] as String,
            ),
            players = m["players"].asList().map {
                val p = it.asMap()
                OnlinePlayer(p["id"] as String, p["name"] as String, (p["avatar"] as Double).toInt(),
                    p["connected"] == true, p["gone"] == true, p["isHost"] == true, p["submitted"] == true)
            },
            turn = m["turn"]?.asMap()?.let { parseTurn(it, nowNanos) },
            reveal = m["reveal"]?.asMap()?.let { parseReveal(it) },
            gameRound = (game?.get("round") as Double?)?.toInt(), gameRounds = (game?.get("rounds") as Double?)?.toInt(),
            aborted = game?.get("aborted") == true,
        )
    }

    private fun kind(s: String) = when (s) {
        "phrase" -> StepKind.PHRASE; "draw" -> StepKind.DRAW; "guess" -> StepKind.GUESS
        else -> throw IllegalArgumentException("bad kind $s")
    }

    private fun parseTurn(t: Map<String, Any?>, now: Long): OnlineTurn {
        val src = t["source"].asMap()
        return OnlineTurn(
            round = (t["round"] as Double).toInt(), rounds = (t["rounds"] as Double).toInt(),
            step = (t["step"] as Double).toInt(), steps = (t["steps"] as Double).toInt(), kind = kind(t["kind"] as String),
            totalMs = (t["totalMs"] as Double).toLong(), remainingMsAtReceive = (t["remainingMs"] as Double).toLong(),
            receivedAtNanos = now, submitted = t["submitted"] == true,
            source = OnlineSource(kind(src["type"] as String), src["text"] as String?, src["strokes"]?.let { StrokeCodec.fromJsonValue(it) }, src["skipped"] == true),
        )
    }

    private fun parseReveal(r: Map<String, Any?>): OnlineReveal {
        val chains = r["chains"].asList().map { c ->
            val cm = c.asMap()
            val entries = cm["entries"].asList().map { e ->
                val em = e.asMap(); val author = em["author"].asMap()
                RevealEntry(
                    step = (em["step"] as Double).toInt(), type = kind(em["type"] as String), authorSeat = null,
                    authorName = author["name"] as String, text = em["text"] as String?,
                    strokes = em["strokes"]?.let { StrokeCodec.fromJsonValue(it) }, skipped = em["skipped"] == true,
                    authorId = author["id"] as String?,
                )
            }
            // La frase original la "recibió" el dueño de la cadena: su autor en la entrada 0.
            RevealChain((cm["index"] as Double).toInt(), entries.first().authorName, entries)
        }
        return OnlineReveal((r["revealed"] as Double).toInt(), r["isLastRound"] == true, chains)
    }
}
