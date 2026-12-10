package com.doodledisaster.app.game

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.doodledisaster.app.R
import com.doodledisaster.app.data.AndroidPhraseProvider
import com.doodledisaster.app.data.HistoryStore
import com.doodledisaster.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

data class SetupState(
    val names: List<String> = List(3) { "" },
    val turnSeconds: Int = 60,
    val rounds: Int = 1,
    val pairs: Int = 0,
    val difficulty: Difficulty? = null,
    val categories: Set<Category> = Category.values().toSet(),
    /** "" = idioma actual de la app. */
    val phraseLang: String = "",
)

/**
 * Partida local. La pantalla solo recibe [view]: antes de pulsar "estoy listo" es un Handoff sin
 * contenido; el contenido secreto (Turn) solo existe mientras juega ese jugador.
 * Si el proceso muere a mitad de partida se pierde la partida en curso (por diseño: no se guarda
 * contenido secreto en disco); el historial solo guarda rondas ya reveladas.
 */
class LocalGameViewModel(private val app: Application) : AndroidViewModel(app) {
    private val store = HistoryStore(app)
    var setup by mutableStateOf(SetupState())
    var view by mutableStateOf<GameView?>(null)
        private set

    private var game: LocalGame? = null
    private var gameId = ""
    private var gameLang = "en"
    private var startedAt = 0L
    private var lastNames: List<String> = emptyList()
    private var lastSettings: LocalSettings? = null

    fun canStart() = setup.names.size in MIN_PLAYERS..MAX_PLAYERS

    fun start(defaultLang: String): Boolean {
        if (!canStart()) return false
        val s = setup
        val names = s.names.mapIndexed { i, n -> n.trim().ifEmpty { app.getString(R.string.setup_player_hint, i + 1) } }
        val settings = LocalSettings(
            turnSeconds = s.turnSeconds, rounds = s.rounds,
            turnPairs = s.pairs.coerceAtMost(Engine.maxPairsFor(names.size)),
            difficulty = s.difficulty, categories = s.categories.ifEmpty { Category.values().toSet() },
        )
        return begin(names, settings, s.phraseLang.ifEmpty { defaultLang })
    }

    /** Misma gente y ajustes, frases nuevas. */
    fun playAgain(): Boolean {
        val st = lastSettings ?: return false
        return begin(lastNames, st, gameLang)
    }

    private fun begin(names: List<String>, settings: LocalSettings, lang: String): Boolean = try {
        val g = LocalGame(names, settings, AndroidPhraseProvider(app, lang))
        game = g; gameId = UUID.randomUUID().toString(); gameLang = lang
        startedAt = System.currentTimeMillis(); lastNames = g.names; lastSettings = settings
        view = g.view(); true
    } catch (e: IllegalArgumentException) { false }

    fun startTurn() { game?.startTurn(); refresh() }

    fun submit(submission: Submission?, timedOut: Boolean) {
        val g = game ?: return
        try { g.submit(submission, timedOut) } catch (e: IllegalArgumentException) { return } catch (e: IllegalStateException) { return }
        refresh()
    }

    fun nextRound() { game?.nextRound(); refresh() }

    fun quit() { game = null; view = null }

    private fun refresh() {
        val g = game ?: return
        val v = g.view()
        view = v
        if (v is GameView.Reveal) {
            val rec = GameRecord(gameId, startedAt, gameLang, g.names, g.history.toList())
            viewModelScope.launch(Dispatchers.IO) { runCatching { store.save(rec) } }
        }
    }
}
