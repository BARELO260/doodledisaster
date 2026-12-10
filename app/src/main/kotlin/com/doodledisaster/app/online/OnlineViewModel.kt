package com.doodledisaster.app.online

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.doodledisaster.app.BuildConfig
import com.doodledisaster.app.data.AppPrefs
import com.doodledisaster.app.net.OkHttpTransport
import com.doodledisaster.core.Stroke
import com.doodledisaster.core.online.*

/**
 * Puente entre OnlineSession (hilos de red) y Compose (hilo principal).
 * El servidor es la única fuente de verdad: aquí solo se refleja su estado.
 */
class OnlineViewModel(private val app: Application) : AndroidViewModel(app), SessionListener {
    private val main = Handler(Looper.getMainLooper())
    private val scheduler = ExecutorScheduler()
    private var session: OnlineSession? = null

    var state by mutableStateOf<OnlineState?>(null); private set
    var status by mutableStateOf(ConnectionStatus.IDLE); private set
    /** Error puntual del servidor (la UI lo muestra y llama a [consumeError]). */
    var error by mutableStateOf<String?>(null); private set
    /** La sesión terminó (expired, connection_failed, connection_lost, left). */
    var closedReason by mutableStateOf<String?>(null); private set
    /** Jugadores (por id, solo en esta sala) cuyo contenido el usuario decidió ocultar. */
    var hiddenIds by mutableStateOf<Set<String>>(emptySet()); private set
    /** Se pone a true cuando el servidor confirma una denuncia (la UI lo muestra y lo consume). */
    var reportSent by mutableStateOf(false); private set
    fun consumeReportSent() { reportSent = false }

    val inRoom get() = state != null
    fun savedRoom() = AppPrefs.savedRoom(app)

    fun create(name: String, lang: String) = start { it.create(cleanName(name), 0, lang) }
    fun join(code: String, name: String) = start { it.join(code, cleanName(name), 0) }
    fun rejoin() {
        val (code, token) = AppPrefs.savedRoom(app) ?: return
        start { it.resume(code, token) }
    }

    private fun cleanName(n: String) = n.trim().ifEmpty { "Player" }.also { AppPrefs.setPlayerName(app, it) }

    private fun start(block: (OnlineSession) -> Unit) {
        session?.disconnect()
        state = null; error = null; closedReason = null; hiddenIds = emptySet(); reportSent = false
        if (BuildConfig.SERVER_URL.isBlank()) { closedReason = "connection_failed"; status = ConnectionStatus.CLOSED; return }
        val s = OnlineSession(BuildConfig.SERVER_URL, { OkHttpTransport() }, scheduler, this)
        session = s
        block(s)
    }

    fun consumeError() { error = null }
    fun consumeClosed() { closedReason = null; state = null; status = ConnectionStatus.IDLE }

    // ───── Comandos (el servidor valida todo) ─────
    fun updateSettings(patch: Map<String, Any?>) { session?.updateSettings(patch) }
    fun startGame() { session?.start() }
    fun submitDrawing(step: Int, strokes: List<Stroke>) { session?.submitDrawing(step, strokes) }
    fun submitText(step: Int, text: String) { session?.submitText(step, text) }
    fun reveal(action: String) { session?.reveal(action) }
    fun nextRound() { session?.nextRound() }
    fun playAgain() { session?.playAgain() }
    fun leave() { session?.leave() }
    fun kick(playerId: String) { session?.kick(playerId) }
    fun report(playerId: String, reason: String) { session?.report(playerId, reason) }
    fun toggleHidden(playerId: String) { hiddenIds = if (playerId in hiddenIds) hiddenIds - playerId else hiddenIds + playerId }

    // ───── SessionListener (hilos de red → hilo principal) ─────
    override fun onStatus(status: ConnectionStatus) { main.post { this.status = status } }
    override fun onState(state: OnlineState) { main.post { this.state = state } }
    override fun onError(code: String) { main.post { error = code } }
    override fun onReported() { main.post { reportSent = true } }
    override fun onClosed(reason: String) { main.post { closedReason = reason; if (reason == "left") state = null } }
    override fun onCredentials(code: String?, token: String?) {
        if (code != null && token != null) AppPrefs.saveRoom(app, code, token) else AppPrefs.clearRoom(app)
    }

    override fun onCleared() {
        // La app se cierra: se corta la conexión SIN abandonar la sala (se puede volver con las credenciales guardadas).
        session?.disconnect()
        scheduler.shutdown()
    }
}
