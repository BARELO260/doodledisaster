package com.doodledisaster.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.doodledisaster.app.R

/**
 * PUNTOS DE ARTE. Cada slot apunta a un recurso de res/drawable/. Para poner tu arte, reemplaza el archivo
 * manteniendo el MISMO nombre (art_logo, art_mascot_home...). Lista, tamaños y formatos: docs/ASSETS.md.
 * Si cambias de formato (por ejemplo .xml -> .png) BORRA el archivo anterior: dos archivos con el mismo
 * nombre de recurso dan error de compilación.
 */
object Art {
    @DrawableRes val logo = R.drawable.art_logo
    @DrawableRes val mascotHome = R.drawable.art_mascot_home
    @DrawableRes val mascotHandoff = R.drawable.art_mascot_handoff
    @DrawableRes val mascotReveal = R.drawable.art_mascot_reveal
    @DrawableRes val emptyHistory = R.drawable.art_empty_history
}

@Composable
fun ArtImage(@DrawableRes id: Int, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Image(painterResource(id), contentDescription, modifier, contentScale = ContentScale.Fit)
}
