package com.doodledisaster.core

import com.doodledisaster.core.online.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.concurrent.CompletionStage
import kotlin.system.exitProcess

/** Transporte de PRUEBA con el WebSocket del JDK (en Android se usa OkHttp). */
class JdkTransport : Transport {
    @Volatile private var ws: WebSocket? = null
    @Volatile private var l: TransportListener? = null
    override fun connect(url: String, listener: TransportListener) {
        l = listener
        HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI(url), object : WebSocket.Listener {
            private val sb = StringBuilder()
            override fun onOpen(w: WebSocket) { ws = w; w.request(1); listener.onOpen() }
            override fun onText(w: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                sb.append(data)
                if (last) { val s = sb.toString(); sb.setLength(0); listener.onMessage(s) }
                w.request(1); return null
            }
            override fun onClose(w: WebSocket, code: Int, reason: String): CompletionStage<*>? { listener.onClosed(); return null }
            override fun onError(w: WebSocket, error: Throwable) { listener.onClosed() }
        }).exceptionally { listener.onClosed(); null }
    }
    override fun send(text: String): Boolean = try { ws?.sendText(text, true); ws != null } catch (e: Exception) { false }
    override fun close() { try { ws?.sendClose(1000, "") } catch (_: Exception) {}; try { ws?.abort() } catch (_: Exception) {} }
    /** Corte de red: el servidor lo ve como desconexión; el cliente lo recibe como fallo (como onFailure de OkHttp). */
    fun dropForTest() { ws?.abort(); l?.onClosed() }
}

private var fails = 0; private var total = 0
private fun ok(name: String, c: Boolean, d: () -> String = { "" }) { total++; if (!c) { fails++; println("FAIL: $name ${d()}") } }
private fun waitUntil(ms: Long = 8000, cond: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + ms
    while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(20) }
    return cond()
}

class Client(val name: String, url: String, val sched: ExecutorScheduler, val auto: Boolean = false) : SessionListener {
    val transports = mutableListOf<JdkTransport>()
    @Volatile var state: OnlineState? = null
    val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
    val statuses = java.util.Collections.synchronizedList(mutableListOf<ConnectionStatus>())
    @Volatile var closedReason: String? = null
    @Volatile var creds: Pair<String?, String?>? = null
    val turnStates = java.util.Collections.synchronizedList(mutableListOf<OnlineTurn>())
    private val sent = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile var autoplay = auto
    val session = OnlineSession(url, { JdkTransport().also { transports += it } }, sched, this)

    override fun onStatus(status: ConnectionStatus) { statuses += status }
    override fun onError(code: String) { errors += code }
    override fun onClosed(reason: String) { closedReason = reason }
    override fun onCredentials(code: String?, token: String?) { creds = code to token }
    override fun onState(state: OnlineState) {
        this.state = state
        val t = state.turn ?: return
        turnStates += t
        if (autoplay && !t.submitted && sent.add("${t.round}:${t.step}")) {
            if (t.kind == StepKind.DRAW) session.submitDrawing(t.step, listOf(Stroke("#E63946", 0.02f, floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f))))
            else session.submitText(t.step, "T${t.step}-$name")
        }
    }
}

fun main(args: Array<String>) {
    val url = args.getOrNull(0) ?: run { println("sin URL: se omiten las pruebas online"); return }
    val sched = ExecutorScheduler()
    val clients = mutableListOf<Client>()
    fun mk(n: String, auto: Boolean = true) = Client(n, url, sched, auto).also { clients += it }

    // ── Partida completa de 3 jugadores en francés ──
    val host = mk("P0"); host.session.create("P0", 1, "fr")
    ok("host en lobby", waitUntil { host.state?.phase == "lobby" })
    val code = host.state!!.code
    ok("código de 5 caracteres", code.length == 5 && code.all { it.isLetterOrDigit() })
    ok("credenciales emitidas", host.creds?.first == code && host.creds?.second != null)
    ok("idioma de sala", host.state!!.settings.lang == "fr")
    val others = listOf(mk("P1"), mk("P2"))
    others.forEach { it.session.join(code.lowercase(), it.name, 0) }          // el código admite minúsculas
    ok("3 jugadores", waitUntil { host.state?.players?.size == 3 && others.all { it.state?.phase == "lobby" } })
    host.session.updateSettings(mapOf("turnSeconds" to 30, "rounds" to 2))
    ok("ajustes", waitUntil { host.state?.settings?.turnSeconds == 30 && others[0].state?.settings?.rounds == 2 })
    others[0].session.start()
    ok("no anfitrión no inicia", waitUntil { others[0].errors.contains("not_host") })
    host.session.start()
    ok("reveal ronda 1", waitUntil { host.state?.phase == "reveal" && others.all { it.state?.phase == "reveal" } })

    val rev = host.state!!.reveal!!
    ok("3 cadenas de 3 entradas", rev.chains.size == 3 && rev.chains.all { it.entries.size == 3 })
    ok("tipos", rev.chains.all { c -> c.entries.map { it.type } == listOf(StepKind.PHRASE, StepKind.DRAW, StepKind.GUESS) })
    ok("trazos recibidos", rev.chains.all { it.entries[1].strokes?.size == 1 && it.entries[1].strokes!![0].color == "#E63946" })
    ok("textos de descripción", rev.chains.all { c -> c.entries[2].text == "T2-${c.entries[2].authorName}" })
    val phrases = rev.chains.map { it.entries[0].text!! }
    ok("frases en francés", phrases.all { it.isNotBlank() } && phrases.toSet().size == 3)
    ok("dueño distinto de quien juega", rev.chains.all { c -> c.entries.drop(1).none { it.authorName == c.ownerName } })
    // secreto: lo que cada cliente vio durante el turno
    for (c in listOf(host) + others) {
        val ts = c.turnStates.toList()
        ok("${c.name} vio turnos", ts.isNotEmpty())
        for (t in ts) {
            ok("${c.name} fuente paso ${t.step}", t.source.type == Engine.kindForStep(t.step - 1))
            if (t.step >= 2) ok("${c.name} no ve frase original en paso ${t.step}", t.source.text !in phrases)
        }
        ok("${c.name} solo una frase vista", ts.filter { it.step == 1 && it.round == 1 }.map { it.source.text }.toSet().size == 1)
        ok("tiempo restante coherente", ts.all { it.remainingMs(System.nanoTime()) <= 30_000 })
    }
    host.session.reveal("all")
    ok("reveal all", waitUntil { host.state?.reveal?.revealed == host.state?.reveal?.totalEntries && others[1].state?.reveal?.revealed == 9 })
    others[1].session.reveal("next")
    ok("reveal solo anfitrión", waitUntil { others[1].errors.contains("not_host") })
    for (c in listOf(host) + others) c.autoplay = false     // evita que la ronda 2 termine antes de poder comprobarla
    host.session.nextRound()
    ok("ronda 2", waitUntil { host.state?.phase == "turn" && host.state?.turn?.round == 2 })

    // ── Reconexión a mitad de turno: se corta la conexión del jugador P1 sin que éste lo pida ──
    val p1 = others[0]
    ok("P1 con turno", waitUntil { p1.state?.turn != null && !p1.state!!.turn!!.submitted })
    val before = p1.state!!.turn!!.source
    val pid = p1.session.playerId
    p1.transports.last().dropForTest()
    ok("P1 pasa a RECONNECTING", waitUntil { p1.statuses.contains(ConnectionStatus.RECONNECTING) })
    ok("P1 vuelve a CONNECTED", waitUntil(12000) { p1.session.status == ConnectionStatus.CONNECTED && p1.statuses.last() == ConnectionStatus.CONNECTED && p1.transports.size >= 2 })
    ok("mismo jugador tras reconectar", p1.session.playerId == pid && waitUntil { p1.state?.you?.id == pid })
    ok("misma fuente tras reconectar", waitUntil { p1.state?.turn?.source == before }) { "${p1.state?.turn?.source}" }
    ok("anfitrión ve a P1 conectado", waitUntil { host.state?.players?.first { it.id == pid }?.connected == true })
    p1.autoplay = true; host.autoplay = true; others[1].autoplay = true
    // los que no habían enviado envían ahora
    for (c in listOf(host, p1, others[1])) c.state?.turn?.let { t -> if (!t.submitted) { if (t.kind == StepKind.DRAW) c.session.submitDrawing(t.step, emptyList()) else c.session.submitText(t.step, "x") } }
    ok("reveal ronda 2", waitUntil(15000) { host.state?.phase == "reveal" && host.state?.reveal?.isLastRound == true })
    host.session.nextRound()
    ok("finished", waitUntil { host.state?.phase == "finished" && p1.state?.phase == "finished" })
    host.session.playAgain()
    ok("vuelve al lobby", waitUntil { host.state?.phase == "lobby" && others[1].state?.phase == "lobby" })

    // ── Errores ──
    val bad = mk("X", false); bad.session.join("ZZZZZ", "X", 0)
    ok("sala inexistente", waitUntil { bad.errors.contains("room_not_found") && bad.session.status == ConnectionStatus.CLOSED })
    val two = mk("A", false); two.session.create("A", 0, "es")
    ok("A en lobby", waitUntil { two.state?.phase == "lobby" })
    two.session.start()
    ok("faltan jugadores", waitUntil { two.errors.contains("not_enough_players") })
    val ghost = mk("G", false); ghost.session.resume(two.state!!.code, "token-falso")
    ok("token inválido expira", waitUntil { ghost.closedReason == "expired" })
    val dead = Client("D", "ws://127.0.0.1:1", sched).also { clients += it }; dead.session.join("AAAAA", "D", 0)
    ok("servidor inalcanzable", waitUntil { dead.closedReason == "connection_failed" })

    // Reanudar con credenciales guardadas (como tras cerrar la app)
    val saved = two.creds!!
    two.session.disconnect()
    val back = mk("A2", false); back.session.resume(saved.first!!, saved.second!!)
    ok("reanudar con credenciales", waitUntil { back.state?.phase == "lobby" && back.state?.you?.id == two.session.playerId })

    // Moderación con el cliente Kotlin: denuncia y expulsión
    val mod = mk("M0", false); mod.session.create("M0", 0, "en")
    ok("M0 en lobby", waitUntil { mod.state?.phase == "lobby" })
    val mc = listOf(mk("M1", false), mk("M2", false)); mc.forEach { it.session.join(mod.state!!.code, it.name, 0) }
    ok("sala de 3", waitUntil { mod.state?.players?.size == 3 })
    mod.session.start()
    ok("moderación: partida en curso", waitUntil { mc.all { it.state?.turn != null } })
    var reported = 0
    mc[0].session.report(mc[1].session.playerId!!, "offensive_text")
    ok("denuncia confirmada o sin error", waitUntil { mc[0].errors.isEmpty() && mc[0].session.status == ConnectionStatus.CONNECTED })
    mc[0].session.kick(mc[1].session.playerId!!)
    ok("no anfitrión no expulsa", waitUntil { mc[0].errors.contains("not_host") })
    mod.session.kick(mc[1].session.playerId!!)
    ok("expulsado recibe kicked y se queda sin credenciales", waitUntil { mc[1].closedReason == "kicked" && mc[1].creds == Pair(null, null) })
    ok("el resto ve al expulsado como ausente", waitUntil { mod.state?.players?.first { it.id == mc[1].session.playerId }?.gone == true })
    val again = mk("M1b", false); again.session.join(mod.state!!.code, "M1b", 0)
    ok("no puede reentrar (banned)", waitUntil { again.errors.contains("banned") || again.errors.contains("game_in_progress") })

    // Abandono voluntario limpia credenciales
    back.session.leave()
    ok("leave limpia credenciales", waitUntil { back.closedReason == "left" && back.creds == Pair(null, null) })

    clients.forEach { it.session.disconnect() }; sched.shutdown()
    println("online checks=$total failures=$fails")
    if (fails > 0) exitProcess(1)
    exitProcess(0)
}
