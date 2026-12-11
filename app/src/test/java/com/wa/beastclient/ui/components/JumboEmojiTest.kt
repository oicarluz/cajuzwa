package com.wa.beastclient.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class JumboEmojiTest {

    @Test
    fun countsPlainEmoji() {
        assertEquals(1, jumboEmojiCount("😂"))
        assertEquals(2, jumboEmojiCount("😂😂"))
        assertEquals(3, jumboEmojiCount("😂 ❤️ 👍"))
    }

    @Test
    fun countsCombinedEmojiOnce() {
        assertEquals(1, jumboEmojiCount("👍🏽"))
        assertEquals(1, jumboEmojiCount("👨‍👩‍👧"))
        assertEquals(1, jumboEmojiCount("🇸🇦"))
        assertEquals(1, jumboEmojiCount("1️⃣"))
        assertEquals(1, jumboEmojiCount("❤️‍🔥"))
        assertEquals(1, jumboEmojiCount("🏴󠁧󠁢󠁥󠁮󠁧󠁿"))
        assertEquals(2, jumboEmojiCount("🇸🇦🇮🇶"))
    }

    @Test
    fun ignoresSurroundingSpaces() {
        assertEquals(1, jumboEmojiCount("  🔥\n"))
    }

    @Test
    fun returnsZeroForTextOrTooMany() {
        assertEquals(0, jumboEmojiCount(""))
        assertEquals(0, jumboEmojiCount("   "))
        assertEquals(0, jumboEmojiCount("hi 😂"))
        assertEquals(0, jumboEmojiCount("😂."))
        assertEquals(0, jumboEmojiCount("1"))
        assertEquals(0, jumboEmojiCount("مرحبا"))
        assertEquals(0, jumboEmojiCount("😂😂😂😂"))
        assertEquals(0, jumboEmojiCount("🇸"))
    }
}
