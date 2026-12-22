package com.fatnotes.app

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * Small markdown renderer for the generated notes: headings, bold, italic,
 * inline code and bullet lists. It keeps the text as one selectable block.
 */
fun markdownToAnnotatedString(markdown: String): AnnotatedString = buildAnnotatedString {
    val lines = markdown.replace("\r\n", "\n").split("\n")
    lines.forEachIndexed { index, rawLine ->
        var line = rawLine
        val heading = Regex("^(#{1,4})\\s+").find(line)
        if (heading != null) {
            line = line.substring(heading.range.last + 1)
            val style = when (heading.groupValues[1].length) {
                1 -> SpanStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                2 -> SpanStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold)
                3 -> SpanStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                else -> SpanStyle(fontWeight = FontWeight.Bold)
            }
            withStyle(style) { appendInline(line) }
        } else {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                line = "•  " + trimmed.substring(2)
            }
            appendInline(line)
        }
        if (index != lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendInline(text: String) {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            (text[i] == '*' || text[i] == '_') && i + 1 < text.length && text[i + 1] != ' ' -> {
                val marker = text[i]
                val end = text.indexOf(marker, i + 1)
                if (end > i + 1 && text[end - 1] != ' ') {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}
