package com.doodledisaster.core

const val MIN_PLAYERS = 3
const val MAX_PLAYERS = 10

enum class StepKind { PHRASE, DRAW, GUESS }

enum class Category(val key: String) {
    ANIMALS("animals"), ABSURD("absurd"), MOVIES("movies"), FOOD("food"),
    OBJECTS("objects"), CHARACTERS("characters"), EVERYDAY("everyday")
}

enum class Difficulty(val key: String) { EASY("easy"), MEDIUM("medium"), HARD("hard") }

/** null = todas las dificultades mezcladas. */
typealias DifficultySetting = Difficulty?

data class Phrase(val id: String, val text: String, val category: Category, val difficulty: Difficulty)

/**
 * Trazo normalizado: el lienzo es cuadrado 1:1, [points] = x0,y0,x1,y1,... en 0..1 y
 * [width] es fracción del lado. Mismo formato que el protocolo del servidor.
 * El borrador es un trazo blanco (#FFFFFF).
 */
class Stroke(val color: String, val width: Float, val points: FloatArray) {
    override fun equals(other: Any?) =
        other is Stroke && color == other.color && width == other.width && points.contentEquals(other.points)
    override fun hashCode() = 31 * (31 * color.hashCode() + width.hashCode()) + points.contentHashCode()
    override fun toString() = "Stroke($color, $width, ${points.size / 2} pts)"
}

data class Entry(
    val step: Int,
    val type: StepKind,
    /** Asiento del autor; null para la frase repartida por el sistema. */
    val authorSeat: Int?,
    val phraseId: String? = null,
    val text: String? = null,
    val strokes: List<Stroke>? = null,
    val skipped: Boolean = false,
)

class Chain(val index: Int, val entries: MutableList<Entry> = mutableListOf())
