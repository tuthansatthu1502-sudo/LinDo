package do_.linux.lindo.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TranslationTextTest {
    @Test
    fun splitKeepsEveryCharacterAndDoesNotSplitUnicodeCodePoints() {
        val source = "第一段😀 " + "字😀 ".repeat(20)
        val parts = splitTranslationText(source, maxCodePoints = 8)

        assertTrue(parts.all { countTranslationCodePoints(it) <= 8 })
        assertEquals(source, parts.joinToString(""))
        assertTrue(parts.zipWithNext().none { (left, right) ->
            left.last().isHighSurrogate() && right.first().isLowSurrogate()
        })
    }

    @Test
    fun emptyTextProducesOneEmptyChunk() {
        assertEquals(listOf(""), splitTranslationText(""))
    }

    @Test
    fun splitHandlesLongUnbrokenEmojiAndOneCodePointLimit() {
        val source = "😀".repeat(17)

        assertEquals(listOf("😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀"),
            splitTranslationText(source, maxCodePoints = 1))
    }

    @Test
    fun splitRejectsInvalidLimit() {
        assertFailsWith<IllegalArgumentException> { splitTranslationText("x", maxCodePoints = 0) }
    }
}
