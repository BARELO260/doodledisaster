package com.doodledisaster.app.monetization

import android.content.Context
import com.doodledisaster.core.Entitlements
import com.doodledisaster.core.Palette

/** Desbloqueos guardados en el dispositivo. "Anuncios quitados" se vuelve a comprobar con Google Play en cada arranque. */
class EntitlementsStore(context: Context) {
    private val sp = context.getSharedPreferences("entitlements", Context.MODE_PRIVATE)

    fun load(): Entitlements {
        val unlocked = (sp.getString("unlocked", "") ?: "").split(',').filter { it.isNotBlank() }.map { Palette.fromKey(it) }.toSet()
        return Entitlements(
            adsRemoved = sp.getBoolean("ads_removed", false),
            unlocked = Palette.values().filter { it.freeByDefault }.toSet() + unlocked,
            selected = Palette.fromKey(sp.getString("selected", null)),
        ).normalized()
    }

    fun save(e: Entitlements) {
        sp.edit().putBoolean("ads_removed", e.adsRemoved)
            .putString("unlocked", e.unlocked.joinToString(",") { it.key })
            .putString("selected", e.selected.key).apply()
    }
}
