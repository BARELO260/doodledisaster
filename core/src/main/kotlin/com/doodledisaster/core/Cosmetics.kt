package com.doodledisaster.core

/**
 * Paletas de colores del pincel: el cosmético real que se desbloquea viendo un anuncio recompensado
 * (o comprando "quitar anuncios", ver [REMOVE_ADS_UNLOCKS_COSMETICS]). Cada paleta tiene 10 colores e incluye
 * al menos uno oscuro para poder dibujar contornos.
 */
enum class Palette(val key: String, val colors: List<String>, val freeByDefault: Boolean) {
    CLASSIC("classic", listOf("#1B1B2F", "#E63946", "#FF8A00", "#FFD23F", "#2EC4B6", "#3A86FF", "#8338EC", "#FF5DA2", "#7A4B2A", "#8D99AE"), true),
    PASTEL("pastel", listOf("#4A4E69", "#FFB5A7", "#FCD5CE", "#FEC89A", "#FFEE93", "#CDEAC0", "#A0E7E5", "#B4D4FF", "#CDB4DB", "#FFC8DD"), false),
    NEON("neon", listOf("#1B1B2F", "#FF206E", "#FBFF12", "#41EAD4", "#3A86FF", "#8338EC", "#39FF14", "#FF9F1C", "#F72585", "#00F5D4"), false),
    EARTH("earth", listOf("#3D2B1F", "#8D5524", "#C68642", "#E0AC69", "#6B8E23", "#556B2F", "#2F4F4F", "#A0522D", "#D2B48C", "#708090"), false);

    companion object {
        fun fromKey(k: String?): Palette = values().firstOrNull { it.key == k } ?: CLASSIC
    }
}

/** Decisión de producto: comprar "quitar anuncios" desbloquea también todas las paletas (no tiene sentido pedir ver anuncios a quien los quitó). */
const val REMOVE_ADS_UNLOCKS_COSMETICS = true

/** Estado de desbloqueos; la persistencia (SharedPreferences) vive en la app. */
data class Entitlements(
    val adsRemoved: Boolean = false,
    val unlocked: Set<Palette> = Palette.values().filter { it.freeByDefault }.toSet(),
    val selected: Palette = Palette.CLASSIC,
) {
    fun isUnlocked(p: Palette) = p.freeByDefault || p in unlocked || (adsRemoved && REMOVE_ADS_UNLOCKS_COSMETICS)
    fun unlock(p: Palette) = copy(unlocked = unlocked + p)
    /** Solo se puede seleccionar lo desbloqueado. */
    fun select(p: Palette) = if (isUnlocked(p)) copy(selected = p) else this
    /** Si ya no se cumple el desbloqueo de la paleta seleccionada (p. ej. reembolso), vuelve a la clásica. */
    fun normalized() = if (isUnlocked(selected)) this else copy(selected = Palette.CLASSIC)
}

/**
 * Cuándo se puede mostrar un anuncio intersticial. Solo se consulta al TERMINAR una partida
 * (nunca durante un turno: ninguna otra pantalla lo llama). Lógica pura y con reloj inyectado.
 */
class AdPolicy(
    private val everyNGames: Int = 2,
    private val minIntervalMs: Long = 4 * 60_000L,
    private val graceAfterStartMs: Long = 60_000L,
    private val startedAtMs: Long = 0L,
) {
    private var gamesSinceAd = 0
    private var lastShownAtMs: Long? = null

    /** Llamar una vez por partida terminada. Devuelve true si toca mostrar el intersticial AHORA. */
    fun onGameFinished(nowMs: Long, adsRemoved: Boolean, canRequestAds: Boolean, adReady: Boolean): Boolean {
        gamesSinceAd++
        if (adsRemoved || !canRequestAds || !adReady) return false
        if (gamesSinceAd < everyNGames) return false
        if (nowMs - startedAtMs < graceAfterStartMs) return false
        val last = lastShownAtMs
        if (last != null && nowMs - last < minIntervalMs) return false
        gamesSinceAd = 0; lastShownAtMs = nowMs
        return true
    }
}
