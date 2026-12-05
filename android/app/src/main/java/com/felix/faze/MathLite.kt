package com.felix.faze

/** LaTeX turned into plain symbols (√, ², ₂, ×, π) for places that cannot draw a formula: the overlay, inline maths, speech and copied text. */
object MathLite {
    private val sup = mapOf('0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴', '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾', 'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'a' to 'ᵃ', 'b' to 'ᵇ', 'k' to 'ᵏ', 'm' to 'ᵐ')
    private val sub = mapOf('0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄', '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎', 'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'n' to 'ₙ', 'x' to 'ₓ', 'k' to 'ₖ', 'm' to 'ₘ')
    private val ops = mapOf("times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓", "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥",
        "neq" to "≠", "ne" to "≠", "approx" to "≈", "equiv" to "≡", "to" to "→", "rightarrow" to "→", "Rightarrow" to "⇒", "implies" to "⇒",
        "leftarrow" to "←", "leftrightarrow" to "↔", "in" to "∈", "subset" to "⊂", "cup" to "∪", "cap" to "∩")
    private val symbols = mapOf("infty" to "∞", "pi" to "π", "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "theta" to "θ",
        "lambda" to "λ", "mu" to "μ", "sigma" to "σ", "phi" to "φ", "omega" to "ω", "Delta" to "Δ", "Sigma" to "Σ", "Omega" to "Ω", "Pi" to "Π",
        "sum" to "∑", "int" to "∫", "partial" to "∂", "nabla" to "∇", "degree" to "°", "circ" to "°", "ldots" to "…", "dots" to "…", "cdots" to "…",
        "forall" to "∀", "exists" to "∃", "angle" to "∠", "triangle" to "△", "prime" to "′")
    private val words = setOf("sin", "cos", "tan", "log", "ln", "lim", "max", "min", "exp", "sec", "csc", "cot", "det", "gcd")
    private val plainArg = setOf("boxed", "text", "textbf", "mathrm", "mathbf", "mathit", "mathbb", "mathcal", "operatorname", "bar", "vec", "hat", "underline", "overline")

    fun plain(latex: String): String {
        val out = Conv(latex).seq()
        return out.replace(Regex("[ \\t]{2,}"), " ").replace(Regex(" ?\\n ?"), "\n").trim()
    }

    private class Conv(val s: String) {
        var i = 0

        fun seq(): String {
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i]
                when (c) {
                    '}' -> return sb.toString()
                    '{' -> { i++; sb.append(seq()); if (i < s.length && s[i] == '}') i++ }
                    '\\' -> sb.append(command())
                    '^' -> { i++; sb.append(raise(arg(), sup, "^")) }
                    '_' -> { i++; sb.append(raise(arg(), sub, "_")) }
                    else -> { sb.append(c); i++ }
                }
            }
            return sb.toString()
        }

        private fun arg(): String {
            while (i < s.length && s[i] == ' ') i++
            if (i >= s.length) return ""
            return when (s[i]) {
                '{' -> { i++; val r = seq(); if (i < s.length && s[i] == '}') i++; r }
                '\\' -> command()
                else -> s[i++].toString()
            }
        }

        private fun raise(a: String, map: Map<Char, Char>, mark: String): String =
            if (a.isNotEmpty() && a.all { it in map }) a.map { map[it] }.joinToString("") else mark + wrap(a)

        private fun wrap(a: String): String = if (a.length <= 1 || a.all { it.isLetterOrDigit() || it == '.' }) a else "($a)"

        private fun command(): String {
            i++
            if (i >= s.length) return ""
            if (!s[i].isLetter()) {
                val c = s[i++]
                return when (c) { ',', ';', '!', ' ', ':' -> " "; '\\' -> "\n"; else -> c.toString() }
            }
            val st = i
            while (i < s.length && s[i].isLetter()) i++
            val name = s.substring(st, i)
            if (i < s.length && s[i] == ' ') i++
            return when {
                name == "frac" || name == "dfrac" || name == "tfrac" -> { val a = arg(); val b = arg(); wrap(a) + "/" + wrap(b) }
                name == "sqrt" -> {
                    var idx = ""
                    if (i < s.length && s[i] == '[') { val e = s.indexOf(']', i); if (e > 0) { idx = raise(s.substring(i + 1, e), sup, "^"); i = e + 1 } }
                    idx + "√" + wrap(arg())
                }
                name == "left" || name == "right" -> { if (i < s.length && s[i] == '.') i++; "" }
                name in plainArg -> arg()
                name in ops -> " " + ops.getValue(name) + " "
                name in symbols -> symbols.getValue(name)
                name in words -> name + if (i < s.length && s[i] !in "_^(") " " else ""
                name == "quad" || name == "qquad" -> "  "
                else -> name
            }
        }
    }

    /** True when the text looks like a formula rather than a dollar amount: "$5 and $10" is money, "$x^2$" is maths. */
    fun looksLikeMath(inner: String): Boolean =
        inner.isNotEmpty() && !inner.first().isWhitespace() && !inner.last().isWhitespace() && inner.any { it.isLetter() || it in "\\^_=+" } && !inner.first().isDigit().and(inner.none { it in "\\^_=" })
}
