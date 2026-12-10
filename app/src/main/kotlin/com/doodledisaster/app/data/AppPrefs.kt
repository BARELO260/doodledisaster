package com.doodledisaster.app.data

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View

/** Preferencias simples. El idioma lo guarda AppCompat (autoStoreLocales), no esta clase. */
object AppPrefs {
    private fun p(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun haptics(c: Context) = p(c).getBoolean("haptics", true)
    fun setHaptics(c: Context, v: Boolean) = p(c).edit().putBoolean("haptics", v).apply()

    fun termsAccepted(c: Context) = p(c).getBoolean("terms_online", false)
    fun setTermsAccepted(c: Context) = p(c).edit().putBoolean("terms_online", true).apply()

    fun playerName(c: Context) = p(c).getString("player_name", "") ?: ""
    fun setPlayerName(c: Context, v: String) = p(c).edit().putString("player_name", v).apply()

    /** Sala online guardada para poder volver tras cerrar la app (el token solo sirve para esa sala y expira con ella). */
    fun saveRoom(c: Context, code: String, token: String) =
        p(c).edit().putString("room_code", code).putString("room_token", token).putLong("room_ts", System.currentTimeMillis()).apply()
    fun clearRoom(c: Context) = p(c).edit().remove("room_code").remove("room_token").remove("room_ts").apply()
    /** (código, token) si se guardó hace menos de 30 min. */
    fun savedRoom(c: Context): Pair<String, String>? {
        val sp = p(c)
        val code = sp.getString("room_code", null) ?: return null
        val token = sp.getString("room_token", null) ?: return null
        if (System.currentTimeMillis() - sp.getLong("room_ts", 0) > 30 * 60_000) { clearRoom(c); return null }
        return code to token
    }
}

/** Vibración suave, respetando el ajuste del jugador. */
fun View.tick() {
    if (AppPrefs.haptics(context)) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
}
