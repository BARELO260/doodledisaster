package com.doodledisaster.core.online

import com.doodledisaster.core.*

interface TransportListener {
    fun onOpen()
    fun onMessage(text: String)
    /** Cierre limpio o fallo: ambos se tratan igual (se intenta reconectar). */
    fun onClosed()
}

/** Una conexión WebSocket. La sesión crea una nueva por cada intento. */
interface Transport {
    fun connect(url: String, listener: TransportListener)
    fun send(text: String): Boolean
    fun close()
}

interface Cancellable { fun cancel() }
interface Scheduler { fun schedule(delayMs: Long, task: () -> Unit): Cancellable }

enum class ConnectionStatus { IDLE, CONNECTING, CONNECTED, RECONNECTING, CLOSED }

interface SessionListener {
    fun onStatus(status: ConnectionStatus) {}
    fun onState(state: OnlineState) {}
    /** Error recuperable del servidor (room_full, not_host...). */
    fun onError(code: String) {}
    /** La sesión terminó: "left", "kicked", "expired", "room_not_found", "connection_failed", "connection_lost". */
    fun onClosed(reason: String) {}
    /** El servidor confirmó que registró la denuncia. */
    fun onReported() {}
    /** Credenciales para poder reanudar tras cerrar la app (código + token). Null = olvidar. */
    fun onCredentials(code: String?, token: String?) {}
}

/**
 * Cliente del protocolo online (ver server/src/server.ts). Sin dependencias de Android:
 * crea/une/reanuda sala, mantiene el estado, hace ping y reconecta con retroceso exponencial.
 * Los callbacks llegan en hilos de red/temporizador: la capa de UI debe pasarlos al hilo principal.
 */
class OnlineSession(
    private val url: String,
    private val transportFactory: () -> Transport,
    private val scheduler: Scheduler,
    private val listener: SessionListener,
    private val nanoTime: () -> Long = System::nanoTime,
    private val giveUpAfterMs: Long = 60_000,
) {
    private val lock = Any()
    private var gen = 0
    private var transport: Transport? = null
    private var firstMessage: Map<String, Any?>? = null
    private var reconnectTimer: Cancellable? = null
    private var pingTimer: Cancellable? = null
    private var lastRxNanos = 0L
    private var failingSinceNanos = 0L
    private var attempts = 0
    private var finished = false

    var status = ConnectionStatus.IDLE; private set
    var state: OnlineState? = null; private set
    var code: String? = null; private set
    var playerId: String? = null; private set
    private var token: String? = null

    // ───── Entrada ─────
    fun create(name: String, avatar: Int, lang: String) =
        begin(mapOf("t" to "create", "name" to name, "avatar" to avatar, "lang" to lang))

    fun join(code: String, name: String, avatar: Int) =
        begin(mapOf("t" to "join", "code" to code.trim().uppercase(), "name" to name, "avatar" to avatar))

    /** Reanuda una sala con credenciales guardadas (p. ej. tras cerrar la app). */
    fun resume(code: String, token: String) {
        synchronized(lock) { this.code = code; this.token = token }
        begin(null)
    }

    // ───── Comandos ─────
    fun updateSettings(patch: Map<String, Any?>) = send(mapOf("t" to "settings", "settings" to patch))
    fun start() = send(mapOf("t" to "start"))
    fun submitDrawing(step: Int, strokes: List<Stroke>) = send(mapOf("t" to "submit", "step" to step, "strokes" to StrokeCodec.toJsonValue(strokes)))
    fun submitText(step: Int, text: String) = send(mapOf("t" to "submit", "step" to step, "text" to text))
    fun reveal(action: String) = send(mapOf("t" to "reveal", "action" to action))
    fun nextRound() = send(mapOf("t" to "next_round"))
    fun playAgain() = send(mapOf("t" to "play_again"))
    /** Solo el anfitrión. */
    fun kick(playerId: String) = send(mapOf("t" to "kick", "playerId" to playerId))
    /** Denuncia a un jugador (el servidor la registra con lo que escribió/dibujó). */
    fun report(playerId: String, reason: String) = send(mapOf("t" to "report", "playerId" to playerId, "reason" to reason))

    fun leave() {
        synchronized(lock) {
            if (finished) return
            send(mapOf("t" to "leave"))
            finish("left")
        }
    }

    /** Cierra la conexión SIN abandonar la sala (la app pasa a segundo plano o se destruye). */
    fun disconnect() {
        synchronized(lock) {
            if (finished) return
            finished = true
            stopTimers(); gen++
            transport?.close(); transport = null
            setStatus(ConnectionStatus.CLOSED)
        }
    }

    // ───── Internos ─────
    private fun send(m: Map<String, Any?>): Boolean = synchronized(lock) { transport?.send(Json.stringify(m)) ?: false }

    private fun begin(first: Map<String, Any?>?) {
        synchronized(lock) {
            finished = false; attempts = 0; firstMessage = first
            failingSinceNanos = 0
            open(reconnecting = false)
        }
    }

    private fun open(reconnecting: Boolean) {
        val g = ++gen
        setStatus(if (reconnecting) ConnectionStatus.RECONNECTING else ConnectionStatus.CONNECTING)
        val t = transportFactory()
        transport = t
        t.connect(url, object : TransportListener {
            override fun onOpen() = handleOpen(g)
            override fun onMessage(text: String) = handleMessage(g, text)
            override fun onClosed() = handleClosed(g)
        })
    }

    private fun handleOpen(g: Int) = synchronized(lock) {
        if (g != gen || finished) return@synchronized
        lastRxNanos = nanoTime()
        val c = code; val tk = token
        val first = firstMessage
        val msg = if (tk != null && c != null) mapOf("t" to "resume", "code" to c, "token" to tk) else first
        if (msg != null) transport?.send(Json.stringify(msg))
        schedulePing(g)
    }

    private fun handleMessage(g: Int, text: String) {
        val m = try { Json.parse(text).asMap() } catch (e: Exception) { return }
        var event: (() -> Unit)? = null
        synchronized(lock) {
            if (g != gen || finished) return
            lastRxNanos = nanoTime()
            when (m["t"]) {
                "joined" -> {
                    code = m["code"] as String; playerId = m["playerId"] as String; token = m["token"] as String
                    firstMessage = null; attempts = 0; failingSinceNanos = 0
                    setStatus(ConnectionStatus.CONNECTED)
                    val c = code; val tk = token
                    event = { listener.onCredentials(c, tk) }
                }
                "resumed" -> {
                    playerId = m["playerId"] as String; attempts = 0; failingSinceNanos = 0
                    setStatus(ConnectionStatus.CONNECTED)
                }
                "state" -> {
                    val st = try { OnlineProtocol.parseState(m, nanoTime()) } catch (e: Exception) { null }
                    if (st != null) { state = st; event = { listener.onState(st) } }
                }
                "error" -> {
                    val c = m["code"] as? String ?: "internal"
                    if ((c == "expired" || c == "room_not_found") && token != null) { finish(c); return }
                    if (token == null && (c == "room_not_found" || c == "room_full" || c == "game_in_progress" || c == "banned")) {
                        event = { listener.onError(c) }
                        // Un intento de unirse fallido: no hay sesión que mantener.
                        finishQuiet()
                    } else event = { listener.onError(c) }
                }
                "reported" -> event = { listener.onReported() }
                "kicked" -> { finish("kicked"); return }
                "left", "pong" -> {}
            }
        }
        event?.invoke()
    }

    private fun handleClosed(g: Int) {
        var reason: String? = null
        synchronized(lock) {
            if (g != gen || finished || transport == null) return // cierre duplicado o conexión ya sustituida
            stopTimers(); transport = null
            if (token == null) { reason = "connection_failed"; finishQuiet() }
            else {
                val now = nanoTime()
                if (failingSinceNanos == 0L) failingSinceNanos = now
                if ((now - failingSinceNanos) / 1_000_000 > giveUpAfterMs) { reason = "connection_lost"; finishQuiet() }
                else {
                    val delay = minOf(1000L shl minOf(attempts, 3), 8000L); attempts++
                    setStatus(ConnectionStatus.RECONNECTING)
                    reconnectTimer = scheduler.schedule(delay) { synchronized(lock) { if (!finished && g == gen) open(reconnecting = true) } }
                }
            }
        }
        reason?.let { listener.onClosed(it); if (it == "connection_lost") listener.onCredentials(null, null) }
    }

    private fun schedulePing(g: Int) {
        pingTimer?.cancel()
        pingTimer = scheduler.schedule(15_000) {
            synchronized(lock) {
                if (g != gen || finished) return@schedule
                if ((nanoTime() - lastRxNanos) / 1_000_000 > 40_000) { transport?.close(); return@schedule } // conexión zombi
                transport?.send("""{"t":"ping"}""")
                schedulePing(g)
            }
        }
    }

    private fun stopTimers() { pingTimer?.cancel(); reconnectTimer?.cancel(); pingTimer = null; reconnectTimer = null }

    private fun setStatus(s: ConnectionStatus) { if (status != s) { status = s; listener.onStatus(s) } }

    private fun finishQuiet() { finished = true; stopTimers(); gen++; transport?.close(); transport = null; setStatus(ConnectionStatus.CLOSED) }

    private fun finish(reason: String) {
        finishQuiet(); token = null
        listener.onCredentials(null, null)
        listener.onClosed(reason)
    }
}
