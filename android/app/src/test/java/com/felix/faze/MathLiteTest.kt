package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MathLiteTest {
    @Test fun fractionsRootsAndSubscripts() {
        assertEquals("log₂ 16/4", MathLite.plain("\\log_2 \\frac{16}{4}"))
        assertEquals("√18/√2", MathLite.plain("\\frac{\\sqrt{18}}{\\sqrt{2}}"))
        assertEquals("(a+b)/2", MathLite.plain("\\frac{a+b}{2}"))
    }

    @Test fun powersTimesAndBoxes() {
        assertEquals("x² + 3 × 4", MathLite.plain("x^2 + 3 \\times 4"))
        assertEquals("5", MathLite.plain("\\boxed{5}"))
        assertEquals("2⁽ⁿ⁺¹⁾".replace("⁽ⁿ⁺¹⁾", "ⁿ⁺¹"), MathLite.plain("2^{n+1}"))
        assertEquals("log ₐ M + log ₐ N = log ₐ (MN)".replace(" ₐ", "ₐ"), MathLite.plain("\\log_a M + \\log_a N = \\log_a (MN)"))
    }

    @Test fun moneyIsNotMaths() {
        assertTrue(!MathLite.looksLikeMath("5 and "))
        assertTrue(MathLite.looksLikeMath("x^2"))
        val spans = Markdown.inline("It costs \$5 and then \$10 more")
        assertEquals(1, spans.size)
    }

    @Test fun displayAndInlineMathParse() {
        val blocks = Markdown.parse("Rule:\n\$\$\\log_2 32 = 5\$\$\nthen\n\$\$\n\\frac{M}{N}\n\$\$\nAnd \$x^2\$ here")
        assertEquals(Block.Math("\\log_2 32 = 5"), blocks[1])
        assertEquals(Block.Math("\\frac{M}{N}"), blocks[3])
        val para = blocks.last() as Block.Para
        assertEquals(Span.MATH, para.spans[1].kind)
        assertEquals("x²", para.spans[1].text)
    }

    @Test fun speechSaysEquationInsteadOfSymbols() {
        assertEquals("Here it is equation Nice", Speakable.clean("Here it is \$\$\\frac{1}{2}\$\$ Nice"))
        assertEquals("Equation.", Speakable.split("\$\$\\frac{1}{2}\$\$", final = true).first.single().let { it })
    }
}
