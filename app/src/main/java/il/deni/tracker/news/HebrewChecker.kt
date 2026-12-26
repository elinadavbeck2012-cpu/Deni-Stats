package il.deni.tracker.news

/**
 * "Does this Hebrew make sense?" gate for a composed/translated report. It cannot understand meaning,
 * but it catches the typical signs of a bad machine translation: leftover English, lost numbers,
 * repeated words, a sentence that stops half way, or something far too short/long.
 */
object HebrewChecker {
    class Result(val ok: Boolean, val problems: List<String>)

    private val danglingEnd = setOf("של", "את", "עם", "על", "אל", "ל", "ב", "מ", "ש", "כי", "או", "וגם", "תמורת", "לאחר", "בגלל")
    private val hebrew = Regex("[֐-׿]")
    private val latinWord = Regex("[A-Za-z]{2,}")
    private val digits = Regex("\\d+(?:[.,]\\d+)*")

    fun check(hebrewText: String, english: String): Result {
        val problems = ArrayList<String>()
        val t = hebrewText.replace(Regex("[\\p{So}\\p{Cs}‏‎]"), "").trim()
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (hebrew.findAll(t).count() < 8) problems += "כמעט אין עברית"
        if (words.size < 4) problems += "קצר מדי"
        if (words.size > 90) problems += "ארוך מדי"
        if (Regex("XQ", RegexOption.IGNORE_CASE).containsMatchIn(t)) problems += "נשארו סימוני מערכת (שם קבוצה לא שוחזר)"
        val latin = latinWord.findAll(t).map { it.value }.toList()
        val stray = latin.filter { it.uppercase() !in setOf("ESPN", "NBA", "MVP") }
        if (stray.isNotEmpty()) problems += "נשארו מילים באנגלית: ${stray.take(3).joinToString()}"
        if (latin.size > 3) problems += "נשארו מילים באנגלית: ${latin.take(3).joinToString()}"
        for (n in digits.findAll(english).map { it.value }.filter { it.length <= 4 || it.contains('.') }.distinct()) {
            if (n !in t && n.replace(",", "") !in t) problems += "המספר $n נעלם"
        }
        if (words.zipWithNext().any { (a, b) -> a.length > 2 && a == b }) problems += "מילה חוזרת פעמיים"
        if (words.lastOrNull()?.trim('.', ',', '!', ':', '-') in danglingEnd) problems += "המשפט נקטע באמצע"
        if (Regex("[?]{2,}|[,]{2,}|\\s-\\s-").containsMatchIn(t)) problems += "סימני פיסוק שבורים"
        return Result(problems.isEmpty(), problems)
    }
}
