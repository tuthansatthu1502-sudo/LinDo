package do_.linux.lindo.ui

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
