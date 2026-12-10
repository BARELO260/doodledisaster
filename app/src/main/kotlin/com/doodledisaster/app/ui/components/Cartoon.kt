package com.doodledisaster.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodledisaster.app.ui.theme.DD

private val BtnShape = RoundedCornerShape(18.dp)

/** Botón grande con borde de tinta, sombra dura y efecto de "hundirse" al pulsar. */
@Composable
fun CartoonButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    color: Color = DD.Tomato, contentColor: Color = Color.White, enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dy by animateDpAsState(if (pressed && enabled) 5.dp else 0.dp, label = "press")
    Box(modifier.padding(bottom = 6.dp)) {
        Box(Modifier.matchParentSize().offset(y = 6.dp).clip(BtnShape).background(if (enabled) DD.Ink else DD.Disabled))
        Row(
            Modifier.offset(y = dy).fillMaxWidth().heightIn(min = 58.dp).clip(BtnShape)
                .background(if (enabled) color else DD.Disabled)
                .border(3.dp, DD.Ink, BtnShape)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) contentColor else DD.Ink.copy(alpha = .5f), textAlign = TextAlign.Center)
        }
    }
}

/** Tarjeta con borde de tinta y sombra dura. */
@Composable
fun CartoonCard(
    modifier: Modifier = Modifier, color: Color = Color.White, onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.padding(bottom = 5.dp)) {
        Box(Modifier.matchParentSize().offset(y = 5.dp).clip(shape).background(DD.Ink))
        Column(
            Modifier.fillMaxWidth().clip(shape).background(color).border(3.dp, DD.Ink, shape)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(16.dp),
            content = content,
        )
    }
}

/** Opción seleccionable (tiempos, rondas, categorías...). */
@Composable
fun CartoonChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = DD.Sun) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.heightIn(min = 44.dp).clip(shape)
            .background(if (selected) color else Color.White)
            .border(BorderStroke(if (selected) 3.dp else 2.dp, DD.Ink), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

/** Fila de chips que reparte el ancho a partes iguales. */
@Composable
fun <T> ChipRow(options: List<T>, isSelected: (T) -> Boolean, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> CartoonChip(label(o), isSelected(o), { onPick(o) }, Modifier.weight(1f)) }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.padding(top = 18.dp, bottom = 8.dp))
}

/** Pantalla base: fondo de papel, zona segura, botón de volver y título. */
@Composable
fun ScreenScaffold(
    title: String?, onBack: (() -> Unit)?, backLabel: String = "",
    scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(DD.Paper).systemBarsPadding().imePadding()) {
        if (onBack != null || title != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                            .border(3.dp, DD.Ink, RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel, tint = DD.Ink) }
                    Spacer(Modifier.width(12.dp))
                }
                if (title != null) Text(title, style = MaterialTheme.typography.headlineMedium)
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            content = content,
        )
    }
}

/** Rejilla de chips con [columns] columnas (las celdas vacías de la última fila se rellenan). */
@Composable
fun <T> ChipGrid(options: List<T>, columns: Int, isSelected: (T) -> Boolean, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { o -> CartoonChip(label(o), isSelected(o), { onPick(o) }, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
