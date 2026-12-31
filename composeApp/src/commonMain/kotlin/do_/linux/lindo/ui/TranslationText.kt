package do_.linux.lindo.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun splitTranslationText(text: String, maxCodePoints: Int = 3000): List<String> {
    require(maxCodePoints > 0)
    if (text.isEmpty()) return listOf(text)
    val result = mutableListOf<String>()
    var start = 0
    var remainingCodePoints = countTranslationCodePoints(text)
    while (start < text.length) {
        val count = minOf(maxCodePoints, remainingCodePoints)
        var end = translationCodePointOffset(text, start, count)
        if (end < text.length) {
            val preferred = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), end - 1)
            if (preferred > start && countTranslationCodePoints(text.substring(start, preferred + 1)) > maxCodePoints / 2) {
                end = preferred + 1
            }
        }
        result += text.substring(start, end)
        remainingCodePoints -= countTranslationCodePoints(text.substring(start, end))
        start = end
    }
    check(result.all { countTranslationCodePoints(it) <= maxCodePoints })
    return result
}

internal fun countTranslationCodePoints(text: String): Int {
    var index = 0
    var count = 0
    while (index < text.length) {
        index = translationCodePointOffset(text, index, 1)
        count++
    }
    return count
}

internal fun translationCodePointOffset(text: String, start: Int, count: Int): Int {
    var index = start
    repeat(count) {
        val high = text[index]
        index += if (high.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) 2 else 1
    }
    return index
}

private val openAiVersionedBaseRegex = Regex(".*/v\\d+(?:[a-z0-9._-]*)?(?:/openai)?$", RegexOption.IGNORE_CASE)
private val thinkBlockRegex = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
private val unclosedThinkRegex = Regex("<think>[\\s\\S]*$", RegexOption.IGNORE_CASE)
private val codeFenceRegex = Regex("^```(?:json)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)

internal fun buildOpenAiEndpoint(baseUrl: String, resource: String): String {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val cleanResource = resource.trimStart('/')
    if (cleanBase.endsWith("/chat/completions", ignoreCase = true)) {
        return if (cleanResource.equals("chat/completions", ignoreCase = true)) cleanBase
        else cleanBase.dropLast("/chat/completions".length) + "/$cleanResource"
    }
    if (cleanBase.endsWith("/models", ignoreCase = true)) {
        return if (cleanResource.equals("models", ignoreCase = true)) cleanBase
        else cleanBase.dropLast("/models".length) + "/$cleanResource"
    }
    return if (openAiVersionedBaseRegex.matches(cleanBase) || cleanBase.endsWith("/openai", ignoreCase = true)) {
        "$cleanBase/$cleanResource"
    } else {
        "$cleanBase/v1/$cleanResource"
    }
}

internal fun stripThinkAndCodeFences(raw: String): String {
    var text = raw.replace(thinkBlockRegex, "").replace(unclosedThinkRegex, "").trim()
    val fenced = codeFenceRegex.matchEntire(text)
    if (fenced != null) text = fenced.groupValues[1].trim()
    return text
}

internal fun extractOpenAiTranslations(rawContent: String): List<String>? {
    val cleaned = stripThinkAndCodeFences(rawContent)
    if (cleaned.isEmpty()) return null
    val candidates = buildList {
        add(cleaned)
        val objStart = cleaned.indexOf('{')
        val objEnd = cleaned.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) add(cleaned.substring(objStart, objEnd + 1))
        val arrStart = cleaned.indexOf('[')
        val arrEnd = cleaned.lastIndexOf(']')
        if (arrStart >= 0 && arrEnd > arrStart) add(cleaned.substring(arrStart, arrEnd + 1))
    }.distinct()
    for (candidate in candidates) {
        val element = runCatching { Json.parseToJsonElement(candidate) }.getOrNull() ?: continue
        val items = when (element) {
            is JsonObject -> element["translations"] as? JsonArray
                ?: element.values.firstOrNull { it is JsonArray } as? JsonArray
            is JsonArray -> element
            else -> null
        } ?: continue
        return items.map { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull ?: item.toString()
                else -> item.toString()
            }
        }
    }
    return null
}

internal fun parseGoogleBatchResponse(rawJson: String, expectedCount: Int): List<String>? {
    val arr = runCatching { Json.parseToJsonElement(rawJson) as? JsonArray }.getOrNull() ?: return null
    if (arr.size != expectedCount) return null
    return arr.map { item ->
        when (item) {
            is JsonArray -> (item.firstOrNull() as? JsonPrimitive)?.contentOrNull ?: return null
            is JsonPrimitive -> item.contentOrNull ?: return null
            else -> return null
        }
    }
}
