package com.doodledisaster.app.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doodledisaster.app.R
import android.net.Uri
import android.widget.Toast
import com.doodledisaster.app.BuildConfig
import com.doodledisaster.app.data.AppPrefs
import com.doodledisaster.app.data.tick
import com.doodledisaster.app.monetization.MonetizationViewModel
import com.doodledisaster.app.online.OnlineViewModel
import com.doodledisaster.app.util.findActivity
import com.doodledisaster.app.ui.Art
import com.doodledisaster.app.ui.ArtImage
import com.doodledisaster.app.ui.components.*
import com.doodledisaster.app.ui.theme.DD
import com.doodledisaster.core.*
import com.doodledisaster.core.online.*
import kotlinx.coroutines.delay

@Composable
private fun errorText(code: String) = stringResource(
    when (code) {
        "room_not_found" -> R.string.online_error_room_not_found
        "room_full" -> R.string.online_error_room_full
        "game_in_progress" -> R.string.online_error_game_in_progress
        "not_enough_players" -> R.string.online_error_not_enough_players
        "rate_limited" -> R.string.online_error_rate_limited
        "banned" -> R.string.online_error_banned
        "kicked" -> R.string.mod_removed
        "expired" -> R.string.online_closed_expired
        "connection_failed" -> R.string.online_closed_connection
        "connection_lost" -> R.string.online_closed_lost
        else -> R.string.online_error_generic
    }
)

// ───────────────────────── Entrada: crear o unirse ─────────────────────────

@Composable
fun OnlineEntryScreen(vm: OnlineViewModel, onBack: () -> Unit, onEntered: () -> Unit) {
    val ctx = LocalContext.current
    val lang = currentAppLang()
    var name by rememberSaveable { mutableStateOf(AppPrefs.playerName(ctx)) }
    var code by rememberSaveable { mutableStateOf("") }
    val busy = vm.status == ConnectionStatus.CONNECTING || vm.status == ConnectionStatus.RECONNECTING
    // Términos de uso: hay que aceptarlos una vez antes de crear o unirse a una sala (política de contenido de usuarios).
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val gate = { action: () -> Unit -> if (AppPrefs.termsAccepted(ctx)) action() else pending = action }
    LaunchedEffect(vm.state?.code) { if (vm.state != null) onEntered() }

    ScreenScaffold(stringResource(R.string.online_title), onBack, stringResource(R.string.common_back)) {
        SectionTitle(stringResource(R.string.online_your_name))
        OutlinedTextField(name, { name = it.take(16) }, Modifier.fillMaxWidth(), singleLine = true)

        Spacer(Modifier.height(20.dp))
        CartoonButton(stringResource(R.string.online_create), { gate { vm.create(name, lang) } }, Modifier.fillMaxWidth(), DD.Tomato, enabled = !busy)

        SectionTitle(stringResource(R.string.online_join_title))
        OutlinedTextField(
            code, { code = it.filter { c -> c.isLetterOrDigit() }.uppercase().take(5) }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(stringResource(R.string.online_code_hint)) },
            textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center, letterSpacing = 6.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        )
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.online_join), { gate { vm.join(code, name) } }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink, enabled = !busy && code.length == 5)

        Spacer(Modifier.height(16.dp))
        if (busy) Text(stringResource(R.string.online_connecting), style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
        val msg = vm.error ?: vm.closedReason?.takeIf { it != "left" }
        if (msg != null) Text(errorText(msg), color = DD.Tomato, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        LaunchedEffect(msg) { if (msg != null) { delay(4000); vm.consumeError(); if (vm.state == null) vm.consumeClosed() } }
    }
    pending?.let { action ->
        val missing = stringResource(R.string.terms_missing)
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.terms_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.terms_body))
                    TextButton({
                        if (BuildConfig.TERMS_URL.isBlank()) Toast.makeText(ctx, missing, Toast.LENGTH_LONG).show()
                        else ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.TERMS_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text(stringResource(R.string.terms_link)) }
                }
            },
            confirmButton = { TextButton({ AppPrefs.setTermsAccepted(ctx); pending = null; action() }) { Text(stringResource(R.string.terms_accept)) } },
            dismissButton = { TextButton({ pending = null }) { Text(stringResource(R.string.terms_decline)) } },
        )
    }
}

// ───────────────────────── Contenedor de la sala ─────────────────────────

@Composable
fun OnlineRoomHost(vm: OnlineViewModel, mon: MonetizationViewModel, onExit: () -> Unit) {
    val st = vm.state
    val activity = LocalContext.current.findActivity()
    var confirmLeave by remember { mutableStateOf(false) }
    BackHandler { confirmLeave = true }
    // Moderación: jugador sobre el que se abrió el menú (id, nombre)
    var options by remember { mutableStateOf<Pair<String, String>?>(null) }
    val reportThanks = stringResource(R.string.mod_report_sent)
    val ctx = LocalContext.current
    LaunchedEffect(vm.reportSent) { if (vm.reportSent) { Toast.makeText(ctx, reportThanks, Toast.LENGTH_SHORT).show(); vm.consumeReportSent() } }

    val closed = vm.closedReason
    if (closed != null && closed != "left") {
        AlertDialog(
            onDismissRequest = {},
            text = { Text(errorText(closed)) },
            confirmButton = { TextButton({ vm.consumeClosed(); onExit() }) { Text(stringResource(R.string.common_ok)) } },
        )
    }
    if (st == null) {
        // Reanudando una sala guardada: se espera el primer estado del servidor.
        ScreenScaffold(null, null) {
            Spacer(Modifier.height(80.dp))
            ArtImage(Art.mascotHandoff, Modifier.size(160.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.online_connecting), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            when (st.phase) {
                "lobby" -> OnlineLobbyScreen(vm, st) { id, n -> options = id to n }
                "turn" -> {
                    val t = st.turn
                    if (t == null) WaitingScreen(st, stringResource(R.string.online_waiting_others)) { id, n -> options = id to n }
                    else OnlineTurnScreen(vm, st, t) { id, n -> options = id to n }
                }
                "reveal" -> OnlineRevealScreen(vm, st) { id, n -> options = id to n }
                else -> OnlineFinishedScreen(
                    st,
                    onBackToLobby = { mon.showInterstitialThen(activity) { vm.playAgain() } },
                    onLeave = { mon.showInterstitialThen(activity) { vm.leave(); onExit() } },
                )
            }
            if (vm.status == ConnectionStatus.RECONNECTING || vm.status == ConnectionStatus.CONNECTING) {
                Box(Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(8.dp)) {
                    CartoonCard(color = DD.Sun) { Text(stringResource(R.string.online_reconnecting), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
    options?.let { (id, name) ->
        PlayerOptionsDialog(
            name = name, isHost = vm.state?.you?.isHost == true, hidden = id in vm.hiddenIds,
            onReport = { reason -> vm.report(id, reason) }, onToggleHide = { vm.toggleHidden(id) },
            onRemove = { vm.kick(id) }, onDismiss = { options = null },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.online_leave)) },
            text = { Text(stringResource(R.string.online_leave_message)) },
            confirmButton = { TextButton({ confirmLeave = false; vm.leave(); onExit() }) { Text(stringResource(R.string.exit_confirm)) } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

// ───────────────────────── Sala de espera ─────────────────────────

@Composable
fun OnlineLobbyScreen(vm: OnlineViewModel, st: OnlineState, onOptions: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val s = st.settings
    val isHost = st.you.isHost
    val connected = st.players.count { it.connected && !it.gone }
    val maxPairs = Engine.maxPairsFor(maxOf(connected, MIN_PLAYERS))
    val shareMsg = stringResource(R.string.online_share_message, st.code)
    val shareTitle = stringResource(R.string.online_share_code)

    ScreenScaffold(null, null) {
        CartoonCard(Modifier.fillMaxWidth(), DD.Sun) {
            Text(stringResource(R.string.online_code_hint), style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text(st.code, style = MaterialTheme.typography.displayLarge, letterSpacing = 8.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        Spacer(Modifier.height(10.dp))
        CartoonButton(shareTitle, {
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, shareMsg) }
            ctx.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), DD.Sky)

        SectionTitle(stringResource(R.string.online_players_count, st.players.size, s.maxPlayers))
        st.players.forEach { p ->
            CartoonCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), if (p.connected) Color.White else Color(0xFFE9E3D2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (p.isHost) Text("👑 " + stringResource(R.string.online_host_badge), style = MaterialTheme.typography.titleMedium)
                    if (p.id == st.you.id) Text("  · " + stringResource(R.string.online_you), style = MaterialTheme.typography.titleMedium)
                    if (!p.connected) Text("  · " + stringResource(R.string.online_offline), style = MaterialTheme.typography.titleMedium, color = DD.Tomato)
                    if (p.id != st.you.id) { Spacer(Modifier.width(8.dp)); CartoonChip("⋮", false, { onOptions(p.id, p.name) }, color = DD.Pink) }
                }
            }
        }

        if (isHost) {
            SectionTitle(stringResource(R.string.setup_turn_time))
            ChipRow(listOf(30, 60, 90, 120), { it == s.turnSeconds }, { stringResource(R.string.setup_seconds, it) }) { vm.updateSettings(mapOf("turnSeconds" to it)) }
            SectionTitle(stringResource(R.string.setup_rounds))
            ChipRow(listOf(1, 2, 3, 4, 5), { it == s.rounds }, { it.toString() }) { vm.updateSettings(mapOf("rounds" to it)) }
            SectionTitle(stringResource(R.string.setup_pairs))
            val shownPairs = if (s.turnPairs == 0) 0 else minOf(s.turnPairs, maxPairs)
            ChipRow(listOf(0) + (1..maxPairs), { it == shownPairs }, { if (it == 0) stringResource(R.string.setup_pairs_auto) else it.toString() }) { vm.updateSettings(mapOf("turnPairs" to it)) }
            SectionTitle(stringResource(R.string.setup_difficulty))
            ChipGrid(listOf<Difficulty?>(null, Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD), 2, { (it?.key ?: "mixed") == s.difficulty }, { difficultyLabel(it) }) {
                vm.updateSettings(mapOf("difficulty" to (it?.key ?: "mixed")))
            }
            SectionTitle(stringResource(R.string.setup_categories))
            ChipGrid(Category.values().toList(), 2, { it.key in s.categories }, { categoryLabel(it) }) { c ->
                val next = if (c.key in s.categories) s.categories - c.key else s.categories + c.key
                if (next.isNotEmpty()) vm.updateSettings(mapOf("categories" to next))
            }
            SectionTitle(stringResource(R.string.setup_phrase_language))
            ChipGrid(LANGUAGES, 3, { it.first == s.lang }, { it.second }) { vm.updateSettings(mapOf("lang" to it.first)) }
            Spacer(Modifier.height(20.dp))
            if (connected < MIN_PLAYERS) Text(stringResource(R.string.online_need_players), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            CartoonButton(stringResource(R.string.setup_start), { view.tick(); vm.startGame() }, Modifier.fillMaxWidth(), DD.Tomato, enabled = connected >= MIN_PLAYERS)
            vm.error?.let { Text(errorText(it), color = DD.Tomato, modifier = Modifier.padding(top = 6.dp)); LaunchedEffect(it) { delay(3000); vm.consumeError() } }
        } else {
            Spacer(Modifier.height(16.dp))
            Text(
                "${stringResource(R.string.setup_seconds, s.turnSeconds)} · ${stringResource(R.string.setup_rounds)} ${s.rounds} · " +
                    (LANGUAGES.firstOrNull { it.first == s.lang }?.second ?: s.lang),
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.online_waiting_host), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ───────────────────────── Turno ─────────────────────────

@Composable
fun OnlineTurnScreen(vm: OnlineViewModel, st: OnlineState, turn: OnlineTurn, onOptions: (String, String) -> Unit) {
    if (turn.submitted) { WaitingScreen(st, stringResource(R.string.online_waiting_others), sentBadge = true, onOptions = onOptions); return }
    val key = Triple(turn.round, turn.step, st.you.id)
    // Tiempo restante al abrir el turno (si se reconecta, la clave no cambia y el temporizador sigue su curso).
    val startMs = remember(key) { turn.remainingMs(System.nanoTime()) }
    TurnContent(
        key = key, kind = turn.kind, sourceText = turn.source.text, sourceStrokes = turn.source.strokes, sourceSkipped = turn.source.skipped,
        header = stringResource(R.string.handoff_round, turn.round, turn.rounds) + " · " + stringResource(R.string.handoff_step, turn.step, turn.steps),
        totalMs = turn.totalMs, startMs = startMs,
    ) { sub, timedOut ->
        when (sub) {
            // Si se acaba el tiempo con el contenido vacío no se envía nada: el servidor lo registra como omitido.
            is Submission.Drawing -> if (!(timedOut && sub.strokes.isEmpty())) vm.submitDrawing(turn.step, sub.strokes)
            is Submission.Text -> Engine.sanitizeText(sub.text)?.let { vm.submitText(turn.step, it) }
        }
    }
}

@Composable
fun WaitingScreen(st: OnlineState, message: String, sentBadge: Boolean = false, onOptions: (String, String) -> Unit) {
    ScreenScaffold(null, null) {
        Spacer(Modifier.height(24.dp))
        ArtImage(Art.mascotHandoff, Modifier.size(160.dp).align(Alignment.CenterHorizontally))
        if (sentBadge) Text(stringResource(R.string.online_submitted), style = MaterialTheme.typography.displayLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(message, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        st.players.filter { !it.gone }.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (p.submitted) "✅" else "✏️", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (!p.connected) Text(stringResource(R.string.online_offline), color = DD.Tomato)
                if (p.id != st.you.id) { Spacer(Modifier.width(8.dp)); CartoonChip("⋮", false, { onOptions(p.id, p.name) }, color = DD.Pink) }
            }
        }
    }
}

// ───────────────────────── Revelación y final ─────────────────────────

@Composable
fun OnlineRevealScreen(vm: OnlineViewModel, st: OnlineState, onOptions: (String, String) -> Unit) {
    val rv = st.reveal ?: return
    val view = LocalView.current
    val isHost = st.you.isHost
    // El anfitrión avanza una entrada cada vez; todos ven lo mismo. La frase inicial de la primera cadena siempre es visible.
    val total = rv.totalEntries
    val shownTotal = (rv.revealed + 1).coerceAtMost(total)
    var before = 0; var chainIdx = 0; var shownInChain = 0
    for ((i, c) in rv.chains.withIndex()) {
        if (shownTotal > before) { chainIdx = i; shownInChain = (shownTotal - before).coerceAtMost(c.entries.size) }
        before += c.entries.size
    }
    val chain = rv.chains[chainIdx]
    val scroll = rememberScrollState()
    val allShown = shownTotal >= total
    LaunchedEffect(shownTotal) { delay(350); scroll.animateScrollTo(scroll.maxValue) }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.reveal_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.reveal_chain_of, chain.ownerName), style = MaterialTheme.typography.headlineMedium)
        Text("${chainIdx + 1}/${rv.chains.size} · " + stringResource(R.string.handoff_round, st.gameRound ?: 1, st.gameRounds ?: 1), style = MaterialTheme.typography.bodyMedium)
        if (st.aborted) Text(stringResource(R.string.online_aborted), color = DD.Tomato, style = MaterialTheme.typography.bodyMedium)
        val isHidden = { e: RevealEntry -> e.authorId != null && e.authorId in vm.hiddenIds }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 12.dp)) {
            ChainContent(chain, shownInChain, hidden = isHidden, onEntryOptions = { e -> if (e.authorId != null && e.authorId != st.you.id) onOptions(e.authorId!!, e.authorName) })
        }
        Column(Modifier.padding(bottom = 8.dp)) {
            if (shownInChain >= chain.entries.size) ShareChainButton(chain, Modifier.fillMaxWidth(), hidden = isHidden)
            if (isHost) {
                if (!allShown) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CartoonButton(stringResource(R.string.reveal_next), { view.tick(); vm.reveal("next") }, Modifier.weight(2f), DD.Tomato)
                    CartoonButton(stringResource(R.string.reveal_show_all), { vm.reveal("all") }, Modifier.weight(1.4f), DD.Sun, DD.Ink)
                } else CartoonButton(
                    stringResource(if (rv.isLastRound) R.string.reveal_finish else R.string.reveal_next_round),
                    { view.tick(); vm.nextRound() }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink,
                )
            } else Text(
                stringResource(R.string.online_waiting_host_reveal), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
fun OnlineFinishedScreen(st: OnlineState, onBackToLobby: () -> Unit, onLeave: () -> Unit) {
    ScreenScaffold(null, null) {
        Spacer(Modifier.height(24.dp))
        ArtImage(Art.mascotReveal, Modifier.size(200.dp).align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.online_finished_title), style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        if (st.you.isHost) {
            CartoonButton(stringResource(R.string.online_back_to_lobby), onBackToLobby, Modifier.fillMaxWidth(), DD.Tomato)
        } else Text(stringResource(R.string.online_waiting_host), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.online_leave), onLeave, Modifier.fillMaxWidth(), DD.Sun, DD.Ink)
    }
}

/** Opciones de moderación sobre un jugador: denunciar (con motivo), ocultar su contenido y, si eres anfitrión, expulsarlo. */
@Composable
fun PlayerOptionsDialog(
    name: String, isHost: Boolean, hidden: Boolean,
    onReport: (String) -> Unit, onToggleHide: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit,
) {
    var reporting by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mod_player_options, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!reporting) {
                    CartoonButton(stringResource(R.string.mod_report), { reporting = true }, Modifier.fillMaxWidth(), DD.Pink)
                    CartoonButton(stringResource(if (hidden) R.string.mod_show else R.string.mod_hide), { onToggleHide(); onDismiss() }, Modifier.fillMaxWidth(), DD.Sun, DD.Ink)
                    if (isHost) CartoonButton(stringResource(R.string.mod_remove), { onRemove(); onDismiss() }, Modifier.fillMaxWidth(), DD.Tomato)
                } else {
                    listOf(
                        "offensive_text" to R.string.mod_report_offensive_text,
                        "offensive_drawing" to R.string.mod_report_offensive_drawing,
                        "harassment" to R.string.mod_report_harassment,
                    ).forEach { (code, label) ->
                        CartoonButton(stringResource(label), { onReport(code); onDismiss() }, Modifier.fillMaxWidth(), DD.Pink)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
