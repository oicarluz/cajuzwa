package com.wa.beastclient.ui.theme

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private val joinedScripts = setOf(
    Character.UnicodeScript.ARABIC,
    Character.UnicodeScript.SYRIAC,
    Character.UnicodeScript.NKO,
    Character.UnicodeScript.MANDAIC
)

/** True when the text uses a script whose letters join together, like Arabic. */
fun hasJoinedScript(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        if (Character.UnicodeScript.of(cp) in joinedScripts) return true
        i += Character.charCount(cp)
    }
    return false
}

/**
 * Tight (negative) letter spacing pulls joined letters apart and makes Compose under-measure
 * the word, so a title like "الدردشات" wraps its last letter onto a new line. Keep the tight
 * look for other scripts and use normal spacing for joined ones.
 */
fun tightLetterSpacing(text: String, spacing: TextUnit): TextUnit =
    if (hasJoinedScript(text)) 0.sp else spacing
