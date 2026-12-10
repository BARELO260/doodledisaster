package com.doodledisaster.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.doodledisaster.app.R
import com.doodledisaster.app.data.HistoryStore
import com.doodledisaster.app.ui.Art
import com.doodledisaster.app.ui.ArtImage
import com.doodledisaster.app.ui.components.*
import com.doodledisaster.app.ui.theme.DD
import com.doodledisaster.core.GameRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val store = remember { HistoryStore(ctx) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<GameRecord>?>(null) }
    var toDelete by remember { mutableStateOf<GameRecord?>(null) }
    LaunchedEffect(Unit) { items = withContext(Dispatchers.IO) { store.list() } }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    ScreenScaffold(stringResource(R.string.history_title), onBack, stringResource(R.string.common_back)) {
        val list = items
        if (list != null && list.isEmpty()) {
            Spacer(Modifier.height(32.dp))
            ArtImage(Art.emptyHistory, Modifier.size(160.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        list?.forEach { r ->
            CartoonCard(Modifier.fillMaxWidth().padding(vertical = 6.dp), onClick = { onOpen(r.id) }) {
                Text(fmt.format(Date(r.timestamp)), style = MaterialTheme.typography.titleMedium)
                Text(r.players.joinToString(", "), style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.history_players, r.players.size) + " · " + stringResource(R.string.history_rounds, r.rounds.size),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    )
                    TextButton({ toDelete = r }) { Text(stringResource(R.string.common_delete), color = DD.Tomato) }
                }
            }
        }
    }
    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            confirmButton = {
                TextButton({
                    toDelete = null
                    scope.launch { withContext(Dispatchers.IO) { store.delete(r.id) }; items = withContext(Dispatchers.IO) { store.list() } }
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton({ toDelete = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
fun HistoryDetailScreen(id: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val record by produceState<GameRecord?>(null, id) { value = withContext(Dispatchers.IO) { HistoryStore(ctx).get(id) } }
    var round by remember { mutableIntStateOf(0) }
    var chainIdx by remember { mutableIntStateOf(0) }
    ScreenScaffold(stringResource(R.string.history_title), onBack, stringResource(R.string.common_back)) {
        val r = record ?: return@ScreenScaffold
        if (r.rounds.size > 1) {
            SectionTitle(stringResource(R.string.setup_rounds))
            ChipRow((0 until r.rounds.size).toList(), { it == round }, { (it + 1).toString() }) { round = it; chainIdx = 0 }
        }
        val chains = r.rounds[round.coerceIn(0, r.rounds.lastIndex)]
        SectionTitle(stringResource(R.string.reveal_title))
        ChipGrid((0 until chains.size).toList(), 2, { it == chainIdx }, { chains[it].ownerName }) { chainIdx = it }
        Spacer(Modifier.height(16.dp))
        val chain = chains[chainIdx.coerceIn(0, chains.lastIndex)]
        ChainContent(chain, chain.entries.size)
        Spacer(Modifier.height(16.dp))
        ShareChainButton(chain, Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
    }
}
