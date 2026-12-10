package do_.linux.lindo.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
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

        assertEquals(
            listOf("😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀", "😀"),
            splitTranslationText(source, maxCodePoints = 1)
        )
    }

    @Test
    fun splitRejectsInvalidLimit() {
        assertFailsWith<IllegalArgumentException> { splitTranslationText("x", maxCodePoints = 0) }
    }

    @Test
    fun buildOpenAiEndpointRespectsExistingVersionOrFullPath() {
        assertEquals("https://api.openai.com/v1/chat/completions", buildOpenAiEndpoint("https://api.openai.com", "chat/completions"))
        assertEquals("https://api.openai.com/v1/chat/completions", buildOpenAiEndpoint("https://api.openai.com/v1/", "chat/completions"))
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", buildOpenAiEndpoint("https://generativelanguage.googleapis.com/v1beta/openai", "chat/completions"))
        assertEquals("https://open.bigmodel.cn/api/paas/v4/models", buildOpenAiEndpoint("https://open.bigmodel.cn/api/paas/v4", "models"))
        assertEquals("https://relay.example.com/v1/models", buildOpenAiEndpoint("https://relay.example.com/v1/chat/completions", "models"))
    }

    @Test
    fun extractOpenAiTranslationsHandlesProseFencesThinkAndArrays() {
        val fenced = "<think>reasoning</think>\nHere is the result:\n```json\n{\"translations\":[\"Xin chào\",\"Thế giới\"]}\n```"
        assertEquals(listOf("Xin chào", "Thế giới"), extractOpenAiTranslations(fenced))

        val arrayOnly = "[\"Một\", \"Hai\"]"
        assertEquals(listOf("Một", "Hai"), extractOpenAiTranslations(arrayOnly))

        assertNull(extractOpenAiTranslations("not json at all"))
    }

    @Test
    fun parseGoogleBatchResponseExtractsNestedArrays() {
        val body = """[["Xin chào","en"],["Thế giới","zh-CN"]]"""
        assertEquals(listOf("Xin chào", "Thế giới"), parseGoogleBatchResponse(body, 2))
        assertNull(parseGoogleBatchResponse(body, 3))
        assertNull(parseGoogleBatchResponse("invalid", 1))
    }
}
