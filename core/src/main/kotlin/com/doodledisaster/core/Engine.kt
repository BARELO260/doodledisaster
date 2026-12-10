package com.doodledisaster.core

/** Reglas puras. Réplica exacta de server/src/engine.ts (validada con engine-vectors.json). */
object Engine {
    fun kindForStep(step: Int): StepKind = when {
        step == 0 -> StepKind.PHRASE
        step % 2 == 1 -> StepKind.DRAW
        else -> StepKind.GUESS
    }

    fun maxPairsFor(players: Int) = (players - 1) / 2

    /** Pasos jugables (sin la frase). Siempre par: la cadena termina en una descripción. */
    fun effectiveSteps(players: Int, pairs: Int): Int {
        require(players >= MIN_PLAYERS) { "not enough players" }
        val maxPairs = maxPairsFor(players)
        val p = if (pairs > 0) minOf(pairs, maxPairs) else maxPairs
        return p * 2
    }

    fun chainForSeat(seat: Int, step: Int, n: Int) = (((seat - step) % n) + n) % n
    fun seatForChainStep(chain: Int, step: Int, n: Int) = (chain + step) % n

    fun planStep(n: Int, step: Int): List<Int> {
        require(step >= 1) { "step must be >= 1" }
        return (0 until n).map { chainForSeat(it, step, n) }
    }

    fun buildChains(phrases: List<Phrase>): List<Chain> = phrases.mapIndexed { i, p ->
        Chain(i, mutableListOf(Entry(0, StepKind.PHRASE, null, phraseId = p.id, text = p.text)))
    }

    /** Lo ÚNICO que un asiento puede ver: la entrada inmediatamente anterior de su cadena. */
    fun visibleSource(chains: List<Chain>, seat: Int, step: Int): Entry {
        val chain = chains[chainForSeat(seat, step, chains.size)]
        return chain.entries.getOrNull(step - 1) ?: error("source entry missing")
    }

    const val MAX_TEXT_LENGTH = 140

    fun sanitizeText(input: String?): String? {
        if (input == null) return null
        val t = input.map { if (it.code < 32 || it.code == 127) ' ' else it }.joinToString("")
            .replace(Regex("\\s+"), " ").trim()
        return if (t.isEmpty() || t.codePointCount(0, t.length) > MAX_TEXT_LENGTH) null else t
    }
}
