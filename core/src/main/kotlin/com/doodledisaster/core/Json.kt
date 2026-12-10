package com.doodledisaster.core

/** JSON mínimo sin dependencias (protocolo de red, historial y vectores de prueba). */
object Json {
    fun parse(s: String): Any? {
        val p = Parser(s); p.ws(); val v = p.value(); p.ws()
        require(p.i == s.length) { "trailing data at ${p.i}" }
        return v
    }

    fun stringify(v: Any?): String = StringBuilder().also { write(it, v) }.toString()

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v.toString())
            is Float -> sb.append(num(v.toDouble()))
            is Double -> sb.append(num(v))
            is String -> str(sb, v)
            is Map<*, *> -> {
                sb.append('{'); var first = true
                for ((k, x) in v) { if (!first) sb.append(','); first = false; str(sb, k.toString()); sb.append(':'); write(sb, x) }
                sb.append('}')
            }
            is Iterable<*> -> { sb.append('['); var f = true; for (x in v) { if (!f) sb.append(','); f = false; write(sb, x) }; sb.append(']') }
            is FloatArray -> write(sb, v.toList())
            else -> error("unsupported ${v::class}")
        }
    }

    private fun num(d: Double): String {
        require(d.isFinite()) { "non-finite number" }
        return if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString()
        else java.math.BigDecimal(d).round(java.math.MathContext(6)).stripTrailingZeros().toPlainString()
    }

    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c.code < 32 -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            require(i < s.length) { "unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> string()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) number() else error("unexpected '$c' at $i")
            }
        }
        fun lit(w: String, v: Any?): Any? { require(s.startsWith(w, i)) { "bad literal at $i" }; i += w.length; return v }
        fun number(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDouble()
        }
        fun string(): String {
            i++ // "
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "unterminated string" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            '"', '\\', '/' -> sb.append(e)
                            else -> error("bad escape \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }
        fun arr(): List<Any?> {
            i++; val out = mutableListOf<Any?>(); ws()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out += value(); ws()
                when (s[i++]) { ',' -> continue; ']' -> return out; else -> error("bad array at $i") }
            }
        }
        fun obj(): Map<String, Any?> {
            i++; val out = linkedMapOf<String, Any?>(); ws()
            if (s[i] == '}') { i++; return out }
            while (true) {
                ws(); require(s[i] == '"') { "key expected at $i" }
                val k = string(); ws(); require(s[i++] == ':') { "colon expected" }
                out[k] = value(); ws()
                when (s[i++]) { ',' -> continue; '}' -> return out; else -> error("bad object at $i") }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asMap() = this as Map<String, Any?>
@Suppress("UNCHECKED_CAST")
fun Any?.asList() = this as List<Any?>
