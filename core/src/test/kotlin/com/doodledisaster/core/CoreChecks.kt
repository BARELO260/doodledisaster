package com.doodledisaster.core

import java.io.File
import kotlin.random.Random

/** Comprobaciones ejecutables sin framework: `main` sale con código != 0 si algo falla. */
private var failures = 0
private var checks = 0
private fun check(name: String, cond: Boolean, detail: () -> String = { "" }) {
    checks++
    if (!cond) { failures++; println("FAIL: $name ${detail()}") }
}
private inline fun <reified T : Throwable> throws(name: String, block: () -> Unit) {
    checks++
    try { block(); failures++; println("FAIL: $name (no exception)") } catch (e: Throwable) {
        if (e !is T) { failures++; println("FAIL: $name (wrong exception ${e::class.simpleName})") }
    }
}

/** Frases de prueba con textos únicos reconocibles. */
class FakePhrases : PhraseProvider {
    private val all = Category.values().flatMap { c ->
        Difficulty.values().flatMap { d -> (0..1).map { k -> Phrase("${c.key}.${d.key}.$k", "FRASE-${c.key}-${d.key}-$k", c, d) } }
    }
    override fun pool(categories: Set<Category>, difficulty: DifficultySetting) =
        all.filter { it.category in categories && (difficulty == null || it.difficulty == difficulty) }
}

fun main(args: Array<String>) {
    val vectors = Json.parse(File(args.getOrElse(0) { "core-vectors/engine-vectors.json" }).readText()).asMap()

    // 1) Réplica exacta del motor del servidor
    for (n in 3..10) {
        val v = vectors[n.toString()].asMap()
        val steps = (v["steps"] as Double).toInt()
        check("steps n=$n", Engine.effectiveSteps(n, 0) == steps)
        val plan = v["plan"].asList()
        check("plan size n=$n", plan.size == steps)
        for (s in 1..steps) {
            val expected = plan[s - 1].asList().map { (it as Double).toInt() }
            check("plan n=$n step=$s", Engine.planStep(n, s) == expected) { "${Engine.planStep(n, s)} vs $expected" }
        }
    }
    check("kinds", Engine.kindForStep(0) == StepKind.PHRASE && Engine.kindForStep(1) == StepKind.DRAW && Engine.kindForStep(2) == StepKind.GUESS)
    check("pairs", Engine.effectiveSteps(10, 1) == 2 && Engine.effectiveSteps(10, 3) == 6 && Engine.effectiveSteps(10, 99) == 8 && Engine.effectiveSteps(3, 4) == 2)
    check("sanitize", Engine.sanitizeText("  hola \n\n mundo ") == "hola mundo" && Engine.sanitizeText("") == null && Engine.sanitizeText("x".repeat(141)) == null)

    // 2) JSON y trazos
    val strokes = listOf(Stroke("#FF0000", 0.02f, floatArrayOf(0.1f, 0.2f, 0.9f, 0.8f)), Stroke("#FFFFFF", 0.05f, floatArrayOf(0.5f, 0.5f)))
    check("stroke roundtrip", StrokeCodec.decode(StrokeCodec.encode(strokes)) == strokes) { StrokeCodec.encode(strokes) }
    check("json escapes", Json.parse(Json.stringify("a\"b\\c\nñ😀\u0001")) == "a\"b\\c\nñ😀\u0001")
    check("json nested", Json.parse("""{"a":[1,2.5,{"b":null,"c":true}],"d":"x"}""").asMap()["d"] == "x")
    throws<IllegalArgumentException>("bad color") { StrokeCodec.decode("""[{"c":"red","w":0.1,"p":[0,0]}]""") }
    throws<IllegalArgumentException>("odd points") { StrokeCodec.decode("""[{"c":"#000000","w":0.1,"p":[0]}]""") }

    // 3) Partidas locales completas, todas las vistas inspeccionadas
    for (n in listOf(3, 4, 5, 10)) playFull(n, vectors)

    // 4) Reglas de acceso y casos límite
    val g = LocalGame(listOf("A", "B", "C"), LocalSettings(), FakePhrases(), Random(1))
    throws<IllegalStateException>("submit sin startTurn") { g.submit(Submission.Drawing(emptyList())) }
    val h = g.view() as GameView.Handoff
    check("handoff sin contenido", h.javaClass.declaredFields.none { it.type == Entry::class.java })
    g.startTurn()
    throws<IllegalStateException>("startTurn doble") { g.startTurn() }
    throws<IllegalArgumentException>("tipo erróneo") { g.submit(Submission.Text("hola")) }
    g.submit(Submission.Drawing(strokes))
    check("tras entregar vuelve a handoff", g.view() is GameView.Handoff)
    g.startTurn(); g.submit(null, timedOut = true)
    g.startTurn(); g.submit(Submission.Drawing(strokes))
    // paso 2 (descripción): texto vacío por tiempo agotado = omitido; vacío sin tiempo = error
    g.startTurn()
    throws<IllegalArgumentException>("texto vacío") { g.submit(Submission.Text("  ")) }
    g.submit(Submission.Text(" "), timedOut = true)
    g.startTurn(); g.submit(Submission.Text("algo"))
    g.startTurn(); g.submit(Submission.Text("otra cosa"))
    val rv = g.view() as GameView.Reveal
    val skippedDraw = rv.chains.flatMap { it.entries }.filter { it.skipped }
    check("omitidos registrados", skippedDraw.size == 2 && skippedDraw.map { it.type }.toSet() == setOf(StepKind.DRAW, StepKind.GUESS)) { skippedDraw.toString() }
    throws<IllegalArgumentException>("pocos jugadores") { LocalGame(listOf("A", "B"), LocalSettings(), FakePhrases()) }
    throws<IllegalArgumentException>("demasiados") { LocalGame((1..11).map { "P$it" }, LocalSettings(), FakePhrases()) }
    check("nombres duplicados", LocalGame(listOf("Ana", "ana", "Ana"), LocalSettings(), FakePhrases()).names.toSet().size == 3)
    // frases con una sola categoría fácil (2 frases) y 5 jugadores: debe completar el reparto
    val small = LocalGame((1..5).map { "P$it" }, LocalSettings(categories = setOf(Category.FOOD), difficulty = Difficulty.EASY), FakePhrases(), Random(3))
    check("reparto con pool pequeño", small.playerCount == 5)

    drawingChecks()
    recordChecks()
    monetizationChecks()

    println("checks=$checks failures=$failures")
    if (failures > 0) kotlin.system.exitProcess(1)
}

private fun playFull(n: Int, vectors: Map<String, Any?>) {
    val names = (0 until n).map { "P$it" }
    val rounds = if (n == 4) 2 else 1
    val game = LocalGame(names, LocalSettings(rounds = rounds), FakePhrases(), Random(n))
    val exposedBeforeStep2 = mutableListOf<String>()   // textos de frase vistos por jugadores en pasos >= 2
    var turnsPlayed = 0
    val phraseTexts = mutableSetOf<String>()
    var allRevealsOk = true
    while (true) {
        when (val v = game.view()) {
            is GameView.Handoff -> {
                // La pantalla de relevo no puede llevar ningún contenido: solo nombre y metadatos.
                check("handoff n=$n nombre", v.playerName == names[v.seat])
                game.startTurn()
            }
            is GameView.Turn -> {
                check("source step n=$n", v.source.step == v.step - 1)
                check("source tipo n=$n", v.source.type == Engine.kindForStep(v.step - 1))
                if (v.step >= 2 && v.source.type == StepKind.PHRASE) allRevealsOk = false
                if (v.step >= 2) v.source.text?.let { if (it.startsWith("FRASE-")) exposedBeforeStep2 += it }
                // nadie ve una frase suya: la cadena de un asiento nunca es la propia
                check("no su cadena n=$n", Engine.chainForSeat(v.seat, v.step, n) != v.seat)
                if (v.step == 1) v.source.text?.let { phraseTexts += it }
                if (v.kind == StepKind.DRAW) game.submit(Submission.Drawing(listOf(Stroke("#000000", 0.02f, floatArrayOf(0f, 0f, 1f, 1f)))))
                else game.submit(Submission.Text("T${v.step}-${v.playerName}"))
                turnsPlayed++
            }
            is GameView.Reveal -> {
                val steps = Engine.effectiveSteps(n, 0)
                check("chains n=$n", v.chains.size == n)
                val plan = vectors[n.toString()].asMap()["plan"].asList()
                for (c in v.chains) {
                    check("len n=$n", c.entries.size == steps + 1)
                    val authors = mutableSetOf<Int>()
                    c.entries.forEachIndexed { i, e ->
                        check("step order", e.step == i)
                        if (i > 0) {
                            check("autor no repetido n=$n", authors.add(e.authorSeat!!))
                            val expectedChain = (plan[i - 1].asList()[e.authorSeat!!] as Double).toInt()
                            check("vector chain n=$n s=$i", expectedChain == c.index)
                            if (e.type == StepKind.GUESS) check("texto", e.text == "T$i-${names[e.authorSeat]}")
                            else check("trazos", e.strokes?.size == 1)
                        }
                    }
                    check("dueño no juega su cadena n=$n", !authors.contains(c.index))
                }
                game.nextRound()
            }
            is GameView.Finished -> {
                check("history n=$n", v.history.size == rounds)
                break
            }
        }
    }
    check("turnos n=$n", turnsPlayed == n * Engine.effectiveSteps(n, 0) * rounds) { "$turnsPlayed" }
    check("ninguna frase original vista tras el paso 1 n=$n", exposedBeforeStep2.isEmpty() && allRevealsOk) { "$exposedBeforeStep2" }
    check("frases distintas n=$n", phraseTexts.size >= n)
}

private fun drawingChecks() {
    val b = DrawingBoard()
    check("vacío", b.isEmpty && !b.canUndo)
    b.begin(0.1f, 0.1f); b.move(0.5f, 0.5f); b.move(0.5001f, 0.5001f); b.move(0.9f, 0.9f); b.end()
    check("pincel 3 puntos (el cercano se descarta)", b.strokes.size == 1 && b.strokes[0].points.size == 6) { b.strokes.toString() }
    b.tool = Tool.LINE; b.color = "#E63946"
    b.begin(0f, 0f); b.move(0.3f, 0.3f); b.move(0.6f, 0.2f); b.end()
    check("línea = 2 puntos, final móvil", b.strokes[1].points.contentEquals(floatArrayOf(0f, 0f, 0.6f, 0.2f)) && b.strokes[1].color == "#E63946")
    b.begin(0.5f, 0.5f); b.end()
    check("línea sin arrastrar no se guarda", b.strokes.size == 2)
    b.tool = Tool.ERASER; b.width = 0.02f
    b.begin(0.2f, 0.2f); b.end()
    check("borrador blanco y más grueso", b.strokes[2].color == "#FFFFFF" && b.strokes[2].width > 0.02f && b.strokes[2].points.size == 2)
    b.tool = Tool.PEN
    check("coordenadas recortadas", run { b.begin(-3f, 9f); b.end(); b.strokes.last().points.contentEquals(floatArrayOf(0f, 1f)) })
    val n = b.strokes.size
    check("deshacer", b.undo() && b.strokes.size == n - 1)
    b.clear()
    check("limpiar", b.strokes.isEmpty() && b.canUndo)
    check("deshacer tras limpiar restaura", b.undo() && b.strokes.size == n - 1)
    b.begin(0.3f, 0.3f); b.move(0.6f, 0.6f)
    check("snapshot incluye trazo en curso", b.snapshot().size == b.strokes.size + 1)
    b.end()
    b.clear(); b.begin(0.1f, 0.1f); b.end()
    check("nuevo trazo invalida la recuperación", b.strokes.size == 1 && run { b.undo(); b.undo() } == false)
    // límite de trazos
    val c = DrawingBoard(); var ok = 0
    repeat(DrawingBoard.MAX_STROKES + 20) { if (c.begin(0.1f, 0.1f)) { c.end(); ok++ } }
    check("límite de trazos", ok == DrawingBoard.MAX_STROKES && c.strokes.size == DrawingBoard.MAX_STROKES)
    // lo que sale del lienzo es válido para el protocolo del servidor
    check("snapshot serializable", StrokeCodec.decode(StrokeCodec.encode(b.snapshot())) == b.snapshot())
}

private fun recordChecks() {
    val g = LocalGame(listOf("Ana \"la\" Ñ", "Bob", "Cé😀"), LocalSettings(rounds = 1), FakePhrases(), Random(9))
    while (g.view() !is GameView.Reveal) {
        when (val v = g.view()) {
            is GameView.Handoff -> g.startTurn()
            is GameView.Turn -> if (v.kind == StepKind.DRAW)
                g.submit(Submission.Drawing(listOf(Stroke("#E63946", 0.0125f, floatArrayOf(0.1f, 0.2f, 0.7f, 0.9f)))))
            else g.submit(Submission.Text("línea\ncon \"comillas\" y emoji 😀"))
            else -> error("unexpected")
        }
    }
    // un turno omitido también debe sobrevivir al guardado
    val rec = GameRecord("id-1", 1_700_000_000_123L, "es", g.names, g.history)
    val back = GameRecordCodec.decode(GameRecordCodec.encode(rec))
    check("record roundtrip", back == rec) { GameRecordCodec.encode(rec).take(200) }
    val skipped = RevealChain(0, "A", listOf(RevealEntry(0, StepKind.PHRASE, null, "A", "f", null, false),
        RevealEntry(1, StepKind.DRAW, 1, "B", null, emptyList(), true)))
    val r2 = GameRecord("x", 1L, "en", listOf("A", "B", "C"), listOf(listOf(skipped)))
    check("record con omitidos", GameRecordCodec.decode(GameRecordCodec.encode(r2)) == r2)
    throws<IllegalArgumentException>("versión desconocida") { GameRecordCodec.decode("""{"v":99}""") }
}

private fun monetizationChecks() {
    val hex = Regex("^#[0-9A-F]{6}$")
    for (p in Palette.values()) {
        check("paleta ${p.key}: 10 colores únicos y válidos", p.colors.size == 10 && p.colors.toSet().size == 10 && p.colors.all { hex.matches(it) })
        val dark = p.colors.any { c -> val r = c.substring(1, 3).toInt(16); val g = c.substring(3, 5).toInt(16); val b = c.substring(5, 7).toInt(16); (0.299 * r + 0.587 * g + 0.114 * b) < 100 }
        check("paleta ${p.key} tiene un color oscuro para contornos", dark)
        check("paleta ${p.key} sin blanco (el blanco es el borrador)", "#FFFFFF" !in p.colors)
        val b = DrawingBoard(p.colors)
        check("tablero usa la paleta ${p.key}", b.color == p.colors[0] && b.palette == p.colors)
    }
    check("solo la clásica es gratis", Palette.values().filter { it.freeByDefault } == listOf(Palette.CLASSIC))
    check("fromKey desconocida = clásica", Palette.fromKey("zzz") == Palette.CLASSIC && Palette.fromKey("neon") == Palette.NEON && Palette.fromKey(null) == Palette.CLASSIC)

    var e = Entitlements()
    check("neon bloqueada", !e.isUnlocked(Palette.NEON))
    check("no se selecciona lo bloqueado", e.select(Palette.NEON).selected == Palette.CLASSIC)
    e = e.unlock(Palette.NEON).select(Palette.NEON)
    check("desbloquear y seleccionar", e.isUnlocked(Palette.NEON) && e.selected == Palette.NEON && !e.isUnlocked(Palette.PASTEL))
    val removed = Entitlements(adsRemoved = true)
    check("quitar anuncios desbloquea todas", Palette.values().all { removed.isUnlocked(it) })
    check("normaliza si se pierde el desbloqueo", Entitlements(selected = Palette.EARTH).normalized().selected == Palette.CLASSIC)

    // Política de intersticiales: reloj inyectado, 1 de cada 2 partidas, 4 min entre anuncios, 60 s de gracia
    val m = 60_000L
    var pol = AdPolicy()
    check("1ª partida: no", !pol.onGameFinished(10 * m, false, true, true))
    check("2ª partida: sí", pol.onGameFinished(11 * m, false, true, true))
    check("3ª y 4ª: no (cadencia)", !pol.onGameFinished(12 * m, false, true, true) && !pol.onGameFinished(13 * m, false, true, true))
    check("5ª dentro de 4 min del último: no", !pol.onGameFinished(14 * m, false, true, true))
    check("6ª pasados 4 min: sí", pol.onGameFinished(15 * m + 1, false, true, true))
    pol = AdPolicy()
    check("quitar anuncios: nunca", (1..10).none { pol.onGameFinished(it * 10 * m, true, true, true) })
    pol = AdPolicy()
    check("sin consentimiento: nunca", (1..10).none { pol.onGameFinished(it * 10 * m, false, false, true) })
    pol = AdPolicy()
    pol.onGameFinished(10 * m, false, true, false)
    check("anuncio no cargado no cuenta como mostrado; la siguiente sí", pol.onGameFinished(11 * m, false, true, false).not() && pol.onGameFinished(12 * m, false, true, true))
    pol = AdPolicy(startedAtMs = 100 * m)
    pol.onGameFinished(100 * m + 1000, false, true, true)
    check("gracia tras arrancar la app", !pol.onGameFinished(100 * m + 2000, false, true, true) && pol.onGameFinished(102 * m, false, true, true))
}
