package com.doodledisaster.app.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodledisaster.app.R
import com.doodledisaster.app.data.tick
import com.doodledisaster.app.game.LocalGameViewModel
import com.doodledisaster.app.monetization.MonetizationViewModel
import com.doodledisaster.app.util.findActivity
import com.doodledisaster.app.share.ShareImage
import com.doodledisaster.app.share.ShareRow
import com.doodledisaster.app.ui.Art
import com.doodledisaster.app.ui.ArtImage
import com.doodledisaster.app.ui.components.*
import com.doodledisaster.app.ui.draw.*
import com.doodledisaster.app.ui.theme.DD
import com.doodledisaster.core.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Contenedor de la partida local: decide qué pantalla toca según LocalView. */
@Composable
fun GameHost(vm: LocalGameViewModel, mon: MonetizationViewModel, onExit: () -> Unit, onHistory: () -> Unit) {
    val view = vm.view
    val activity = LocalContext.current.findActivity()
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler(enabled = view != null && view !is GameView.Finished) { confirmExit = true }
    BackHandler(enabled = view is GameView.Finished) { onExit() }

    if (view == null) { // p. ej. el proceso se recreó: no hay partida que mostrar
        LaunchedEffect(Unit) { onExit() }
        return
    }
    AnimatedContent(
        targetState = view,
        transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(120)) },
        label = "game",
    ) { v ->
        when (v) {
            is GameView.Handoff -> HandoffScreen(v) { vm.startTurn() }
            is GameView.Turn -> TurnScreen(v) { sub, timedOut -> vm.submit(sub, timedOut) }
            is GameView.Reveal -> RevealScreen(v, onNextRound = { vm.nextRound() })
            is GameView.Finished -> FinishedScreen(
                // El anuncio (si toca) solo aparece aquí, al terminar la partida; la acción se ejecuta después.
                onPlayAgain = { mon.showInterstitialThen(activity) { vm.playAgain() } },
                onMenu = { mon.showInterstitialThen(activity, onExit) },
                onHistory = { mon.showInterstitialThen(activity, onHistory) },
            )
        }
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.exit_title)) },
            text = { Text(stringResource(R.string.exit_message)) },
            confirmButton = { TextButton({ confirmExit = false; onExit() }) { Text(stringResource(R.string.exit_confirm)) } },
            dismissButton = { TextButton({ confirmExit = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** "Pasa el teléfono": NO muestra ningún contenido de la partida. */
@Composable
fun HandoffScreen(v: GameView.Handoff, onReady: () -> Unit) {
    val view = LocalView.current
    ScreenScaffold(null, null) {
        Text(stringResource(R.string.handoff_round, v.round, v.rounds), style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.handoff_step, v.step, v.steps), style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
        ArtImage(Art.mascotHandoff, Modifier.size(180.dp).align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.handoff_pass), style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(v.playerName, style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), color = DD.Tomato)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(if (v.kind == StepKind.DRAW) R.string.handoff_will_draw else R.string.handoff_will_describe),
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Text(stringResource(R.string.handoff_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        Spacer(Modifier.height(16.dp))
        CartoonButton(stringResource(R.string.handoff_ready, v.playerName), { view.tick(); onReady() }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink)
    }
}

@Composable
fun TurnScreen(turn: GameView.Turn, onSubmit: (Submission?, Boolean) -> Unit) {
    TurnContent(
        key = Triple(turn.round, turn.step, turn.seat), kind = turn.kind,
        sourceText = turn.source.text, sourceStrokes = turn.source.strokes, sourceSkipped = turn.source.skipped,
        header = "${turn.playerName} · " + stringResource(R.string.handoff_step, turn.step, turn.steps),
        totalMs = turn.totalSeconds * 1000L, startMs = turn.totalSeconds * 1000L,
        onSubmit = onSubmit,
    )
}

/**
 * Pantalla de turno compartida por el modo local y el online: muestra la entrada previa (frase, texto o dibujo),
 * el lienzo o el campo de texto, y el temporizador. [startMs] es el tiempo que queda al abrir el turno.
 */
@Composable
fun TurnContent(
    key: Any, kind: StepKind, sourceText: String?, sourceStrokes: List<Stroke>?, sourceSkipped: Boolean,
    header: String, totalMs: Long, startMs: Long, onSubmit: (Submission, Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    val drawState = remember(key) { DrawingState(palette.colors) }
    var text by remember(key) { mutableStateOf("") }
    var done by remember(key) { mutableStateOf(false) }
    var leftMs by remember(key) { mutableLongStateOf(startMs) }
    val view = LocalView.current

    val send = rememberUpdatedState { timedOut: Boolean ->
        if (!done) {
            done = true
            onSubmit(if (kind == StepKind.DRAW) Submission.Drawing(drawState.board.snapshot()) else Submission.Text(text), timedOut)
        }
    }
    LaunchedEffect(key) {
        val endAt = SystemClock.elapsedRealtime() + startMs
        while (true) {
            leftMs = (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            if (leftMs == 0L) { send.value(true); break }
            delay(200)
        }
    }

    ScreenScaffold(null, null) {
        val secs = ((leftMs + 999) / 1000).toInt()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(
                progress = { (leftMs.toFloat() / totalMs).coerceIn(0f, 1f) }, modifier = Modifier.weight(1f).height(12.dp),
                color = if (secs <= 10) DD.Tomato else DD.Mint, trackColor = Color.White,
            )
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.setup_seconds, secs), style = MaterialTheme.typography.titleLarge)
        }
        Text(header, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))

        if (kind == StepKind.DRAW) {
            Text(stringResource(R.string.turn_draw_prompt), style = MaterialTheme.typography.titleMedium)
            CartoonCard(Modifier.fillMaxWidth().padding(vertical = 6.dp), DD.Sun) {
                val t = if (sourceSkipped) stringResource(R.string.turn_missing_text) else sourceText.orEmpty()
                Text(t, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(6.dp))
            DrawingCanvas(drawState)
            Spacer(Modifier.height(10.dp))
            DrawingToolbar(drawState)
            Spacer(Modifier.height(14.dp))
            CartoonButton(stringResource(R.string.turn_send), { view.tick(); send.value(false) }, Modifier.fillMaxWidth(), DD.Tomato, enabled = !done)
        } else {
            Text(stringResource(R.string.turn_guess_prompt), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (sourceSkipped) {
                CartoonCard(Modifier.fillMaxWidth(), Color(0xFFE9E3D2)) {
                    Text(stringResource(R.string.turn_blank_source), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            } else StrokesView(sourceStrokes.orEmpty())
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(Engine.MAX_TEXT_LENGTH) }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.turn_guess_hint)) }, minLines = 2, maxLines = 4,
            )
            Spacer(Modifier.height(14.dp))
            CartoonButton(
                stringResource(R.string.turn_send), { view.tick(); send.value(false) }, Modifier.fillMaxWidth(), DD.Tomato,
                enabled = !done && Engine.sanitizeText(text) != null,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ───────────────────────── Revelación ─────────────────────────

@Composable
private fun entryLabel(e: RevealEntry, isFinal: Boolean): String {
    val base = when (e.type) {
        StepKind.PHRASE -> stringResource(R.string.reveal_original) + " · " + stringResource(R.string.reveal_received_by, e.authorName)
        StepKind.DRAW -> stringResource(R.string.reveal_drew, e.authorName)
        StepKind.GUESS -> stringResource(R.string.reveal_guessed, e.authorName)
    }
    return if (isFinal) "🏁 " + stringResource(R.string.reveal_final) + " · " + base else base
}

@Composable
fun rememberShareRows(chain: RevealChain, hidden: (RevealEntry) -> Boolean = { false }): List<ShareRow> {
    val hiddenText = stringResource(R.string.mod_hidden_content)
    val missing = stringResource(R.string.turn_missing_text)
    val blank = stringResource(R.string.turn_blank_source)
    return chain.entries.mapIndexed { i, e ->
        if (hidden(e)) ShareRow(entryLabel(e, i == chain.entries.lastIndex && i > 0), hiddenText, null)
        else ShareRow(
            entryLabel(e, i == chain.entries.lastIndex && i > 0),
            if (e.type == StepKind.DRAW) null else (if (e.skipped) missing else e.text.orEmpty()),
            if (e.type == StepKind.DRAW) (if (e.skipped) null else e.strokes.orEmpty()) else null,
        ).let { if (e.type == StepKind.DRAW && e.skipped) it.copy(text = blank) else it }
    }
}

/** Entradas de una cadena hasta [shown], cada una con su animación de aparición. */
@Composable
fun ChainContent(
    chain: RevealChain, shown: Int,
    /** true = el usuario ocultó a este autor (moderación). */
    hidden: (RevealEntry) -> Boolean = { false },
    /** Si no es null, cada entrada de un jugador muestra un botón ⚑ con opciones (denunciar, ocultar...). */
    onEntryOptions: ((RevealEntry) -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        chain.entries.forEachIndexed { i, e ->
            if (i < shown) {
                val appear = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(
                    visibleState = appear,
                    enter = fadeIn(tween(200)) + scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy), initialScale = 0.6f) +
                        slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 3 },
                ) {
                    val isFinal = i == chain.entries.lastIndex && i > 0
                    Column {
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(entryLabel(e, isFinal), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (onEntryOptions != null && e.type != StepKind.PHRASE && e.authorId != null) {
                                CartoonChip("⚑", false, { onEntryOptions(e) }, color = DD.Pink)
                            }
                        }
                        if (hidden(e)) {
                            CartoonCard(Modifier.fillMaxWidth(), Color(0xFFE9E3D2)) {
                                Text(stringResource(R.string.mod_hidden_content), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            }
                        } else if (e.type == StepKind.DRAW) {
                            if (e.skipped) CartoonCard(Modifier.fillMaxWidth(), Color(0xFFE9E3D2)) {
                                Text(stringResource(R.string.turn_blank_source), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            } else StrokesView(e.strokes.orEmpty())
                        } else {
                            CartoonCard(Modifier.fillMaxWidth(), if (isFinal) DD.Sun else Color.White) {
                                Text(
                                    if (e.skipped) stringResource(R.string.turn_missing_text) else e.text.orEmpty(),
                                    style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShareChainButton(chain: RevealChain, modifier: Modifier = Modifier, hidden: (RevealEntry) -> Boolean = { false }) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = rememberShareRows(chain, hidden)
    val title = stringResource(R.string.reveal_chain_of, chain.ownerName)
    val chooser = stringResource(R.string.reveal_share)
    val footer = stringResource(R.string.app_name)
    val failed = stringResource(R.string.reveal_share_failed)
    var busy by remember { mutableStateOf(false) }
    CartoonButton(chooser, {
        if (busy) return@CartoonButton
        busy = true
        scope.launch {
            val ok = ShareImage.share(ctx, chooser, title, rows, footer)
            if (!ok) android.widget.Toast.makeText(ctx, failed, android.widget.Toast.LENGTH_SHORT).show()
            busy = false
        }
    }, modifier, DD.Sky, enabled = !busy)
}

private val REACTIONS = listOf("😂", "🤯", "😍", "👏")

@Composable
fun ReactionsRow(counts: SnapshotStateList<Int>) {
    val view = LocalView.current
    Column {
        Text(stringResource(R.string.reveal_reactions), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            REACTIONS.forEachIndexed { i, emoji ->
                CartoonChip(if (counts[i] > 0) "$emoji ${counts[i]}" else emoji, counts[i] > 0, { counts[i] = counts[i] + 1; view.tick() }, Modifier.weight(1f), color = DD.Pink)
            }
        }
    }
}

@Composable
fun RevealScreen(v: GameView.Reveal, onNextRound: () -> Unit) {
    val view = LocalView.current
    var chainIdx by remember(v.round) { mutableIntStateOf(0) }
    val chain = v.chains[chainIdx]
    var shown by remember(v.round, chainIdx) { mutableIntStateOf(1) }
    val scroll = rememberScrollState()
    val reactions = remember(v.round, chainIdx) { mutableStateListOf(0, 0, 0, 0) }
    val allShown = shown >= chain.entries.size
    LaunchedEffect(shown, chainIdx) { delay(350); scroll.animateScrollTo(scroll.maxValue) }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.reveal_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.reveal_chain_of, chain.ownerName), style = MaterialTheme.typography.headlineMedium)
        Text("${chainIdx + 1}/${v.chains.size} · " + stringResource(R.string.handoff_round, v.round, v.rounds), style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 12.dp)) {
            ChainContent(chain, shown)
            if (allShown) { Spacer(Modifier.height(16.dp)); ReactionsRow(reactions) }
        }
        Column(Modifier.padding(bottom = 8.dp)) {
            if (!allShown) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CartoonButton(stringResource(R.string.reveal_next), { view.tick(); shown++ }, Modifier.weight(2f), DD.Tomato)
                    CartoonButton(stringResource(R.string.reveal_show_all), { shown = chain.entries.size }, Modifier.weight(1.4f), DD.Sun, DD.Ink)
                }
            } else {
                ShareChainButton(chain, Modifier.fillMaxWidth())
                val last = chainIdx == v.chains.lastIndex
                CartoonButton(
                    stringResource(if (!last) R.string.reveal_next_chain else if (!v.isLastRound) R.string.reveal_next_round else R.string.reveal_finish),
                    { view.tick(); if (!last) chainIdx++ else onNextRound() }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink,
                )
            }
        }
    }
}

@Composable
fun FinishedScreen(onPlayAgain: () -> Unit, onMenu: () -> Unit, onHistory: () -> Unit) {
    ScreenScaffold(null, null) {
        Spacer(Modifier.height(24.dp))
        ArtImage(Art.mascotReveal, Modifier.size(200.dp).align(Alignment.CenterHorizontally))
        Text("🏁", style = MaterialTheme.typography.displayLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(24.dp))
        CartoonButton(stringResource(R.string.reveal_play_again), onPlayAgain, Modifier.fillMaxWidth(), DD.Tomato)
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.menu_history), onHistory, Modifier.fillMaxWidth(), DD.Sky)
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.reveal_main_menu), onMenu, Modifier.fillMaxWidth(), DD.Sun, DD.Ink)
    }
}
