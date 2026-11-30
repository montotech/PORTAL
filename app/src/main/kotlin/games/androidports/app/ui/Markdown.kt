package games.androidports.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface Block {
    class Heading(val text: String) : Block
    class Bullet(val marker: String, val text: String, val level: Int = 0) : Block
    class Para(val text: String) : Block
}

private val NUMBERED = Regex("^(\\d+)[.)]\\s+(.*)")
// Roman numerals (i. ii. iii. vii. / I. II.) and single letters (a. b. / A) B)) as list markers too.
private val ROMAN = Regex("^(x{1,3}(?:ix|iv|vi{0,3}|i{0,3})|ix|iv|vi{0,3}|i{1,3}|X{1,3}(?:IX|IV|VI{0,3}|I{0,3})|IX|IV|VI{0,3}|I{1,3})[.)]\\s+(.*)")
private val LETTER = Regex("^([a-zA-Z])[.)]\\s+(.*)")
// "i. one ii. two iii. three" written on one line: split before each later numeral.
private val INLINE_ROMAN = Regex("\\s+(?=(?:x{1,3}(?:ix|iv|vi{0,3}|i{0,3})|ix|iv|vi{0,3}|i{1,3})[.)]\\s)")

// One regex, tried left to right, so styles can sit next to each other and nest (e.g. bold inside a link).
private val INLINE = Regex(
    "<br\\s*/?>" +
        "|<a\\s+[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>" +
        "|<u>(.*?)</u>" +
        "|<(?:b|strong)>(.*?)</(?:b|strong)>" +
        "|<(?:i|em)>(.*?)</(?:i|em)>" +
        "|\\[([^\\]]+)]\\(([^)\\s]+)\\)" +
        "|\\*\\*(.+?)\\*\\*|__(.+?)__" +
        "|\\*(.+?)\\*" +
        "|`([^`]+)`" +
        "|<[^>]+>",
)

private fun parse(md: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val para = StringBuilder()
    fun flush() {
        if (para.isNotBlank()) blocks += Block.Para(para.toString().trim())
        para.clear()
    }
    // HTML lists from the website: each <li> on a line of its own.
    val text = md.replace("\r", "")
        .replace(Regex("(?i)</?(?:ol|ul)[^>]*>"), "\n")
        .replace(Regex("(?i)<li[^>]*>"), "\n• ").replace(Regex("(?i)</li>"), "\n")
    val lines = text.lines().flatMap { raw ->
        val t = raw.trim()
        // A run of roman-numbered steps on one line becomes one line per step.
        if (ROMAN.find(t) != null) {
            val indent = raw.takeWhile { it == ' ' || it == '\t' }
            t.split(INLINE_ROMAN).map { indent + it }
        } else listOf(raw)
    }
    for (raw in lines) {
        val line = raw.trim()
        // Indented items (two spaces or a tab per level) sit further in.
        val lead = raw.takeWhile { it == ' ' || it == '\t' }
        val level = ((lead.count { it == ' ' } + 4 * lead.count { it == '\t' }) / 2).coerceAtMost(3)
        val num = NUMBERED.find(line)
        val roman = ROMAN.find(line)
        val letter = LETTER.find(line)
        when {
            line.isEmpty() -> flush()
            line.startsWith("#") -> { flush(); blocks += Block.Heading(line.trimStart('#').trim()) }
            line.startsWith("* ") || line.startsWith("- ") || line.startsWith("• ") -> { flush(); blocks += Block.Bullet("•", line.drop(2).trim(), level) }
            num != null -> { flush(); blocks += Block.Bullet(num.groupValues[1] + ".", num.groupValues[2], level) }
            roman != null -> { flush(); blocks += Block.Bullet(roman.groupValues[1] + ".", roman.groupValues[2], level) }
            letter != null -> { flush(); blocks += Block.Bullet(letter.groupValues[1] + ".", letter.groupValues[2], level) }
            else -> { if (para.isNotEmpty()) para.append(' '); para.append(line) }
        }
    }
    flush()
    return blocks
}

private fun decode(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")

private fun AnnotatedString.Builder.inline(text: String, linkColor: Color, codeBg: Color) {
    var last = 0
    for (m in INLINE.findAll(text)) {
        append(decode(text.substring(last, m.range.first)))
        val g = m.groupValues
        when {
            m.value.startsWith("<br") -> append("\n")
            g[1].isNotEmpty() -> link(g[1], g[2], linkColor, codeBg)
            g[3].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { inline(g[3], linkColor, codeBg) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[4], linkColor, codeBg) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inline(g[5], linkColor, codeBg) }
            g[6].isNotEmpty() -> link(g[7], g[6], linkColor, codeBg)
            g[8].isNotEmpty() || g[9].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[8].ifEmpty { g[9] }, linkColor, codeBg) }
            g[10].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inline(g[10], linkColor, codeBg) }
            g[11].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(g[11]) }
            // any other HTML tag is dropped
        }
        last = m.range.last + 1
    }
    append(decode(text.substring(last)))
}

private fun AnnotatedString.Builder.link(url: String, label: String, linkColor: Color, codeBg: Color) {
    // Only web (and Obtainium/Play) links are tappable; anything else shows as plain text.
    if (!isSafeLink(url)) { inline(label, linkColor, codeBg); return }
    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
        inline(label, linkColor, codeBg)
    }
}

/**
 * Small Markdown renderer for install steps and notes: headings, bullets, numbered steps, **bold**, *italic*, `code`,
 * [links](url) and the HTML the site uses (<u>, <b>, <i>, <a>, <br>). Blank lines collapse so list items sit together.
 */
@Composable
fun MarkdownText(md: String, modifier: Modifier = Modifier, fontSize: Float = 14f) {
    val link = AccentSoft
    val codeBg = TagBg
    val blocks = remember(md) { parse(md) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { b ->
            when (b) {
                is Block.Heading -> Text(buildAnnotatedString { inline(b.text, link, codeBg) }, fontWeight = FontWeight.SemiBold, fontSize = (fontSize + 1).sp, color = AccentSoft)
                is Block.Bullet -> Row(Modifier.padding(start = (4 + 16 * b.level).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // A fixed-width marker column, so "i." and "viii." items line their text up.
                    Text(b.marker, fontSize = fontSize.sp, color = Muted, modifier = Modifier.widthIn(min = if (b.marker.length > 2) 30.dp else 14.dp))
                    LinkedText(buildAnnotatedString { inline(b.text, link, codeBg) }, fontSize, Modifier.weight(1f))
                }
                is Block.Para -> LinkedText(buildAnnotatedString { inline(b.text, link, codeBg) }, fontSize)
            }
        }
    }
}


/**
 * Text whose links can be tapped, and, with a controller connected, also reached with the selector: each link in the
 * text gets a small "label ↗" button right under it (links inside running text can't take the selector).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LinkedText(text: AnnotatedString, fontSize: Float, modifier: Modifier = Modifier) {
    val links = remember(text) {
        text.getLinkAnnotations(0, text.length).mapNotNull { r ->
            (r.item as? LinkAnnotation.Url)?.let { u -> text.text.substring(r.start, r.end).trim() to u.url }
        }.distinctBy { it.second }
    }
    val pad = LocalGamepadConnected.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, fontSize = fontSize.sp)
        if (pad && links.isNotEmpty()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                links.forEach { (label, url) ->
                    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
                    Text(
                        "${label.ifBlank { "Open link" }} ↗", fontSize = (fontSize - 1).sp, color = AccentSoft, maxLines = 1,
                        modifier = Modifier.clip(shape).background(TagBg).padFocus(shape)
                            .clickable { context.openUrl(url) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
