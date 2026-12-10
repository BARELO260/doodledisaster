package com.doodledisaster.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.doodledisaster.app.R
import com.doodledisaster.core.Category
import com.doodledisaster.core.Difficulty

/** Idiomas con textos y frases. Mostrados con su propio nombre (no se traducen). */
val LANGUAGES = listOf("en" to "English", "es" to "Español", "pt" to "Português", "fr" to "Français", "de" to "Deutsch")

/** Idioma actual de la app si está soportado; si no, inglés. */
@Composable
fun currentAppLang(): String {
    val l = LocalConfiguration.current.locales[0]?.language ?: "en"
    return if (LANGUAGES.any { it.first == l }) l else "en"
}

@Composable
fun categoryLabel(c: Category) = stringResource(
    when (c) {
        Category.ANIMALS -> R.string.cat_animals; Category.ABSURD -> R.string.cat_absurd
        Category.MOVIES -> R.string.cat_movies; Category.FOOD -> R.string.cat_food
        Category.OBJECTS -> R.string.cat_objects; Category.CHARACTERS -> R.string.cat_characters
        Category.EVERYDAY -> R.string.cat_everyday
    }
)

@Composable
fun difficultyLabel(d: Difficulty?) = stringResource(
    when (d) {
        null -> R.string.diff_mixed; Difficulty.EASY -> R.string.diff_easy
        Difficulty.MEDIUM -> R.string.diff_medium; Difficulty.HARD -> R.string.diff_hard
    }
)
