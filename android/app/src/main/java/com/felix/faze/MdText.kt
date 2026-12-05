package com.felix.faze

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/** A styled stretch of the finished text: kind is a Span kind (CODE, STRONG, EM) or HEADING. */
data class Mark(val start: Int, val end: Int, val kind: Int) {
    companion object { const val HEADING = 10; const val DIM = 11 }
}

/** Markdown turned into plain text plus where the styles go, so it can be checked without Android and painted by [MdPaint]. */
data class MdText(val text: String, val marks: List<Mark>) {
    companion object {
        fun of(src: String): MdText {
            val sb = StringBuilder()
            val marks = ArrayList<Mark>()
            fun spans(list: List<Span>) {
                for (s in list) {
                    val from = sb.length
                    sb.append(s.text)
                    if (s.kind != Span.PLAIN) marks.add(Mark(from, sb.length, s.kind))
                }
            }
            var gaps = 0
            var afterHeading = false
            for (b in Markdown.parse(src)) {
                if (b is Block.Gap) { gaps++; continue }
                if (sb.isNotEmpty()) sb.append(if (gaps > 0 || b is Block.Heading || afterHeading) "\n\n" else "\n")
                gaps = 0
                afterHeading = b is Block.Heading
                when (b) {
                    is Block.Heading -> { val from = sb.length; spans(b.spans); marks.add(Mark(from, sb.length, Mark.HEADING)) }
                    is Block.Para -> spans(b.spans)
                    is Block.Item -> { sb.append(if (b.ordered) "${b.number}.  " else "•  "); spans(b.spans) }
                    is Block.Math -> { val from = sb.length; sb.append(MathLite.plain(b.latex)); marks.add(Mark(from, sb.length, Span.MATH)) }
                    is Block.Code -> { val from = sb.length; sb.append(b.text); marks.add(Mark(from, sb.length, Span.CODE)) }
                    Block.Gap -> Unit
                }
            }
            return MdText(sb.toString(), marks)
        }
    }
}

/** Paints [MdText] marks as Android spans. */
object MdPaint {
    fun paint(md: MdText, codeBg: Int, codeInk: Int): CharSequence {
        val out = SpannableStringBuilder(md.text)
        val f = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        for (m in md.marks) when (m.kind) {
            Span.STRONG -> out.setSpan(StyleSpan(Typeface.BOLD), m.start, m.end, f)
            Span.EM -> out.setSpan(StyleSpan(Typeface.ITALIC), m.start, m.end, f)
            Span.CODE -> { out.setSpan(TypefaceSpan("monospace"), m.start, m.end, f); out.setSpan(BackgroundColorSpan(codeBg), m.start, m.end, f); out.setSpan(ForegroundColorSpan(codeInk), m.start, m.end, f) }
            Span.MATH -> { out.setSpan(TypefaceSpan("serif"), m.start, m.end, f); out.setSpan(StyleSpan(Typeface.ITALIC), m.start, m.end, f) }
            Mark.HEADING -> { out.setSpan(StyleSpan(Typeface.BOLD), m.start, m.end, f); out.setSpan(RelativeSizeSpan(1.12f), m.start, m.end, f) }
        }
        return out
    }
}
