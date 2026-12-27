package com.debanshu777.caraml.core.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.generated.resources.Res
import com.debanshu777.caraml.generated.resources.source_serif_4_400
import com.debanshu777.caraml.generated.resources.source_serif_4_700
import com.debanshu777.caraml.generated.resources.source_serif_4_italic_400
import com.debanshu777.caraml.generated.resources.source_serif_4_italic_700
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownTypography
import org.jetbrains.compose.resources.Font

/** A dedicated reading face for answers and publisher model cards. Keep labels, tables and code compact. */
@Composable
internal fun readingMarkdownTypography(): MarkdownTypography {
    val t = AppTheme.typography
    val regular = Font(Res.font.source_serif_4_400, FontWeight.Normal)
    val bold = Font(Res.font.source_serif_4_700, FontWeight.Bold)
    val italic = Font(Res.font.source_serif_4_italic_400, FontWeight.Normal, FontStyle.Italic)
    val boldItalic = Font(Res.font.source_serif_4_italic_700, FontWeight.Bold, FontStyle.Italic)
    val family = remember(regular, bold, italic, boldItalic) { FontFamily(regular, bold, italic, boldItalic) }
    val prose = t.conversationBody.copy(fontFamily = family, fontSize = 17.sp, lineHeight = 26.sp)
    val heading = prose.copy(fontWeight = FontWeight.Bold, letterSpacing = (-.25).sp)
    return markdownTypography(
        h1 = heading.copy(fontSize = 26.sp, lineHeight = 32.sp),
        h2 = heading.copy(fontSize = 22.sp, lineHeight = 28.sp),
        h3 = heading.copy(fontSize = 19.sp, lineHeight = 25.sp),
        h4 = heading,
        h5 = heading,
        h6 = heading,
        text = prose,
        paragraph = prose,
        list = prose,
        ordered = prose,
        bullet = prose,
        code = t.bodyLargeCode.copy(fontSize = 14.sp, lineHeight = 20.sp),
        inlineCode = t.bodyLargeCode.copy(fontSize = 14.sp, lineHeight = 26.sp),
        quote = prose.copy(fontStyle = FontStyle.Italic),
        table = t.bodyBase,
    )
}
