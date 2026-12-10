package com.doodledisaster.core

/** Serializa trazos con el mismo formato {c,w,p} que usa el servidor. */
object StrokeCodec {
    private val HEX = Regex("^#[0-9A-Fa-f]{6}$")

    fun toJsonValue(strokes: List<Stroke>): List<Map<String, Any?>> =
        strokes.map { mapOf("c" to it.color, "w" to it.width, "p" to it.points) }

    fun encode(strokes: List<Stroke>): String = Json.stringify(toJsonValue(strokes))

    fun decode(json: String): List<Stroke> = fromJsonValue(Json.parse(json))

    fun fromJsonValue(v: Any?): List<Stroke> = v.asList().map { raw ->
        val m = raw.asMap()
        val c = m["c"] as String
        require(HEX.matches(c)) { "bad color" }
        val p = m["p"].asList().map { (it as Double).toFloat().coerceIn(0f, 1f) }.toFloatArray()
        require(p.size >= 2 && p.size % 2 == 0) { "bad points" }
        Stroke(c.uppercase(), (m["w"] as Double).toFloat().coerceIn(0.002f, 0.2f), p)
    }
}
