package com.doodledisaster.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.doodledisaster.app.BuildConfig
import com.doodledisaster.app.R
import com.doodledisaster.app.data.AppPrefs
import com.doodledisaster.app.data.tick
import com.doodledisaster.app.game.LocalGameViewModel
import com.doodledisaster.app.monetization.MonetizationViewModel
import com.doodledisaster.app.util.findActivity
import com.doodledisaster.app.ui.Art
import com.doodledisaster.app.ui.ArtImage
import com.doodledisaster.app.ui.components.*
import com.doodledisaster.app.ui.theme.DD
import com.doodledisaster.core.*
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val t = rememberInfiniteTransition(label = "splash")
    val wobble by t.animateFloat(-4f, 4f, infiniteRepeatable(tween(500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "wobble")
    val pulse by t.animateFloat(0.96f, 1.04f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    LaunchedEffect(Unit) { delay(1600); onDone() }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        ArtImage(Art.logo, Modifier.fillMaxWidth(0.85f).rotate(wobble).scale(pulse))
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.tagline), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun HomeScreen(onPlay: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit, onCredits: () -> Unit) {
    ScreenScaffold(null, null) {
        Spacer(Modifier.height(8.dp))
        ArtImage(Art.logo, Modifier.fillMaxWidth(0.8f).align(Alignment.CenterHorizontally))
        ArtImage(Art.mascotHome, Modifier.size(170.dp).align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(12.dp))
        CartoonButton(stringResource(R.string.menu_play), onPlay, Modifier.fillMaxWidth(), DD.Tomato)
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.menu_history), onHistory, Modifier.fillMaxWidth(), DD.Sky)
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.menu_settings), onSettings, Modifier.fillMaxWidth(), DD.Mint, DD.Ink)
        Spacer(Modifier.height(10.dp))
        CartoonButton(stringResource(R.string.menu_credits), onCredits, Modifier.fillMaxWidth(), DD.Sun, DD.Ink)
    }
}

@Composable
fun ModeSelectScreen(
    onBack: () -> Unit, onLocal: () -> Unit, onOnline: () -> Unit,
    savedRoomCode: String? = null, onRejoin: () -> Unit = {},
) {
    ScreenScaffold(stringResource(R.string.mode_title), onBack, stringResource(R.string.common_back)) {
        Spacer(Modifier.height(8.dp))
        if (savedRoomCode != null) {
            CartoonCard(Modifier.fillMaxWidth(), DD.Mint, onClick = onRejoin) {
                Text(stringResource(R.string.online_rejoin, savedRoomCode), style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(14.dp))
        }
        CartoonCard(Modifier.fillMaxWidth(), DD.Sun, onClick = onLocal) {
            Text(stringResource(R.string.mode_local), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.mode_local_desc), style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(14.dp))
        CartoonCard(Modifier.fillMaxWidth(), DD.Sky.copy(alpha = 0.35f), onClick = onOnline) {
            Text(stringResource(R.string.mode_online), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.mode_online_desc), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun SetupScreen(vm: LocalGameViewModel, onBack: () -> Unit, onStarted: () -> Unit) {
    val s = vm.setup
    val lang = currentAppLang()
    val view = LocalView.current
    val maxPairs = Engine.maxPairsFor(s.names.size)
    ScreenScaffold(stringResource(R.string.setup_title), onBack, stringResource(R.string.common_back)) {
        SectionTitle(stringResource(R.string.setup_players))
        s.names.forEachIndexed { i, n ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = n, singleLine = true, modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.setup_player_hint, i + 1)) },
                    onValueChange = { v -> vm.setup = vm.setup.copy(names = vm.setup.names.toMutableList().also { it[i] = v.take(16) }) },
                )
                if (s.names.size > MIN_PLAYERS) {
                    Spacer(Modifier.width(8.dp))
                    val rm = stringResource(R.string.setup_remove_player)
                    CartoonChip("✕", false, {
                        view.tick(); vm.setup = vm.setup.copy(names = vm.setup.names.toMutableList().also { it.removeAt(i) })
                    }, Modifier.semantics { contentDescription = rm }, color = DD.Pink)
                }
            }
        }
        if (s.names.size == MIN_PLAYERS) Text(stringResource(R.string.setup_min_players), style = MaterialTheme.typography.bodyMedium)
        if (s.names.size < MAX_PLAYERS) {
            Spacer(Modifier.height(6.dp))
            CartoonButton(stringResource(R.string.setup_add_player), { vm.setup = vm.setup.copy(names = vm.setup.names + "") }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink)
        }

        SectionTitle(stringResource(R.string.setup_turn_time))
        ChipRow(listOf(30, 60, 90, 120), { it == s.turnSeconds }, { stringResource(R.string.setup_seconds, it) }) { vm.setup = vm.setup.copy(turnSeconds = it) }

        SectionTitle(stringResource(R.string.setup_rounds))
        ChipRow(listOf(1, 2, 3, 4, 5), { it == s.rounds }, { it.toString() }) { vm.setup = vm.setup.copy(rounds = it) }

        SectionTitle(stringResource(R.string.setup_pairs))
        val pairOptions = listOf(0) + (1..maxPairs)
        val shownPairs = if (s.pairs == 0) 0 else minOf(s.pairs, maxPairs)
        ChipRow(pairOptions, { it == shownPairs }, { if (it == 0) stringResource(R.string.setup_pairs_auto) else it.toString() }) { vm.setup = vm.setup.copy(pairs = it) }

        SectionTitle(stringResource(R.string.setup_difficulty))
        ChipGrid(listOf<Difficulty?>(null, Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD), 2, { it == s.difficulty }, { difficultyLabel(it) }) { vm.setup = vm.setup.copy(difficulty = it) }

        SectionTitle(stringResource(R.string.setup_categories))
        ChipGrid(Category.values().toList(), 2, { it in s.categories }, { categoryLabel(it) }) { c ->
            val cur = vm.setup.categories
            val next = if (c in cur) cur - c else cur + c
            if (next.isNotEmpty()) vm.setup = vm.setup.copy(categories = next) // siempre al menos una categoría
        }

        SectionTitle(stringResource(R.string.setup_phrase_language))
        val chosen = s.phraseLang.ifEmpty { lang }
        ChipGrid(LANGUAGES, 3, { it.first == chosen }, { it.second }) { vm.setup = vm.setup.copy(phraseLang = it.first) }

        Spacer(Modifier.height(24.dp))
        CartoonButton(stringResource(R.string.setup_start), { view.tick(); if (vm.start(lang)) onStarted() }, Modifier.fillMaxWidth(), DD.Tomato)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun paletteLabel(p: Palette) = stringResource(
    when (p) { Palette.CLASSIC -> R.string.palette_classic; Palette.PASTEL -> R.string.palette_pastel; Palette.NEON -> R.string.palette_neon; Palette.EARTH -> R.string.palette_earth }
)

@Composable
fun SettingsScreen(mon: MonetizationViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    var lang by remember {
        mutableStateOf(AppCompatDelegate.getApplicationLocales().let { if (it.isEmpty) "" else it[0]?.language ?: "" })
    }
    var haptics by remember { mutableStateOf(AppPrefs.haptics(ctx)) }
    val missing = stringResource(R.string.settings_privacy_missing)
    val ent = mon.ent

    // Mensajes puntuales de compras y anuncios
    val msg = mon.message
    val msgText = when (msg) {
        "purchase_failed" -> stringResource(R.string.settings_purchase_failed)
        "purchase_pending" -> stringResource(R.string.settings_purchase_pending)
        "billing_unavailable" -> stringResource(R.string.settings_billing_unavailable)
        "restored" -> stringResource(R.string.settings_restored)
        "ad_unavailable" -> stringResource(R.string.cosmetic_ad_unavailable)
        "palette_unlocked" -> stringResource(R.string.cosmetic_unlocked)
        else -> null
    }
    LaunchedEffect(msg) { if (msgText != null) { Toast.makeText(ctx, msgText, Toast.LENGTH_SHORT).show(); mon.consumeMessage() } }

    ScreenScaffold(stringResource(R.string.settings_title), onBack, stringResource(R.string.common_back)) {
        SectionTitle(stringResource(R.string.settings_language))
        val options = listOf("" to stringResource(R.string.settings_language_system)) + LANGUAGES
        ChipGrid(options, 2, { it.first == lang }, { it.second }) { (tag, _) ->
            lang = tag
            AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
        }
        SectionTitle(stringResource(R.string.settings_haptics))
        Switch(checked = haptics, onCheckedChange = { haptics = it; AppPrefs.setHaptics(ctx, it) })

        SectionTitle(stringResource(R.string.settings_cosmetics))
        Palette.values().forEach { p ->
            val unlocked = ent.isUnlocked(p)
            CartoonCard(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Text(paletteLabel(p), style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    p.colors.forEach { hex ->
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(Color(android.graphics.Color.parseColor(hex))).border(2.dp, DD.Ink, CircleShape))
                    }
                }
                when {
                    ent.selected == p -> Text("✔ " + stringResource(R.string.cosmetic_in_use), style = MaterialTheme.typography.titleMedium)
                    unlocked -> CartoonButton(stringResource(R.string.cosmetic_use), { mon.select(p) }, Modifier.fillMaxWidth(), DD.Mint, DD.Ink)
                    else -> CartoonButton(stringResource(R.string.cosmetic_watch_ad), { mon.unlockWithAd(activity, p) }, Modifier.fillMaxWidth(), DD.Sun, DD.Ink)
                }
            }
        }

        SectionTitle(stringResource(R.string.settings_remove_ads))
        if (ent.adsRemoved) Text(stringResource(R.string.settings_ads_removed), style = MaterialTheme.typography.titleMedium)
        else {
            val price = mon.price
            CartoonButton(
                if (price != null) stringResource(R.string.settings_remove_ads_price, price) else stringResource(R.string.settings_remove_ads),
                { mon.buyRemoveAds(activity) }, Modifier.fillMaxWidth(), DD.Tomato, enabled = price != null,
            )
            if (price == null) Text(stringResource(R.string.settings_billing_unavailable), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        CartoonButton(stringResource(R.string.settings_restore), { mon.restorePurchases() }, Modifier.fillMaxWidth(), DD.Sky)

        Spacer(Modifier.height(24.dp))
        if (mon.privacyOptionsRequired) {
            CartoonButton(stringResource(R.string.settings_privacy_options), { mon.showPrivacyOptions(activity) }, Modifier.fillMaxWidth(), DD.Grape)
            Spacer(Modifier.height(8.dp))
        }
        CartoonButton(stringResource(R.string.settings_privacy), {
            val url = BuildConfig.PRIVACY_URL
            if (url.isBlank()) Toast.makeText(ctx, missing, Toast.LENGTH_LONG).show()
            else ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), DD.Sky)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun CreditsScreen(onBack: () -> Unit) {
    ScreenScaffold(stringResource(R.string.credits_title), onBack, stringResource(R.string.common_back)) {
        ArtImage(Art.mascotHome, Modifier.size(160.dp).align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(stringResource(R.string.credits_version, BuildConfig.VERSION_NAME), modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.credits_text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}
