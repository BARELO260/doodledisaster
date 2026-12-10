package com.doodledisaster.core

import kotlin.random.Random

interface PhraseProvider {
    /** Frases del idioma activo filtradas por categoría y dificultad (null = todas). */
    fun pool(categories: Set<Category>, difficulty: DifficultySetting): List<Phrase>
}

data class LocalSettings(
    val turnSeconds: Int = 60,
    val rounds: Int = 1,
    /** Pares dibujo+descripción por cadena; 0 = máximo posible. */
    val turnPairs: Int = 0,
    val difficulty: DifficultySetting = null,
    val categories: Set<Category> = Category.values().toSet(),
)

data class RevealEntry(
    val step: Int,
    val type: StepKind,
    val authorSeat: Int?,
    val authorName: String,
    val text: String?,
    val strokes: List<Stroke>?,
    val skipped: Boolean,
    /** Solo en modo online: id del jugador autor (para denunciar/ocultar). */
    val authorId: String? = null,
)

data class RevealChain(val index: Int, val ownerName: String, val entries: List<RevealEntry>)

sealed interface Submission {
    data class Drawing(val strokes: List<Stroke>) : Submission
    data class Text(val text: String) : Submission
}

/**
 * Lo que la UI puede mostrar en cada momento. Handoff NO contiene contenido de ninguna cadena:
 * es la pantalla de "pasa el teléfono" que oculta lo anterior. Solo Turn lleva la entrada previa,
 * y solo para el jugador que acaba de pulsar "estoy listo".
 */
sealed interface GameView {
    data class Handoff(
        val seat: Int, val playerName: String, val kind: StepKind,
        val step: Int, val steps: Int, val round: Int, val rounds: Int,
    ) : GameView

    data class Turn(
        val seat: Int, val playerName: String, val kind: StepKind,
        val step: Int, val steps: Int, val round: Int, val rounds: Int,
        val totalSeconds: Int, val source: Entry,
    ) : GameView

    data class Reveal(val round: Int, val rounds: Int, val chains: List<RevealChain>, val isLastRound: Boolean) : GameView
    data class Finished(val history: List<List<RevealChain>>) : GameView
}

class LocalGame(
    playerNames: List<String>,
    val settings: LocalSettings,
    private val phrases: PhraseProvider,
    private val rng: Random = Random.Default,
) {
    val names: List<String>
    val steps: Int
    private enum class Phase { HANDOFF, TURN, REVEAL, FINISHED }

    private var phase = Phase.HANDOFF
    private var round = 0
    private var step = 1
    private var cursor = 0
    private var chains: List<Chain> = emptyList()
    private val pending = mutableMapOf<Int, Entry>()
    private val used = mutableSetOf<String>()
    private val _history = mutableListOf<List<RevealChain>>()
    val history: List<List<RevealChain>> get() = _history

    init {
        require(playerNames.size in MIN_PLAYERS..MAX_PLAYERS) { "players must be $MIN_PLAYERS..$MAX_PLAYERS" }
        require(settings.rounds in 1..5 && settings.turnSeconds in 10..300) { "bad settings" }
        require(settings.categories.isNotEmpty()) { "no categories" }
        val seen = mutableSetOf<String>()
        names = playerNames.map { raw ->
            val base = raw.trim().ifEmpty { "Player" }.take(16)
            var n = base; var k = 2
            while (!seen.add(n.lowercase())) n = "${base.take(13)} ${k++}"
            n
        }
        steps = Engine.effectiveSteps(names.size, settings.turnPairs)
        startRound()
    }

    val playerCount get() = names.size

    fun view(): GameView = when (phase) {
        Phase.HANDOFF -> GameView.Handoff(cursor, names[cursor], Engine.kindForStep(step), step, steps, round + 1, settings.rounds)
        Phase.TURN -> GameView.Turn(
            cursor, names[cursor], Engine.kindForStep(step), step, steps, round + 1, settings.rounds,
            settings.turnSeconds, Engine.visibleSource(chains, cursor, step),
        )
        Phase.REVEAL -> GameView.Reveal(round + 1, settings.rounds, revealChains(), round + 1 >= settings.rounds)
        Phase.FINISHED -> GameView.Finished(history.toList())
    }

    /** El jugador confirma que es él y que nadie más mira: se muestra su contenido. */
    fun startTurn() {
        check(phase == Phase.HANDOFF) { "not waiting for a handoff" }
        phase = Phase.TURN
    }

    /**
     * Entrega el turno actual. [timedOut] = true cuando se agotó el tiempo: un contenido vacío se
     * registra como omitido. Tras entregar siempre se vuelve a una pantalla Handoff (o Reveal).
     */
    fun submit(submission: Submission?, timedOut: Boolean = false) {
        check(phase == Phase.TURN) { "no active turn" }
        val kind = Engine.kindForStep(step)
        val entry = when (kind) {
            StepKind.DRAW -> {
                val strokes = when (submission) {
                    is Submission.Drawing -> submission.strokes
                    null -> if (timedOut) emptyList() else throw IllegalArgumentException("drawing expected")
                    else -> throw IllegalArgumentException("drawing expected")
                }
                Entry(step, kind, cursor, strokes = strokes.toList(), skipped = timedOut && strokes.isEmpty())
            }
            StepKind.GUESS -> {
                val raw = when (submission) {
                    is Submission.Text -> submission.text
                    null -> if (timedOut) "" else throw IllegalArgumentException("text expected")
                    else -> throw IllegalArgumentException("text expected")
                }
                val clean = Engine.sanitizeText(raw)
                if (clean == null) {
                    if (!timedOut) throw IllegalArgumentException("invalid text")
                    Entry(step, kind, cursor, skipped = true)
                } else Entry(step, kind, cursor, text = clean)
            }
            StepKind.PHRASE -> error("unreachable")
        }
        pending[cursor] = entry
        cursor++
        if (cursor < names.size) { phase = Phase.HANDOFF; return }
        // Todos entregaron este paso: se reparten las entradas a sus cadenas.
        val n = names.size
        for (seat in 0 until n) chains[Engine.chainForSeat(seat, step, n)].entries += pending.getValue(seat)
        pending.clear()
        cursor = 0
        if (step < steps) { step++; phase = Phase.HANDOFF } else { phase = Phase.REVEAL; _history += revealChains() }
    }

    fun nextRound() {
        check(phase == Phase.REVEAL) { "not in reveal" }
        if (round + 1 < settings.rounds) { round++; startRound() } else phase = Phase.FINISHED
    }

    private fun startRound() {
        chains = Engine.buildChains(dealPhrases(names.size))
        step = 1; cursor = 0; pending.clear(); phase = Phase.HANDOFF
    }

    private fun dealPhrases(n: Int): List<Phrase> {
        val pool = phrases.pool(settings.categories, settings.difficulty)
        val all = phrases.pool(Category.values().toSet(), null)
        val pick = mutableListOf<Phrase>()
        fun take(list: List<Phrase>) {
            for (p in list.shuffled(rng)) { if (pick.size >= n) return; if (pick.none { it.id == p.id }) pick += p }
        }
        take(pool.filter { it.id !in used }); take(pool); take(all)
        check(pick.size == n) { "phrase pool too small" }
        used += pick.map { it.id }
        return pick.shuffled(rng)
    }

    private fun revealChains(): List<RevealChain> = chains.map { c ->
        RevealChain(c.index, names[c.index], c.entries.map { e ->
            val seat = e.authorSeat ?: c.index // la frase "la recibió" el dueño de la cadena
            RevealEntry(e.step, e.type, e.authorSeat, names[seat], e.text, e.strokes, e.skipped)
        })
    }
}
