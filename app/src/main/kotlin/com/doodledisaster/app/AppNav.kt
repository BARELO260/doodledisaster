package com.doodledisaster.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.doodledisaster.app.game.LocalGameViewModel
import com.doodledisaster.app.monetization.MonetizationViewModel
import com.doodledisaster.app.online.OnlineViewModel
import com.doodledisaster.app.ui.draw.LocalPalette
import androidx.compose.runtime.CompositionLocalProvider
import com.doodledisaster.app.ui.screens.*

object Routes {
    const val SPLASH = "splash"; const val HOME = "home"; const val MODE = "mode"; const val SETUP = "setup"
    const val GAME = "game"; const val HISTORY = "history"; const val HISTORY_DETAIL = "history/{id}"
    const val ONLINE_ENTRY = "online_entry"; const val ONLINE_ROOM = "online_room"
    const val SETTINGS = "settings"; const val CREDITS = "credits"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val vm: LocalGameViewModel = viewModel()
    val online: OnlineViewModel = viewModel()
    val mon: MonetizationViewModel = viewModel()
    val goHome = { vm.quit(); nav.popBackStack(Routes.HOME, inclusive = false); Unit }

    CompositionLocalProvider(LocalPalette provides mon.ent.selected) {
    NavHost(
        nav, startDestination = Routes.SPLASH,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 6 } },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { it / 6 } },
    ) {
        composable(Routes.SPLASH) { SplashScreen { nav.navigate(Routes.HOME) { popUpTo(Routes.SPLASH) { inclusive = true } } } }
        composable(Routes.HOME) {
            HomeScreen(
                onPlay = { nav.navigate(Routes.MODE) }, onHistory = { nav.navigate(Routes.HISTORY) },
                onSettings = { nav.navigate(Routes.SETTINGS) }, onCredits = { nav.navigate(Routes.CREDITS) },
            )
        }
        composable(Routes.MODE) {
            ModeSelectScreen(
                onBack = { nav.popBackStack() }, onLocal = { nav.navigate(Routes.SETUP) },
                onOnline = { nav.navigate(Routes.ONLINE_ENTRY) },
                savedRoomCode = online.savedRoom()?.first,
                onRejoin = { online.rejoin(); nav.navigate(Routes.ONLINE_ROOM) },
            )
        }
        composable(Routes.ONLINE_ENTRY) {
            OnlineEntryScreen(online, onBack = { nav.popBackStack() }, onEntered = { nav.navigate(Routes.ONLINE_ROOM) { popUpTo(Routes.ONLINE_ENTRY) { inclusive = true } } })
        }
        composable(Routes.ONLINE_ROOM) {
            OnlineRoomHost(online, mon, onExit = { nav.popBackStack(Routes.HOME, inclusive = false) })
        }
        composable(Routes.SETUP) {
            SetupScreen(vm, onBack = { nav.popBackStack() }, onStarted = { nav.navigate(Routes.GAME) })
        }
        composable(Routes.GAME) {
            GameHost(vm, mon, onExit = goHome, onHistory = { vm.quit(); nav.navigate(Routes.HISTORY) { popUpTo(Routes.HOME) } })
        }
        composable(Routes.HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("history/$it") }) }
        composable(Routes.HISTORY_DETAIL, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            HistoryDetailScreen(entry.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) { SettingsScreen(mon, onBack = { nav.popBackStack() }) }
        composable(Routes.CREDITS) { CreditsScreen(onBack = { nav.popBackStack() }) }
    }
    }
}
